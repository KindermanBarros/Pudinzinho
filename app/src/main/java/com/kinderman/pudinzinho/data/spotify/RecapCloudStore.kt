package com.kinderman.pudinzinho.data.spotify

import android.content.SharedPreferences
import androidx.core.content.edit
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.LastPlayedTrack
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.network.awaitText
import com.kinderman.pudinzinho.data.network.identify
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant

/** Incremental, account-owned observations; Google identity and Firestore rules guard every request. */
class RecapCloudStore(
    private val auth: GoogleAuth,
    private val http: OkHttpClient,
    private val history: ListeningHistoryStore,
    private val preferences: SharedPreferences,
    projectId: String,
) {
    private val mutex = Mutex()
    private val root = "projects/$projectId/databases/(default)/documents"
    private val base = "https://firestore.googleapis.com/v1/$root"

    suspend fun sync(accountId: String, nowMs: Long) = mutex.withLock {
        require(auth.session.value?.partner?.spotifyId == accountId)
        val token = auth.accessToken()
        var downloadFailure: Exception? = null
        for (member in Couple.members) {
            try { fetchUpdates(member.spotifyId, nowMs, token) }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) { if (downloadFailure == null) downloadFailure = error }
        }
        val plays = history.read(accountId, nowMs)
        val known = readKnown(accountId).intersect(plays.map(::eventId).toSet()).toMutableSet()
        val pending = plays.filter { eventId(it) !in known }
        for (batch in pending.chunked(200)) {
            val writes = JSONArray()
            batch.forEach { play ->
                val artists = JSONArray(play.artists.map { it.take(200) }).toString()
                require(artists.length <= 6000 && play.title.isNotBlank())
                val fields = JSONObject().put("trackUri", string(play.trackUri))
                    .put("title", string(play.title.take(200)))
                    .put("artistsJson", string(artists))
                    .put("durationMs", JSONObject().put("integerValue", play.durationMs.toString()))
                    .put("playedAt", timestamp(Instant.ofEpochMilli(play.playedAtMs).toString()))
                writes.put(JSONObject().put("update", JSONObject()
                    .put("name", "$root/recaps/$accountId/plays/${eventId(play)}").put("fields", fields))
                    .put("updateTransforms", transform("recordedAt")))
            }
            writes.put(metadataWrite(accountId))
            request("$base:commit", "POST", JSONObject().put("writes", writes), token)
            known.addAll(batch.map(::eventId))
            preferences.edit { putString("cloud-known:$accountId", JSONArray(known.toList()).toString()) }
        }
        if (pending.isEmpty()) request("$base:commit", "POST",
            JSONObject().put("writes", JSONArray().put(metadataWrite(accountId))), token)
        history.merge(accountId, emptyList(), nowMs)
        deleteOldObservations(accountId, nowMs, token)
        downloadFailure?.let { throw it }
    }

    private suspend fun fetchUpdates(accountId: String, nowMs: Long, token: String) {
        val metadata = try { JSONObject(request("$base/recaps/$accountId", "GET", null, token)) }
        catch (error: HttpFailure) {
            if (error.status != 404) throw error
            preferences.edit { remove("cloud-cursor:$accountId"); remove("cloud-known:$accountId") }
            return
        }
        val updated = metadata.getJSONObject("fields").getJSONObject("updatedAt").getString("timestampValue")
        val checkpoint = preferences.getString("cloud-cursor:$accountId", null)
        if (checkpoint == updated) return
        val start = checkpoint ?: Instant.ofEpochMilli(nowMs - WeeklyRecap.WINDOW_MS).toString()
        var cursor: JSONObject? = null
        val incoming = mutableListOf<ListeningPlay>()
        val known = readKnown(accountId).toMutableSet()
        do {
            val query = JSONObject().put("from", JSONArray().put(JSONObject().put("collectionId", "plays")))
                .put("where", filter("recordedAt", "GREATER_THAN_OR_EQUAL", timestamp(start)))
                .put("orderBy", JSONArray()
                    .put(order("recordedAt")).put(order("__name__"))).put("limit", 500)
            cursor?.let { query.put("startAt", it) }
            val page = query(accountId, query, token)
            for (document in page) {
                parse(document)?.let { incoming += it; known += eventId(it) }
            }
            require(incoming.size <= 20_000) { "Recap history exceeds the supported sync size" }
            cursor = page.lastOrNull()?.let {
                JSONObject().put("before", false).put("values", JSONArray()
                    .put(it.getJSONObject("fields").getJSONObject("recordedAt"))
                    .put(JSONObject().put("referenceValue", it.getString("name"))))
            }
        } while (page.size == 500)
        val kept = history.merge(accountId, incoming, nowMs, Instant.parse(updated).toEpochMilli())
        val deferred = incoming.any { it.playedAtMs > nowMs }
        known.retainAll(kept.map(::eventId).toSet())
        preferences.edit {
            if (!deferred) putString("cloud-cursor:$accountId", updated)
            putString("cloud-known:$accountId", JSONArray(known.toList()).toString())
        }
    }

    private suspend fun deleteOldObservations(accountId: String, nowMs: Long, token: String) {
        val query = JSONObject().put("from", JSONArray().put(JSONObject().put("collectionId", "plays")))
            .put("where", filter("playedAt", "LESS_THAN",
                timestamp(Instant.ofEpochMilli(nowMs - WeeklyRecap.WINDOW_MS).toString()))).put("limit", 200)
        val old = query(accountId, query, token)
        if (old.isNotEmpty()) request("$base:commit", "POST", JSONObject().put("writes", JSONArray().apply {
            old.forEach { put(JSONObject().put("delete", it.getString("name"))) }
        }), token)
    }

    private fun parse(document: JSONObject): ListeningPlay? = runCatching {
        val fields = document.getJSONObject("fields")
        fun text(key: String) = fields.getJSONObject(key).getString("stringValue")
        val artists = JSONArray(text("artistsJson"))
        require(artists.length() <= 20)
        ListeningPlay(text("trackUri"), text("title"),
            (0 until artists.length()).map { artists.getString(it).take(200) },
            Instant.parse(fields.getJSONObject("playedAt").getString("timestampValue")).toEpochMilli(),
            fields.getJSONObject("durationMs").getLong("integerValue"))
    }.getOrNull()

    private suspend fun query(accountId: String, query: JSONObject, token: String): List<JSONObject> {
        val result = JSONArray(request("$base/recaps/$accountId:runQuery", "POST",
            JSONObject().put("structuredQuery", query), token))
        return (0 until result.length()).mapNotNull { result.getJSONObject(it).optJSONObject("document") }
    }

    private fun readKnown(accountId: String): Set<String> = runCatching {
        val values = JSONArray(preferences.getString("cloud-known:$accountId", "[]"))
        (0 until values.length()).map { values.getString(it) }.toSet()
    }.getOrDefault(emptySet())

    suspend fun uploadLastPlayed(accountId: String, track: LastPlayedTrack) = mutex.withLock {
        require(auth.session.value?.partner?.spotifyId == accountId)
        val token = auth.accessToken()
        val fields = JSONObject()
            .put("trackUri", string(track.trackUri.take(200)))
            .put("title", string(track.title.take(200)))
            .put("artist", string(track.artist.take(200)))
            .put("album", string(track.album.take(200)))
            .put("observedAt", timestamp(Instant.ofEpochMilli(track.observedAtMs).toString()))
        val writes = JSONArray().put(
            JSONObject()
                .put("update", JSONObject().put("name", "$root/lastPlayed/$accountId").put("fields", fields))
                .put("updateTransforms", transform("updatedAt"))
        )
        request("$base:commit", "POST", JSONObject().put("writes", writes), token)
    }

    suspend fun fetchLastPlayed(accountId: String): LastPlayedTrack? {
        val token = auth.accessToken()
        val body = try {
            request("$base/lastPlayed/$accountId", "GET", null, token)
        } catch (error: HttpFailure) {
            if (error.status == 404) return null
            throw error
        }
        val fields = JSONObject(body).optJSONObject("fields") ?: return null
        val uri = fields.optJSONObject("trackUri")?.optString("stringValue").orEmpty()
        val title = fields.optJSONObject("title")?.optString("stringValue").orEmpty()
        if (uri.isBlank() || title.isBlank()) return null
        val artist = fields.optJSONObject("artist")?.optString("stringValue").orEmpty()
        val album = fields.optJSONObject("album")?.optString("stringValue").orEmpty()
        val observedAt = fields.optJSONObject("observedAt")?.optString("timestampValue")
            ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L
        return LastPlayedTrack(uri, title, artist, album, observedAt)
    }

    private fun metadataWrite(accountId: String) = JSONObject()
        .put("update", JSONObject().put("name", "$root/recaps/$accountId").put("fields", JSONObject()))
        .put("updateTransforms", transform("updatedAt"))

    private fun transform(field: String) = JSONArray().put(JSONObject()
        .put("fieldPath", field).put("setToServerValue", "REQUEST_TIME"))

    private fun string(value: String) = JSONObject().put("stringValue", value)
    private fun timestamp(value: String) = JSONObject().put("timestampValue", value)
    private fun order(field: String) = JSONObject().put("field", JSONObject().put("fieldPath", field))
        .put("direction", "ASCENDING")
    private fun filter(field: String, operation: String, value: JSONObject) = JSONObject()
        .put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", field))
            .put("op", operation).put("value", value))

    private suspend fun request(url: String, method: String, body: JSONObject?, token: String): String =
        http.newCall(Request.Builder().url(url).identify().header("Authorization", "Bearer $token")
            .method(method, body?.toString()?.toRequestBody("application/json".toMediaType()))
            .build()).awaitText()

    companion object {
        internal fun eventId(play: ListeningPlay): String = MessageDigest.getInstance("SHA-256")
            .digest("${play.trackUri}:${play.playedAtMs}".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
