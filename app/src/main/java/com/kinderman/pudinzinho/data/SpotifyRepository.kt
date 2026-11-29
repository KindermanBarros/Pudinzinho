package com.kinderman.pudinzinho.data

import android.os.SystemClock
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.Partner
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class MusicTrack(val uri: String, val title: String, val artist: String, val album: String,
    val durationMs: Long, val imageUrl: String? = null)
data class MusicPlaylist(val id: String, val uri: String, val name: String, val imageUrl: String?,
    val collaborative: Boolean, val owner: String)

enum class MusicCollection(val label: String) {
    Search("Buscar"), Saved("Curtidas"), Top("Seu top"), Recent("Recentes"), Queue("Fila"), Playlist("Playlist")
}
data class TrackPage(val tracks: List<MusicTrack>, val nextCursor: String? = null)
data class WebPlayback(val track: MusicTrack?, val playing: Boolean, val progressMs: Long,
    val deviceName: String?, val observedAtMs: Long)

class SpotifyRepository(private val auth: SpotifyAuth, private val http: OkHttpClient) {
    private var retryAtMs = 0L

    suspend fun playback(): WebPlayback? = try {
        parsePlayback(getOptional("me/player"))
    } catch (e: HttpFailure) {
        if (e.status != 403 || !auth.hasScope("user-read-currently-playing")) throw e
        currentlyPlaying()
    }

    suspend fun currentlyPlaying(): WebPlayback? = parsePlayback(getOptional("me/player/currently-playing"))

    private fun parsePlayback(item: JSONObject?): WebPlayback? = item?.let {
        WebPlayback(it.optJSONObject("item")?.let(::parseTrack), it.optBoolean("is_playing"),
            it.optLong("progress_ms", 0).coerceAtLeast(0),
            it.optJSONObject("device")?.optString("name")?.takeIf(String::isNotBlank),
            SystemClock.elapsedRealtime())
    }

    suspend fun tracks(source: MusicCollection, cursor: String? = null,
        query: String = "", playlistId: String? = null): TrackPage {
        val offset = cursor?.toLongOrNull()?.coerceAtLeast(0) ?: 0L
        val parameters = mutableMapOf("limit" to if (source == MusicCollection.Search) "10" else "50")
        val path = when (source) {
            MusicCollection.Search -> { parameters["q"] = query; parameters["type"] = "track"; "search" }
            MusicCollection.Saved -> "me/tracks"
            MusicCollection.Top -> { parameters["time_range"] = "medium_term"; "me/top/tracks" }
            MusicCollection.Recent -> "me/player/recently-played"
            MusicCollection.Queue -> "me/player/queue"
            MusicCollection.Playlist -> {
                require(playlistId?.matches(Regex("[A-Za-z0-9]{22}")) == true) { "Playlist inválida." }
                "playlists/$playlistId/items"
            }
        }
        if (source == MusicCollection.Recent) {
            if (cursor != null) parameters["before"] = offset.toString()
        } else if (source == MusicCollection.Queue) parameters.clear()
        else parameters["offset"] = offset.toString()
        val response = get(path, parameters)
        val page = if (source == MusicCollection.Search) response.getJSONObject("tracks") else response
        val items = page.optJSONArray(if (source == MusicCollection.Queue) "queue" else "items") ?: JSONArray()
        val tracks = items.objects().mapNotNull { item ->
            val track = when (source) {
                MusicCollection.Saved, MusicCollection.Recent -> item.optJSONObject("track")
                MusicCollection.Playlist -> item.optJSONObject("item") ?: item.optJSONObject("track")
                else -> item
            }
            track?.let(::parseTrack)
        }
        val next = when {
            source == MusicCollection.Queue || page.isNull("next") || items.length() == 0 -> null
            source == MusicCollection.Recent -> page.optJSONObject("cursors")?.optString("before")
                ?.takeIf { it.toLongOrNull() != null && it != cursor }
            else -> (offset + items.length()).toString()
        }
        return TrackPage(tracks, next)
    }

    suspend fun currentPartner(): Partner {
        val profile = try { get("me") } catch (e: HttpFailure) {
            val guidance = if (e.status == 403)
                "Conecte novamente para autorizar o acesso ao perfil e confira se sua conta está autorizada no aplicativo Spotify."
            else "Tente conectar novamente."
            throw IllegalStateException("Não foi possível identificar sua conta Spotify (perfil, HTTP ${e.status}). $guidance", e)
        }
        return Couple.identify(profile.getString("id")) ?: run {
            auth.logout()
            error("Este Pudinzinho é exclusivo para Kinderman e Lyndsay. Conecte uma das duas contas.")
        }
    }

    suspend fun search(query: String): List<MusicTrack> {
        return tracks(MusicCollection.Search, query = query).tracks
    }

    suspend fun playlists(): List<MusicPlaylist> {
        val result = mutableListOf<MusicPlaylist>()
        var offset = 0
        while (true) {
            val page = get("me/playlists", mapOf("limit" to "50", "offset" to offset.toString()))
            val items = page.getJSONArray("items").objects()
            result += items.map { item ->
                MusicPlaylist(item.getString("id"), item.getString("uri"), item.getString("name"),
                    item.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
                    item.optBoolean("collaborative"), item.optJSONObject("owner")?.optString("display_name").orEmpty())
            }
            if (page.isNull("next") || items.isEmpty()) break
            offset += items.size
        }
        return result.distinctBy { it.id }
    }

    private suspend fun get(path: String, parameters: Map<String, String> = emptyMap()): JSONObject =
        getOptional(path, parameters) ?: JSONObject()

    private suspend fun getOptional(path: String, parameters: Map<String, String> = emptyMap()): JSONObject? {
        if (SystemClock.elapsedRealtime() < retryAtMs) throw HttpFailure(429)

        val url = "https://api.spotify.com/v1/$path".toHttpUrl().newBuilder().apply {
            parameters.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        suspend fun request(token: String) = http.newCall(Request.Builder().url(url)
            .header("Authorization", "Bearer $token").identify().build()).awaitText()
        val response = try {
            try { request(auth.accessToken()) } catch (e: HttpFailure) {
                if (e.status != 401) throw e
                request(auth.accessToken(forceRefresh = true))
            }
        } catch (e: HttpFailure) {
            if (e.status == 429) retryAtMs = SystemClock.elapsedRealtime() +
                (e.retryAfter?.toLongOrNull() ?: 30L).coerceIn(1, 86_400) * 1000
            throw e
        }
        return response.takeIf { it.isNotBlank() }?.let(::JSONObject)
    }

    private fun parseTrack(item: JSONObject): MusicTrack? {
        if (item.optString("type", "track") != "track" || item.optBoolean("is_local") ||
            (item.has("is_playable") && !item.optBoolean("is_playable"))) return null
        val uri = item.optString("uri").takeIf { it.startsWith("spotify:track:") } ?: return null
        val album = item.optJSONObject("album") ?: return null
        return MusicTrack(uri, item.optString("name"),
            (item.optJSONArray("artists") ?: JSONArray()).objects().joinToString(", ") { it.getString("name") },
            album.optString("name"), item.optLong("duration_ms").coerceAtLeast(0),
            album.optJSONArray("images")?.optJSONObject(0)?.optString("url"))
    }
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
