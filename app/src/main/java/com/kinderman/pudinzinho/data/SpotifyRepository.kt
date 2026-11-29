package com.kinderman.pudinzinho.data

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

class SpotifyRepository(private val auth: SpotifyAuth, private val http: OkHttpClient) {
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
        val result = get("search", mapOf("q" to query, "type" to "track", "limit" to "10"))
        return result.getJSONObject("tracks").getJSONArray("items").objects().map(::parseTrack)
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

    private suspend fun get(path: String, parameters: Map<String, String> = emptyMap()): JSONObject {
        val url = "https://api.spotify.com/v1/$path".toHttpUrl().newBuilder().apply {
            parameters.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        suspend fun request(token: String) = http.newCall(Request.Builder().url(url)
            .header("Authorization", "Bearer $token").identify().build()).awaitText()
        val response = try { request(auth.accessToken()) } catch (e: HttpFailure) {
            if (e.status != 401) throw e
            request(auth.accessToken(forceRefresh = true))
        }
        return JSONObject(response)
    }

    private fun parseTrack(item: JSONObject): MusicTrack {
        val album = item.getJSONObject("album")
        return MusicTrack(item.getString("uri"), item.getString("name"),
            item.getJSONArray("artists").objects().joinToString(", ") { it.getString("name") },
            album.getString("name"), item.getLong("duration_ms"),
            album.optJSONArray("images")?.optJSONObject(0)?.optString("url"))
    }
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
