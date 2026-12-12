package com.kinderman.pudinzinho.data.spotify

import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.data.auth.SecureStore
import com.kinderman.pudinzinho.data.auth.SpotifyAuth
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuePlaybackApiTest {
    @Test
    fun orderedPlaybackPreservesDuplicatesAndTheFirstTimestamp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SecureStore(context, "queue_playback_test")
        store.write("token", JSONObject().put("access_token", "fixture")
            .put("refresh_token", "fixture").put("scope", SpotifyAuth.SCOPES)
            .put("expires_at", System.currentTimeMillis() + 3_600_000).toString())
        var sent: JSONObject? = null
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val buffer = okio.Buffer()
            requireNotNull(request.body).writeTo(buffer)
            sent = JSONObject(buffer.readUtf8())
            assertEquals("/v1/me/player/play", request.url.encodedPath)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(204).message("Fixture").body("".toResponseBody()).build()
        }.build()
        try {
            val api = SpotifyRepository(SpotifyAuth(store, http, "0".repeat(32)), http)
            val uri = "spotify:track:" + "a".repeat(22)
            api.playSequence(listOf(uri, uri), startMs = 102_000)
            assertEquals(102_000L, sent?.getLong("position_ms"))
            assertEquals(2, sent?.getJSONArray("uris")?.length())
            assertTrue(runCatching { api.playSequence(listOf(uri), startMs = -1) }.isFailure)
        } finally {
            store.clear()
        }
    }

    @Test
    fun managedPlaylistCreatesBatchesOver100AndStartsAtOffset() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SecureStore(context, "queue_playlist_test")
        store.write("token", JSONObject().put("access_token", "fixture")
            .put("refresh_token", "fixture").put("scope", SpotifyAuth.SCOPES)
            .put("expires_at", System.currentTimeMillis() + 3_600_000).toString())
        val calls = mutableListOf<Pair<String, String>>()
        val batchSizes = mutableListOf<Int>()
        val playlistId = "p".repeat(22)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            calls += req.method to req.url.encodedPath
            req.body?.let { body ->
                val buffer = okio.Buffer()
                body.writeTo(buffer)
                val text = buffer.readUtf8()
                if (text.isNotBlank()) {
                    val json = JSONObject(text)
                    json.optJSONArray("uris")?.let { batchSizes += it.length() }
                }
            }
            val (code, body) = when (req.method to req.url.encodedPath) {
                "POST" to "/v1/me/playlists" -> 201 to """{"id":"$playlistId","uri":"spotify:playlist:$playlistId","name":"Pudinzinho — Fila"}"""
                else -> 200 to "{}"
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                .code(code).message("Fixture").body(body.toResponseBody()).build()
        }.build()
        try {
            val api = SpotifyRepository(SpotifyAuth(store, http, "0".repeat(32)), http)
            val created = api.createPrivatePlaylist("Pudinzinho — Fila", "Fila gerenciada")
            assertEquals(playlistId, created.id)
            val uris = (1..125).map { index ->
                "spotify:track:" + index.toString().padStart(22, 'a')
            }
            api.replacePlaylistTracks(playlistId, uris)
            api.playContext("spotify:playlist:$playlistId", offsetPosition = 0, startMs = 45_000)
            assertEquals(listOf(100, 25), batchSizes)
            assertEquals(
                listOf(
                    "POST" to "/v1/me/playlists",
                    "PUT" to "/v1/playlists/$playlistId/items",
                    "POST" to "/v1/playlists/$playlistId/items",
                    "PUT" to "/v1/me/player/play",
                ),
                calls,
            )
        } finally {
            store.clear()
        }
    }

    @Test
    fun contextTracksMaterializesAlbumTracksWithAlbumMetadata() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SecureStore(context, "queue_context_test")
        store.write("token", JSONObject().put("access_token", "fixture")
            .put("refresh_token", "fixture").put("scope", SpotifyAuth.SCOPES)
            .put("expires_at", System.currentTimeMillis() + 3_600_000).toString())
        val albumId = "b".repeat(22)
        val trackUri = "spotify:track:" + "c".repeat(22)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = """{"name":"Nosso Álbum","images":[{"url":"https://example.com/a.jpg"}],"tracks":{"items":[{"type":"track","uri":"$trackUri","name":"Faixa 1","duration_ms":210000,"artists":[{"name":"Artista"}]}],"next":null}}"""
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                .code(200).message("Fixture").body(body.toResponseBody()).build()
        }.build()
        try {
            val api = SpotifyRepository(SpotifyAuth(store, http, "0".repeat(32)), http)
            val resolved = api.contextTracks("spotify:album:$albumId")
            assertEquals("Nosso Álbum", resolved?.first)
            assertEquals(listOf(trackUri), resolved?.second?.map { it.uri })
            assertEquals("https://example.com/a.jpg", resolved?.second?.first()?.imageUrl)
        } finally {
            store.clear()
        }
    }

    @Test
    fun searchCatalogueParsesTracksAlbumsAndArtists() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SecureStore(context, "queue_search_test")
        store.write("token", JSONObject().put("access_token", "fixture")
            .put("refresh_token", "fixture").put("scope", SpotifyAuth.SCOPES)
            .put("expires_at", System.currentTimeMillis() + 3_600_000).toString())
        val albumId = "d".repeat(22)
        val artistId = "e".repeat(22)
        val trackUri = "spotify:track:" + "f".repeat(22)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = """{"tracks":{"items":[{"type":"track","uri":"$trackUri","name":"Canção","duration_ms":190000,"artists":[{"name":"Banda"}],"album":{"name":"Disco","images":[]}}],"next":null},"albums":{"items":[{"id":"$albumId","uri":"spotify:album:$albumId","name":"Disco","total_tracks":10,"artists":[{"name":"Banda"}],"images":[]}]},"artists":{"items":[{"id":"$artistId","uri":"spotify:artist:$artistId","name":"Banda","images":[]}]}}"""
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                .code(200).message("Fixture").body(body.toResponseBody()).build()
        }.build()
        try {
            val api = SpotifyRepository(SpotifyAuth(store, http, "0".repeat(32)), http)
            val result = api.searchCatalogue("Banda")
            assertEquals(listOf(trackUri), result.tracks.map { it.uri })
            assertEquals(listOf(albumId), result.albums.map { it.id })
            assertEquals(listOf(artistId), result.artists.map { it.id })
        } finally {
            store.clear()
        }
    }
}
