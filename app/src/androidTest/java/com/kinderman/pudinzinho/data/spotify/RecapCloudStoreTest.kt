package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.auth.SecureStore
import com.kinderman.pudinzinho.data.network.HttpFailure
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.Instant

class RecapCloudStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("recap-cloud-test", Context.MODE_PRIVATE)
    private val secure = SecureStore(context, "recap-cloud-auth-test")
    private val history = ListeningHistoryStore(prefs)
    private val replies = ArrayDeque<Pair<Int, String>>()
    private val requests = mutableListOf<Request>()
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        val (status, body) = replies.removeFirst()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(status).message("fixture").body(body.toResponseBody()).build()
    }.build()
    private val now = System.currentTimeMillis()
    private val own = Couple.memberA.spotifyId
    private val peer = Couple.memberB.spotifyId
    private val play = ListeningPlay("spotify:track:${"a".repeat(22)}", "Song", listOf("Artist"), now - 1000, 180_000)
    private val stamp = Instant.ofEpochMilli(now).toString()
    private lateinit var cloud: RecapCloudStore

    @Before fun setup() {
        prefs.edit().clear().commit()
        secure.clear()
        secure.write("session", JSONObject().put("uid", "fixture-uid").put("email", "member-a@example.invalid")
            .put("idToken", "firebase-token").put("refreshToken", "refresh")
            .put("expiresAtMs", now + 3_600_000).toString())
        cloud = RecapCloudStore(GoogleAuth(secure, http, "key", "client"), http, history, prefs, "fixture")
    }
    @After fun clear() { prefs.edit().clear().commit(); secure.clear() }

    @Test fun sdkMutableObservationsRoundTripAndUnchangedSyncDoesNotWrite() = runBlocking {
        cloud = RecapCloudStore(GoogleAuth(secure, http, "key", "client"), http, history, prefs,
            "fixture", "observedRecaps")
        val observed = play.copy(album = "Album", listenedMs = 500, observedUntilMs = now)
        history.merge(own, listOf(observed), now)
        replies += 404 to ""
        replies += 404 to ""
        replies += 200 to "{}"
        replies += 200 to "[]"
        cloud.sync(own, now)
        val commit = body(requests.first { it.url.encodedPath.endsWith(":commit") })
        val fields = commit.getJSONArray("writes").getJSONObject(0).getJSONObject("update").getJSONObject("fields")
        assertEquals(500, fields.getJSONObject("listenedMs").getInt("integerValue"))
        assertEquals("Album", fields.getJSONObject("album").getString("stringValue"))
        val sdkDocument = document(own, observed).put("name",
            "projects/fixture/databases/(default)/documents/observedRecaps/$own/plays/${RecapCloudStore.eventId(observed)}")
        sdkDocument.getJSONObject("fields").put("album", JSONObject().put("stringValue", "Album"))
            .put("listenedMs", JSONObject().put("integerValue", "500"))
            .put("observedUntil", JSONObject().put("timestampValue", stamp))
        replies += 200 to metadata()
        replies += 200 to page(sdkDocument)
        replies += 404 to ""
        cloud.sync(own, now)
        assertEquals(1, requests.count { it.url.encodedPath.endsWith(":commit") })
        assertEquals(observed, history.read(own, now).single())
        val updated = observed.copy(listenedMs = 1000, observedUntilMs = now + 1000)
        history.merge(own, listOf(updated), now + 1000)
        replies += 200 to metadata()
        replies += 404 to ""
        replies += 200 to "{}"
        replies += 200 to "[]"
        cloud.sync(own, now + 1000)
        assertEquals(2, requests.count { it.url.encodedPath.endsWith(":commit") })
        assertTrue(requests.all { it.header("Authorization") == "Bearer firebase-token" })
        assertTrue(requests.none { it.url.host.contains("spotify") || it.url.encodedPath.contains("/recaps/") })
        assertTrue(replies.isEmpty())
    }

    @Test fun syncReadsPartnerAndUploadsOnlyOwnNewObservationsWithFirebaseToken() = runBlocking {
        history.merge(own, listOf(play), now)
        replies += 404 to ""
        replies += 200 to metadata()
        replies += 200 to page(document(peer, play.copy(title = "Her song")))
        replies += 200 to "{}"
        replies += 200 to "[]"
        cloud.sync(own, now)
        assertEquals("Her song", history.read(peer, now).single().title)
        assertTrue(requests.all { it.header("Authorization") == "Bearer firebase-token" })
        val commit = body(requests.first { it.url.encodedPath.endsWith(":commit") }).getJSONArray("writes")
        assertEquals(2, commit.length())
        assertTrue(commit.getJSONObject(0).getJSONObject("update").getString("name").contains("/recaps/$own/plays/"))
        assertEquals("REQUEST_TIME", commit.getJSONObject(0).getJSONArray("updateTransforms")
            .getJSONObject(0).getString("setToServerValue"))
        replies += 200 to metadata()
        replies += 200 to page(document(own, play))
        replies += 200 to metadata()
        replies += 200 to "{}"
        replies += 200 to "[]"
        cloud.sync(own, now)
        val lastCommit = body(requests.last { it.url.encodedPath.endsWith(":commit") })
        assertEquals(1, lastCommit.getJSONArray("writes").length())
        assertTrue(replies.isEmpty())
    }

    @Test fun failedUploadRetainsLocalHistoryAndCanRetryWithoutLosingPlays() = runBlocking {
        history.merge(own, listOf(play), now)
        replies += 404 to ""
        replies += 404 to ""
        replies += 503 to ""
        try { cloud.sync(own, now); fail() }
        catch (error: HttpFailure) { assertEquals(503, error.status) }
        assertEquals(listOf(play), history.read(own, now))
        replies += 404 to ""
        replies += 404 to ""
        replies += 200 to "{}"
        replies += 200 to "[]"
        cloud.sync(own, now)
        assertTrue(replies.isEmpty())
    }

    @Test fun rejectsMismatchedSpotifyAccountBeforeAnyDatabaseCall() = runBlocking {
        try { cloud.sync(peer, now); fail() }
        catch (_: IllegalArgumentException) { }
        assertTrue(requests.isEmpty())
    }

    @Test fun peerDownloadFailureStillUploadsOwnCachedHistory() = runBlocking {
        history.merge(own, listOf(play), now)
        replies += 404 to ""
        replies += 503 to ""
        replies += 200 to "{}"
        replies += 200 to "[]"
        try { cloud.sync(own, now); fail() }
        catch (error: HttpFailure) { assertEquals(503, error.status) }
        val commit = requests.single { it.url.encodedPath.endsWith(":commit") }
        assertEquals(2, body(commit).getJSONArray("writes").length())
        assertEquals(listOf(play), history.read(own, now))
        assertTrue(replies.isEmpty())
    }

    @Test fun paginationUsesTimestampAndDocumentNameToKeepEqualTimeObservations() = runBlocking {
        val documents = (0 until 500).map { index -> document(own, play.copy(
            trackUri = "spotify:track:${index.toString(36).padStart(22, '0')}",
        )) }
        replies += 200 to metadata()
        replies += 200 to JSONArray().apply { documents.forEach { put(JSONObject().put("document", it)) } }.toString()
        replies += 200 to "[]"
        replies += 404 to ""
        replies += 200 to "{}"
        replies += 200 to "[]"
        cloud.sync(own, now)
        assertEquals(500, history.read(own, now).size)
        val queries = requests.filter { it.url.encodedPath.endsWith(":runQuery") }
        val next = body(queries[1]).getJSONObject("structuredQuery").getJSONObject("startAt")
        assertEquals(false, next.getBoolean("before"))
        assertEquals(2, next.getJSONArray("values").length())
        assertEquals(stamp, prefs.getString("cloud-cursor:$own", null))
    }

    @Test fun defersCheckpointWhenClockSkewLeavesIncomingPlayInTheFutureAndRecoversLater() = runBlocking {
        val futurePlay = play.copy(playedAtMs = now + 120_000)
        // First sync at `now`: own=404, peer=200 metadata + page(futurePlay) + []
        replies += 404 to ""
        replies += 200 to metadata()
        replies += 200 to page(document(peer, futurePlay))
        replies += 200 to "{}"
        replies += 200 to "[]"
        cloud.sync(own, now)
        assertTrue(history.read(peer, now).isEmpty())
        assertEquals(null, prefs.getString("cloud-cursor:$peer", null))

        // Second sync at `now + 120_000`: own=404, peer=200 metadata + page(futurePlay)
        replies += 404 to ""
        replies += 200 to metadata()
        replies += 200 to page(document(peer, futurePlay))
        replies += 200 to "{}"
        replies += 200 to "[]"
        cloud.sync(own, now + 120_000)
        assertEquals(listOf(futurePlay), history.read(peer, now + 120_000))
        assertEquals(stamp, prefs.getString("cloud-cursor:$peer", null))
        assertTrue(replies.isEmpty())
    }

    private fun body(request: Request) = JSONObject(okio.Buffer().also {
        requireNotNull(request.body).writeTo(it)
    }.readUtf8())
    private fun metadata() = JSONObject().put("fields", JSONObject()
        .put("updatedAt", JSONObject().put("timestampValue", stamp))).toString()
    private fun page(document: JSONObject) = JSONArray().put(JSONObject().put("document", document)).toString()
    private fun document(account: String, play: ListeningPlay) = JSONObject()
        .put("name", "projects/fixture/databases/(default)/documents/recaps/$account/plays/${RecapCloudStore.eventId(play)}")
        .put("fields", JSONObject()
            .put("trackUri", JSONObject().put("stringValue", play.trackUri))
            .put("title", JSONObject().put("stringValue", play.title))
            .put("artistsJson", JSONObject().put("stringValue", JSONArray(play.artists).toString()))
            .put("durationMs", JSONObject().put("integerValue", play.durationMs.toString()))
            .put("playedAt", JSONObject().put("timestampValue", Instant.ofEpochMilli(play.playedAtMs).toString()))
            .put("recordedAt", JSONObject().put("timestampValue", stamp)))
}
