package com.kinderman.pudinzinho.data.spotify

import android.content.SharedPreferences
import com.kinderman.pudinzinho.core.PlaybackSession
import com.kinderman.pudinzinho.core.QueueEntry
import org.json.JSONArray
import org.json.JSONObject

data class SavedQueue(val session: PlaybackSession, val tracks: Map<String, MusicTrack>)

/** Account-scoped local intentions. Call disk operations off the main thread. */
class QueueSessionStore(private val preferences: SharedPreferences) {
    fun read(accountId: String): SavedQueue? {
        val raw = preferences.getString(key(accountId), null) ?: return null
        require(raw.length <= MAX_PAYLOAD_CHARS)
        val json = JSONObject(raw)
        require(json.getInt("version") == 1 && json.getString("account") == accountId)
        val entries = readEntries(json.getJSONArray("entries"))
        val original = json.getJSONArray("original")
        require(original.length() <= PlaybackSession.MAX_ENTRIES)
        val session = PlaybackSession(
            entries = entries,
            currentId = json.optString("current").takeIf { it.isNotBlank() },
            originalOrder = (0 until original.length()).map { original.getString(it) },
            revision = json.getLong("revision"),
            positionMs = json.getLong("positionMs"),
            paused = json.getBoolean("paused"),
            conflict = json.optBoolean("conflict"),
            undoEntries = json.optJSONArray("undo")?.let(::readEntries),
            source = json.optString("source").takeIf { it.isNotBlank() },
            contextUri = json.optString("contextUri").takeIf { it.isNotBlank() },
        )
        val metadata = json.getJSONArray("tracks")
        require(metadata.length() <= PlaybackSession.MAX_ENTRIES * 2)
        val tracks = (0 until metadata.length()).map { index ->
            val item = metadata.getJSONObject(index)
            MusicTrack(item.getString("uri"), item.getString("title"),
                item.getString("artist"), item.getString("album"), item.getLong("durationMs"),
                item.optString("imageUrl").takeIf { it.isNotBlank() })
        }.associateBy { it.uri }
        return SavedQueue(session, tracks).also(::validate)
    }

    /** Commit returns false on disk failure; callers retain the in-memory edit and show retry. */
    fun save(accountId: String, value: SavedQueue): Boolean {
        validate(value)
        val session = value.session
        val json = JSONObject().put("version", 1).put("account", accountId)
            .put("entries", writeEntries(session.entries))
            .put("original", JSONArray(session.originalOrder))
            .put("revision", session.revision).put("positionMs", session.positionMs)
            .put("paused", session.paused).put("conflict", session.conflict)
        session.currentId?.let { json.put("current", it) }
        session.undoEntries?.let { json.put("undo", writeEntries(it)) }
        session.source?.let { json.put("source", it) }
        session.contextUri?.let { json.put("contextUri", it) }
        json.put("tracks", JSONArray().apply {
            value.tracks.values.forEach { track ->
                put(JSONObject().put("uri", track.uri).put("title", track.title)
                    .put("artist", track.artist).put("album", track.album)
                    .put("durationMs", track.durationMs).put("imageUrl", track.imageUrl))
            }
        })
        val encoded = json.toString()
        require(encoded.length <= MAX_PAYLOAD_CHARS)
        return preferences.edit().putString(key(accountId), encoded).commit()
    }

    fun managedPlaylistId(accountId: String): String? =
        preferences.getString(managedKey(accountId), null)?.takeIf { PLAYLIST_ID_REGEX.matches(it) }

    fun saveManagedPlaylistId(accountId: String, playlistId: String?): Boolean {
        if (playlistId != null) require(PLAYLIST_ID_REGEX.matches(playlistId))
        return preferences.edit().apply {
            if (playlistId == null) remove(managedKey(accountId))
            else putString(managedKey(accountId), playlistId)
        }.commit()
    }

    private fun validate(value: SavedQueue) {
        val entries = value.session.entries + value.session.undoEntries.orEmpty()
        require(entries.all { SPOTIFY_TRACK_URI_REGEX.matches(it.uri) })
        require(value.tracks.size <= PlaybackSession.MAX_ENTRIES * 2)
        require(value.tracks.all { (uri, track) ->
            uri == track.uri && SPOTIFY_TRACK_URI_REGEX.matches(uri) &&
                track.title.length <= 2000 && track.artist.length <= 2000 &&
                track.album.length <= 2000 && track.durationMs in 0..86_400_000 &&
                (track.imageUrl?.length ?: 0) <= 2048
        })
        require(entries.all { it.uri in value.tracks })
    }

    private fun key(accountId: String): String {
        require(accountId.matches(Regex("[A-Za-z0-9_-]{1,128}")))
        return "queue_$accountId"
    }

    private fun managedKey(accountId: String): String {
        require(accountId.matches(Regex("[A-Za-z0-9_-]{1,128}")))
        return "managed_playlist_$accountId"
    }

    private fun readEntries(array: JSONArray): List<QueueEntry> {
        require(array.length() <= PlaybackSession.MAX_ENTRIES)
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            QueueEntry(item.getString("id"), item.getString("uri"),
                item.optString("source").takeIf { it.isNotBlank() }, item.getBoolean("priority"))
        }
    }

    private fun writeEntries(entries: List<QueueEntry>) = JSONArray().apply {
        entries.forEach { item ->
            put(JSONObject().put("id", item.id).put("uri", item.uri)
                .put("source", item.source).put("priority", item.priority))
        }
    }

    companion object {
        private const val MAX_PAYLOAD_CHARS = 8_000_000
        private val PLAYLIST_ID_REGEX = Regex("[A-Za-z0-9]{22}")
    }
}
