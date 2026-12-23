package com.kinderman.pudinzinho.data.spotify

import com.kinderman.pudinzinho.core.Couple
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
            val failed = runCatching {
                api.replacePlaylistTracks(playlistId, uris) { batch ->
                    check(batch == 0) { "Concurrent edit" }
                }
            }
            assertTrue(failed.isFailure)
            assertEquals(listOf(100, 25, 100), batchSizes)
            assertEquals("PUT" to "/v1/playlists/$playlistId/items", calls.last())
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

    @Test fun validatesPrivateOwnerAndReadsLivePlaylistWithoutCache() = runBlocking {
        val store = SecureStore(InstrumentationRegistry.getInstrumentation().targetContext, "live_queue_test")
        store.write("token", JSONObject().put("access_token", "fixture")
            .put("refresh_token", "fixture").put("scope", SpotifyAuth.SCOPES)
            .put("expires_at", System.currentTimeMillis() + 3_600_000).toString())
        val id = "p".repeat(22)
        var version = 1
        val song = """{"uri":"spotify:track:${"a".repeat(22)}","name":"A","album":{}}"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = when {
                req.url.encodedPath.endsWith("/queue") ->
                    """{"currently_playing":$song,"queue":[$song,null,$song]}"""
                req.url.encodedPath.endsWith("/items") ->
                    """{"items":[{"item":$song}],"total":1,"next":null}"""
                else -> """{"id":"$id","owner":{"id":"me"},"public":false,"snapshot_id":"$version"}"""
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200)
                .message("Fixture").body(body.toResponseBody()).build()
        }.build()
        try {
            val api = SpotifyRepository(SpotifyAuth(store, http, "0".repeat(32)), http)
            assertTrue(runCatching { api.managedVersion(id, "other") }.isFailure)
            assertEquals("1", api.managedVersion(id, "me"))
            version++
            assertEquals("2", api.managedVersion(id, "me"))
            assertEquals("A", api.managedTracks(id).single().title)
            val live = api.liveQueue()
            assertEquals("A", live.current?.title)
            assertEquals(listOf("A", null, "A"), live.next.map { it?.title })
        } finally {
            store.clear()
        }
    }

    @Test fun editsOnlyThePrivateCopyAndDetectsStalePlaybackAndConflicts() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SecureStore(context, "queue_managed_fixture")
        val prefs = context.getSharedPreferences("queue_managed_fixture_ids", 0)
        val sessions = QueueSessionStore(prefs)
        val owner = Couple.members.first().spotifyId
        val id = "p".repeat(22)
        val uri = "spotify:playlist:$id"
        store.write("token", JSONObject().put("access_token", "fixture")
            .put("partner_id", owner).put("scope", SpotifyAuth.SCOPES)
            .put("expires_at", System.currentTimeMillis() + 3_600_000).toString())
        fun song(c: Char) = """{"name":"$c","album":{},"uri":"spotify:track:${c.toString().repeat(22)}"}"""
        var playing = "abc"
        var saved = ""
        var source = "spotify:album:original"
        var version = 0
        var starts = 0
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val request = req.body?.let {
                val buffer = okio.Buffer()
                it.writeTo(buffer)
                JSONObject(buffer.readUtf8())
            }
            val body = when (req.method + " " + req.url.encodedPath) {
                "GET /v1/me/player" -> """{"item":${song('a')},"progress_ms":42000,
                    "device":{"id":"phone"},"context":{"uri":"$source"}}"""
                "GET /v1/me/player/queue" -> """{"currently_playing":${song('a')},
                    "queue":[${playing.drop(1).map(::song).joinToString()}]}"""
                "POST /v1/me/playlists" -> {
                    check(request?.getBoolean("public") == false)
                    """{"id":"$id","uri":"$uri"}"""
                }
                "GET /v1/playlists/$id" -> """{"id":"$id","owner":{"id":"$owner"},
                    "public":false,"snapshot_id":"$version"}"""
                "POST /v1/playlists/$id/items" -> {
                    val payload = checkNotNull(request)
                    val pos = payload.getInt("position")
                    val added = payload.getJSONArray("uris").getString(0).last()
                    saved = saved.take(pos) + added + saved.drop(pos)
                    version++
                    """{"snapshot_id":"$version"}"""
                }
                "DELETE /v1/playlists/$id/items" -> {
                    val payload = checkNotNull(request)
                    check(payload.getString("snapshot_id") == version.toString())
                    val items = payload.getJSONArray("items")
                    val removed = (0 until items.length()).map { items.getJSONObject(it).getString("uri").last() }
                    saved = saved.filterNot { it in removed }
                    version++
                    """{"snapshot_id":"$version"}"""
                }
                "PUT /v1/playlists/$id/items" -> {
                    val payload = checkNotNull(request)
                    if (payload.has("range_start")) {
                        check(payload.getString("snapshot_id") == version.toString())
                        check(payload.getInt("range_start") == 1 && payload.getInt("insert_before") == 3)
                        saved = "abc"
                    } else {
                        val items = payload.getJSONArray("uris")
                        saved = (0 until items.length()).map { items.getString(it).last() }.joinToString("")
                    }
                    version++
                    """{"snapshot_id":"$version"}"""
                }
                "GET /v1/playlists/$id/items" -> {
                    val items = saved.map { """{"item":${song(it)}}""" }.joinToString()
                    """{"items":[$items],"total":${saved.length}}"""
                }
                "PUT /v1/me/player/play" -> {
                    val payload = checkNotNull(request)
                    check(payload.getString("context_uri") == uri && payload.getInt("position_ms") == 42000)
                    check(payload.getJSONObject("offset").getInt("position") == 0)
                    check(req.url.queryParameter("device_id") == "phone")
                    source = uri
                    playing = saved
                    starts++
                    "{}"
                }
                else -> error("Unexpected request")
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200)
                .message("Fixture").body(body.toResponseBody()).build()
        }.build()
        try {
            val auth = SpotifyAuth(store, http, "0".repeat(32))
            auth.syncState()
            val queue = ManagedQueue(SpotifyRepository(auth, http), auth, sessions)
            val initial = queue.read(owner, null)
            val original = initial.session(null, "?").first
            val edited = original.move(original.upcoming.last().id, -1)
            queue.apply(initial, original, edited, activate = true, reactivate = false)
            assertEquals("acb", playing)
            assertEquals(id, sessions.managedPlaylistId(owner))
            val active = queue.read(owner, initial)
            val before = active.session(null, "?").first
            queue.apply(active, before, before.move(before.upcoming.last().id, -1), false, false)
            assertEquals("abc", saved)
            assertEquals(null, queue.read(owner, active).cursor)
            playing = saved
            val refreshed = queue.read(owner, active)
            val live = refreshed.session(null, "?").first
            version++
            assertTrue(runCatching { queue.apply(refreshed, live, live.clearUpcoming(), false, false) }.isFailure)
            assertEquals("abc", saved)
            queue.apply(queue.read(owner, null), live, live.clearUpcoming(), false, false)
            assertEquals("a", saved)
            playing = saved
            val cleared = queue.read(owner, null)
            val onlyCurrent = cleared.session(null, "?").first
            val added = onlyCurrent.append(before.upcoming.first(), playNext = true)
            queue.apply(cleared, onlyCurrent, added, false, false)
            assertEquals("ac", saved)
            playing = saved
            val withNext = queue.read(owner, null)
            val current = withNext.session(null, "?").first
            val duplicate = current.append(current.upcoming.first().copy(id = "copy"))
            queue.apply(withNext, current, duplicate, false, false)
            assertEquals("acc", saved)
            playing = saved
            val repeated = queue.read(owner, null)
            val both = repeated.session(null, "?").first
            queue.apply(repeated, both, both.remove(both.upcoming.last().id), false, false)
            assertEquals("ac", saved)
            assertEquals(1, starts)
        } finally {
            sessions.saveManagedPlaylistId(owner, null)
            store.clear()
        }
    }
}
