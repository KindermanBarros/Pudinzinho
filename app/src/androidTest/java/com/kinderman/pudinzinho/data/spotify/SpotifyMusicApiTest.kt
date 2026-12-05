package com.kinderman.pudinzinho.data.spotify

import com.kinderman.pudinzinho.data.auth.SecureStore
import com.kinderman.pudinzinho.data.auth.SpotifyAuth
import com.kinderman.pudinzinho.data.memories.MemoryCatalog
import com.kinderman.pudinzinho.data.network.HttpFailure

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SpotifyMusicApiTest {
    @Test fun quotaCooldownRetainsReasonAndRemainingSecondsWithoutRequests() = runBlocking {
        responses += 429 to """{"error":{"reason":"QUOTA_EXCEEDED"}}"""
        val first = runCatching { api.playback() }.exceptionOrNull() as HttpFailure
        assertEquals("QUOTA_EXCEEDED", first.reason)
        assertEquals("60", first.retryAfter)
        val count = requests.size
        elapsedMs += 10_000
        val blocked = runCatching { api.playback() }.exceptionOrNull() as HttpFailure
        assertEquals("QUOTA_EXCEEDED", blocked.reason)
        assertEquals("50", blocked.retryAfter)
        assertEquals(count, requests.size)
        elapsedMs += 50_000
        responses += 204 to ""
        assertNull(api.playback())
        assertEquals(count + 1, requests.size)
    }

    @Test fun weeklyHistoryRetainsTimestampsAndIndividualArtists() = runBlocking {
        responses += 200 to """{"items":[{"track":$track,"played_at":"2026-12-04T10:00:00Z"}],"next":null}"""
        val plays = api.recentListeningHistory(0)
        assertEquals(1, plays.size)
        assertEquals("Nossa música", plays.single().title)
        assertEquals(listOf("Artista"), plays.single().artists)
        assertEquals(java.time.Instant.parse("2026-12-04T10:00:00Z").toEpochMilli(), plays.single().playedAtMs)
        assertEquals("50", requests.last().url.queryParameter("limit"))
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = SecureStore(context)
    private val requests = mutableListOf<Request>()
    private val responses = ArrayDeque<Pair<Int, String>>()
    private var elapsedMs = 1000L
    private var roundTripMs = 0L
    private val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        requests += chain.request()
        val (status, body) = responses.removeFirst()
        elapsedMs += roundTripMs
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(status).message("Fixture").header("Retry-After", "60")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }).build()
    private val auth = SpotifyAuth(store, http, "0".repeat(32))
    private val api = SpotifyRepository(auth, http, elapsedRealtime = { elapsedMs })
    private val track = """{"type":"track","uri":"spotify:track:abc","name":"Nossa música","duration_ms":180000,"artists":[{"name":"Artista"}],"album":{"name":"Álbum","images":[{"url":"https://example.com/cover.jpg"}]}}"""

    @Before fun setup() {
        store.clear()
        store.write("token", JSONObject().put("access_token", "fixture-access")
            .put("refresh_token", "fixture-refresh").put("scope", SpotifyAuth.SCOPES)
            .put("expires_at", System.currentTimeMillis() + 3_600_000).toString())
    }
    @After fun cleanup() { store.clear() }

    @Test fun missingArtworkCanBeResolvedFromTrackMetadata() = runBlocking {
        responses += 200 to track
        assertEquals("https://example.com/cover.jpg", api.track("spotify:track:${"a".repeat(22)}")?.imageUrl)
        assertEquals("/v1/tracks/${"a".repeat(22)}", requests.last().url.encodedPath)
    }

    @Test fun queueAddAndOrderedPlaybackUseCorrectPayload() = runBlocking {
        val first = "spotify:track:" + "a".repeat(22)
        val second = "spotify:track:" + "b".repeat(22)
        responses += 204 to ""
        api.addToQueue(first, "phone")
        assertEquals("POST", requests.last().method)
        assertEquals("/v1/me/player/queue", requests.last().url.encodedPath)
        assertEquals(first, requests.last().url.queryParameter("uri"))
        assertEquals("phone", requests.last().url.queryParameter("device_id"))
        responses += 204 to ""
        api.playSequence(listOf(second, first, second), "phone")
        val body = okio.Buffer().also { requests.last().body!!.writeTo(it) }.readUtf8()
        val uris = JSONObject(body).getJSONArray("uris")
        assertEquals(listOf(second, first, second), (0 until uris.length()).map { uris.getString(it) })
        assertEquals("PUT", requests.last().method)
        assertEquals("/v1/me/player/play", requests.last().url.encodedPath)
    }

    @Test fun completeSavedTracksFollowsPaginationAndDeduplicates() = runBlocking {
        responses += 200 to """{"items":[{"track":$track}],"next":"next"}"""
        responses += 200 to """{"items":[{"track":$track}],"next":null}"""
        assertEquals(1, api.allSavedTracks().size)
        assertEquals("1", requests.last().url.queryParameter("offset"))
        assertEquals(2, requests.size)
    }

    @Test fun positionedPlaybackRetainsPositionWhenSelectingFallbackDevice() = runBlocking {
        responses += 404 to "{}"
        responses += 200 to """{"devices":[{"id":"phone","is_active":false,"is_restricted":false}]}"""
        responses += 204 to ""
        val uri = "spotify:track:6iYCxsk2wgJhex5IUMyZE4"
        api.playFromPosition(uri, 84320)
        val plays = requests.filter { it.url.encodedPath == "/v1/me/player/play" }
        assertEquals(2, plays.size)
        plays.forEach { request ->
            val buffer = okio.Buffer()
            requireNotNull(request.body).writeTo(buffer)
            val payload = JSONObject(buffer.readUtf8())
            assertEquals(uri, payload.getJSONArray("uris").getString(0))
            assertEquals(84320L, payload.getLong("position_ms"))
        }
        assertEquals("phone", plays.last().url.queryParameter("device_id"))
    }

    @Test fun bundledMemoriesHaveAllIdsAndOfflineArtwork() {
        val entries = context.assets.open("memories/catalog.json").bufferedReader().use {
            MemoryCatalog.parse(it.readText())
        }
        assertEquals((1..60).toList(), entries.map { it.id })
        entries.forEach { entry ->
            context.assets.open("memories/art/${entry.id}.jpg").use {
                assertTrue("Missing artwork for ${entry.id}", it.read() >= 0)
            }
        }
    }

    @Test fun playbackParsesProgressAndDeviceAndAccepts204AndNonMusic() = runBlocking {
        responses += 200 to """{"item":$track,"progress_ms":42000,"is_playing":true,"device":{"name":"Meu celular"}}"""
        responses += 204 to ""
        responses += 200 to """{"item":{"type":"episode"},"is_playing":true,"progress_ms":null}"""
        val playback = requireNotNull(api.playback())
        assertEquals("Nossa música", playback.track?.title)
        assertEquals(42_000L, playback.progressMs)
        assertEquals("Meu celular", playback.deviceName)
        assertTrue(playback.playing)
        assertNull(api.playback())
        assertNull(api.playback()?.track)
        assertEquals("/v1/me/player", requests.first().url.encodedPath)
        assertEquals("Bearer fixture-access", requests.first().header("Authorization"))
    }

    @Test fun fallsBackToCurrentlyPlayingWhenFullPlaybackIsDenied() = runBlocking {
        responses += 403 to "{}"
        responses += 200 to """{"item":$track,"is_playing":false,"progress_ms":2000}"""
        assertEquals(2_000L, api.playback()?.progressMs)
        assertEquals("/v1/me/player/currently-playing", requests.last().url.encodedPath)
    }

    @Test fun playbackCompensatesHalfRoundTripOnlyWhilePlayingAndClampsToTrackEnd() = runBlocking {
        roundTripMs = 400
        responses += 200 to """{"item":$track,"progress_ms":42000,"is_playing":true}"""
        val playing = requireNotNull(api.playback())
        assertEquals(42_200L, playing.progressMs)
        assertEquals(1400L, playing.observedAtMs)
        responses += 200 to """{"item":$track,"progress_ms":42000,"is_playing":false}"""
        assertEquals(42_000L, api.playback()?.progressMs)
        roundTripMs = 10_000
        responses += 200 to """{"item":$track,"progress_ms":179999,"is_playing":true}"""
        assertEquals(180_000L, api.playback()?.progressMs)
        responses += 200 to """{"item":$track,"progress_ms":42000,"is_playing":true}"""
        assertEquals(43_500L, api.currentlyPlaying()?.progressMs)
    }

    @Test fun savedSearchTopRecentAndQueueUseTheirOwnEndpointsAndCursors() = runBlocking {
        responses += 200 to """{"items":[{"track":$track},{"track":null}],"next":"next"}"""
        val saved = api.tracks(MusicCollection.Saved)
        assertEquals(1, saved.tracks.size)
        assertEquals("2", saved.nextCursor)
        assertEquals("/v1/me/tracks", requests.last().url.encodedPath)
        responses += 200 to """{"tracks":{"items":[$track],"next":null}}"""
        api.tracks(MusicCollection.Search, "10", "amor & saudade")
        assertEquals("amor & saudade", requests.last().url.queryParameter("q"))
        assertEquals("10", requests.last().url.queryParameter("offset"))
        assertEquals("10", requests.last().url.queryParameter("limit"))
        responses += 200 to """{"items":[$track],"next":null}"""
        api.tracks(MusicCollection.Top)
        assertEquals("/v1/me/top/tracks", requests.last().url.encodedPath)
        assertEquals("medium_term", requests.last().url.queryParameter("time_range"))
        responses += 200 to """{"items":[{"track":$track}],"next":"next","cursors":{"before":"1000"}}"""
        assertEquals("1000", api.tracks(MusicCollection.Recent, "2000").nextCursor)
        assertEquals("2000", requests.last().url.queryParameter("before"))
        assertNull(requests.last().url.queryParameter("offset"))
        responses += 200 to """{"queue":[$track,$track,{"type":"episode"}]}"""
        assertEquals(2, api.tracks(MusicCollection.Queue).tracks.size)
        assertEquals("/v1/me/player/queue", requests.last().url.encodedPath)
        assertNull(requests.last().url.query)
    }

    @Test fun playlistUsesItemsAndKeepsDuplicatesWhileSkippingNullAndLocalItems() = runBlocking {
        responses += 200 to """{"items":[{"item":$track},{"track":$track},{"item":null},{"item":{"is_local":true}}],"next":"next"}"""
        val page = api.tracks(MusicCollection.Playlist, playlistId = "a".repeat(22))
        assertEquals(2, page.tracks.size)
        assertEquals("4", page.nextCursor)
        assertEquals("/v1/playlists/${"a".repeat(22)}/items", requests.last().url.encodedPath)
        responses += 200 to """{"items":[],"next":null}"""
        assertNull(api.tracks(MusicCollection.Playlist, page.nextCursor, playlistId = "a".repeat(22)).nextCursor)
        assertEquals("4", requests.last().url.queryParameter("offset"))
    }

    @Test fun unauthorizedRequestRefreshesOnceAndPreservesGrantedScopes() = runBlocking {
        responses += 401 to "{}"
        responses += 200 to """{"access_token":"renewed","expires_in":3600}"""
        responses += 204 to ""
        assertNull(api.playback())
        assertEquals(3, requests.size)
        assertEquals("/api/token", requests[1].url.encodedPath)
        assertEquals("Bearer renewed", requests.last().header("Authorization"))
        assertFalse(auth.needsMusicAuthorization())
    }

    @Test fun rateLimitPreventsAnotherNetworkRequestDuringRetryAfter() = runBlocking {
        responses += 429 to "{}"
        assertEquals(429, (runCatching { api.playback() }.exceptionOrNull() as HttpFailure).status)
        assertEquals(429, (runCatching { api.tracks(MusicCollection.Top) }.exceptionOrNull() as HttpFailure).status)
        assertEquals(1, requests.size)
    }

    @Test fun oldSessionNeedsNewConsentAndRefreshDoesNotInventScopes() = runBlocking {
        val old = JSONObject(store.read("token")!!).put("scope", "user-read-private")
        store.write("token", old.toString())
        assertTrue(auth.needsMusicAuthorization())
        responses += 200 to """{"access_token":"renewed","expires_in":3600}"""
        auth.accessToken(forceRefresh = true)
        assertTrue(auth.needsMusicAuthorization())
        val requested = auth.authorizationUri().getQueryParameter("scope")!!.split(" ")
        assertTrue(requested.containsAll(SpotifyAuth.MUSIC_SCOPES))
    }

    @Test fun webPlaybackUpdatesDisplayWithoutEnablingSdkControlsAndRejectsOldConnection() {
        val player = SpotifyPlayer(context)
        val music = MusicTrack("spotify:track:abc", "Música", "Artista", "Álbum", 180000)
        val snapshot = WebPlayback(music, true, 5000, "Celular", 1000)
        val oldRevision = player.revision
        player.applyWebPlayback(snapshot, oldRevision)
        assertEquals(music, player.state.value.track)
        assertEquals(5000L, player.state.value.anchor.positionMs)
        assertFalse(player.state.value.connected)
        assertFalse(player.state.value.canSeek)
        player.clear()
        player.applyWebPlayback(snapshot, oldRevision)
        assertNull(player.state.value.track)
        player.applyWebPlayback(snapshot, player.revision)
        player.applyWebPlayback(null, player.revision)
        assertNull(player.state.value.track)
        assertTrue(player.state.value.paused)
    }

    @Test fun webPlaybackControlsUseOwnAuthTokenAndFallbackToAvailableDevice() = runBlocking {
        responses += 404 to "{}"
        responses += 200 to """{"devices":[{"id":"pc-1","name":"Meu PC","is_active":false,"is_restricted":false}]}"""
        responses += 204 to ""
        api.play("spotify:track:abc")
        assertEquals("PUT", requests[0].method)
        assertEquals("/v1/me/player/play", requests[0].url.encodedPath)
        assertEquals("/v1/me/player/devices", requests[1].url.encodedPath)
        assertEquals("pc-1", requests[2].url.queryParameter("device_id"))

        responses += 204 to ""
        api.play("spotify:playlist:xyz", preferredDeviceId = "pc-1")
        val playlistBody = okio.Buffer().also { requests.last().body!!.writeTo(it) }.readUtf8()
        assertEquals("spotify:playlist:xyz", JSONObject(playlistBody).getString("context_uri"))

        responses += 204 to ""
        api.pause("pc-1")
        assertEquals("/v1/me/player/pause", requests.last().url.encodedPath)

        responses += 204 to ""
        api.seek(30_000, "pc-1")
        assertEquals("30000", requests.last().url.queryParameter("position_ms"))
    }
}
