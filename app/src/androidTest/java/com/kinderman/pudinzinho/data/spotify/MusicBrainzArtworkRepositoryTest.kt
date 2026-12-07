package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.Collections

class MusicBrainzArtworkRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("musicbrainz-artwork-test", Context.MODE_PRIVATE)
    @Volatile private var now = 1_800_000_000_000L
    private val requests = Collections.synchronizedList(mutableListOf<Pair<Long, Request>>())
    private val id = "12345678-1234-1234-1234-123456789012"
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 180_000)
    private var status = 200
    private var retry: String? = null
    private var missing = false
    private var ambiguous = false
    private var thumbnail = "http://archive.org/download/cover/cover-500.jpg"
    private var cancelWait = false
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        requests += now to request
        val body = if (request.url.host == "musicbrainz.org") {
            val album = if (request.url.queryParameter("query").orEmpty().contains("Album B")) "Album B" else "Album"
            val groups = JSONArray()
            if (!missing) groups.put(group(album, id))
            if (ambiguous) groups.put(group(album, "22345678-1234-1234-1234-123456789012"))
            JSONObject().put("release-groups", groups).toString()
        } else {
            assertEquals("coverartarchive.org", request.url.host)
            JSONObject().put("images", JSONArray().put(JSONObject().put("front", true)
                .put("approved", true).put("thumbnails", JSONObject().put("500", thumbnail)))).toString()
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
            .apply { retry?.let { header("Retry-After", it) } }.body(body.toResponseBody()).build()
    }.build()

    private fun group(title: String, id: String) = JSONObject().put("id", id).put("title", title)
        .put("score", 100).put("artist-credit", JSONArray().put(JSONObject()
            .put("name", "Artist").put("artist", JSONObject().put("name", "Artist"))))
    private fun repository() = MusicBrainzArtworkRepository(http, prefs, { now }, { delay ->
        if (cancelWait) throw CancellationException("cancelled")
        now += delay
    })
    @Before fun setup() { prefs.edit().clear().commit() }
    @After fun cleanup() { prefs.edit().clear().commit() }

    @Test fun sameAlbumReusesPersistentCoverAndIdentifiesBothSpacedCalls() = runBlocking {
        val source = repository().coverUrl(track)
        assertEquals("https://archive.org/download/cover/cover-500.jpg", source)
        assertEquals(source, repository().coverUrl(track.copy(uri = "spotify:track:${"b".repeat(22)}",
            artist = "Artist, Guest", artists = listOf("Artist", "Guest"))))
        assertEquals(2, requests.size)
        assertTrue(requests[1].first - requests[0].first >= 1000)
        requests.forEach { (_, request) ->
            assertTrue(request.header("User-Agent").orEmpty().startsWith("Pudinzinho/"))
            assertTrue(request.header("User-Agent").orEmpty().contains("github.com/KindermanBarros/Pudinzinho"))
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
        }
        val search = requests.first().second.url
        assertEquals("5", search.queryParameter("limit"))
        assertEquals("json", search.queryParameter("fmt"))
        assertEquals("releasegroup:\"Album\" AND artist:\"Artist\"", search.queryParameter("query"))
    }

    @Test fun expandedLookupCacheRetainsOneThousandAlbumsWithoutBulkRequests() = runBlocking {
        val edit = prefs.edit()
        repeat(999) { index -> edit.putString("album:fixture:$index", JSONObject()
            .put("until", now + 86_400_000).put("url", "https://archive.org/cover.jpg").toString()) }
        edit.commit()
        assertNotNull(repository().coverUrl(track))
        assertEquals(1000, prefs.all.keys.count { it.startsWith("album:") })
        assertNotNull(repository().coverUrl(track.copy(album = "Album B")))
        assertEquals(1000, prefs.all.keys.count { it.startsWith("album:") })
        assertEquals(4, requests.size)
    }

    @Test fun concurrentInstancesSerializeAllAlbumMetadataCalls() = runBlocking {
        listOf(async { repository().coverUrl(track) },
            async { repository().coverUrl(track.copy(album = "Album B")) }).awaitAll()
        assertEquals(4, requests.size)
        assertTrue(requests.zipWithNext().all { (a, b) -> b.first - a.first >= 1000 })
    }

    @Test fun missingMatchesAreCachedAcrossRecreationUntilExpiry() = runBlocking {
        missing = true
        assertNull(repository().coverUrl(track))
        assertNull(repository().coverUrl(track))
        assertEquals(1, requests.size)
        now += 86_400_001
        missing = false
        assertNotNull(repository().coverUrl(track))
        assertEquals(3, requests.size)
    }

    @Test fun ambiguousAlbumDoesNotGuessOrRequestCoverArt() = runBlocking {
        ambiguous = true
        assertNull(repository().coverUrl(track))
        assertEquals(1, requests.size)
    }

    @Test fun unsafeThumbnailIsRejectedAndMissingMetadataMakesNoCalls() = runBlocking {
        assertNull(repository().coverUrl(track.copy(album = "")))
        assertTrue(requests.isEmpty())
        thumbnail = "https://archive.org.evil.test/cover.jpg"
        assertNull(repository().coverUrl(track))
        assertEquals(2, requests.size)
    }

    @Test fun serverCooldownSurvivesRecreationAndAlsoBlocksOtherAlbums() = runBlocking {
        status = 429
        retry = "120"
        assertNull(repository().coverUrl(track))
        now += 60_000
        status = 200
        assertNull(repository().coverUrl(track.copy(album = "Album B")))
        assertEquals(1, requests.size)
        now += 60_001
        assertNotNull(repository().coverUrl(track.copy(album = "Album B")))
        assertEquals(3, requests.size)
    }

    @Test fun cancellationDoesNotCreateANegativeAlbumEntry() = runBlocking {
        cancelWait = true
        try {
            repository().coverUrl(track)
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
        assertEquals(1, requests.size)
        cancelWait = false
        assertNotNull(repository().coverUrl(track))
        assertEquals(3, requests.size)
    }
}
