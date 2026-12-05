package com.kinderman.pudinzinho.data.lyrics

import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.auth.SecureStore
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.temporal.ChronoUnit

class LyricsPublicationStoreTest {
    private val secure = SecureStore(InstrumentationRegistry.getInstrumentation().targetContext, "lyrics-publication-test")
    private val replies = ArrayDeque<Pair<Int, String>>()
    private val requests = mutableListOf<Request>()
    private val now = System.currentTimeMillis()
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        val (code, body) = replies.removeFirst()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("fixture")
            .code(code).body(body.toResponseBody()).build()
    }.build()
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)
    private fun store() = LyricsPublicationStore(GoogleAuth(secure, http, "key", "client"), http, "fixture") { now }

    @Before fun setup() {
        secure.clear()
        secure.write("session", JSONObject().put("uid", "fixture-uid").put("email", "member-a@example.invalid")
            .put("idToken", "firebase-token").put("refreshToken", "refresh")
            .put("expiresAtMs", now + 3_600_000).toString())
    }
    @After fun cleanup() { secure.clear() }

    private fun quota(count: Int): String = JSONObject().put("updateTime", Instant.ofEpochMilli(now).toString())
        .put("fields", JSONObject()
            .put("dayStart", JSONObject().put("timestampValue", Instant.ofEpochMilli(now).truncatedTo(ChronoUnit.DAYS).toString()))
            .put("count", JSONObject().put("integerValue", count.toString()))
            .put("lastAt", JSONObject().put("timestampValue", Instant.ofEpochMilli(now - 600_001).toString()))
            .put("blockedUntil", JSONObject().put("timestampValue", Instant.EPOCH.toString()))).toString()

    @Test fun reservesQuotaAndRecordingAtomicallyBeforeCompletionWithServerTimestamps() = runBlocking {
        replies += 404 to ""
        replies += 404 to ""
        replies += 200 to "{}"
        val cloud = store()
        val claim = cloud.reserve(track, "f".repeat(64))
        assertNotNull(claim)
        val body = okio.Buffer().also { requests.last().body!!.writeTo(it) }.readUtf8()
        val writes = JSONObject(body).getJSONArray("writes")
        assertEquals(2, writes.length())
        assertEquals(false, writes.getJSONObject(0).getJSONObject("currentDocument").getBoolean("exists"))
        assertEquals("REQUEST_TIME", writes.getJSONObject(1).getJSONArray("updateTransforms")
            .getJSONObject(0).getString("setToServerValue"))
        assertTrue(requests.all { it.header("Authorization") == "Bearer firebase-token" })
        replies += 200 to "{}"
        cloud.finish(requireNotNull(claim), true)
        assertTrue(requests.last().url.encodedPath.endsWith(":commit"))
    }

    @Test fun exhaustedQuotaKnownRecordingAndConflictingReservationNeverGrantPermit() = runBlocking {
        replies += 404 to ""
        replies += 200 to quota(10)
        assertNull(store().reserve(track, "f".repeat(64)))
        assertEquals(2, requests.size)
        replies += 200 to "{}"
        assertNull(store().reserve(track, "f".repeat(64)))
        replies += 404 to ""
        replies += 200 to quota(9)
        replies += 409 to ""
        assertNull(store().reserve(track, "f".repeat(64)))
        val body = okio.Buffer().also { requests.last().body!!.writeTo(it) }.readUtf8()
        assertTrue(JSONObject(body).getJSONArray("writes").getJSONObject(0)
            .getJSONObject("currentDocument").has("updateTime"))
    }

    @Test fun missingGoogleSessionFailsClosedWithoutNetwork() = runBlocking {
        secure.clear()
        assertNull(store().reserve(track, "f".repeat(64)))
        assertTrue(requests.isEmpty())
    }
}
