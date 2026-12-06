package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.data.auth.GoogleAuth
import com.kinderman.pudinzinho.data.auth.SecureStore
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

class SharedLikesCloudStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("likes-cloud-test", Context.MODE_PRIVATE)
    private val secure = SecureStore(context, "likes-cloud-test")
    private val local = SharedLikesStore(prefs)
    private val requests = mutableListOf<Request>()
    private val replies = ArrayDeque<Pair<Int, String>>()
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        val (status, body) = replies.removeFirst()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(status).message("fixture").body(body.toResponseBody()).build()
    }.build()
    private val own = Couple.memberA.spotifyId
    private val peer = Couple.memberB.spotifyId
    private val uri = "spotify:track:${"a".repeat(22)}"
    private lateinit var cloud: SharedLikesCloudStore

    @Before fun setup() {
        prefs.edit().clear().commit()
        secure.clear()
        secure.write("session", JSONObject().put("uid", "fixture").put("email", "member-a@example.invalid")
            .put("idToken", "token").put("refreshToken", "refresh")
            .put("expiresAtMs", System.currentTimeMillis() + 3_600_000).toString())
        cloud = SharedLikesCloudStore(GoogleAuth(secure, http, "key", "client"), http, local, "fixture")
    }
    @After fun clear() { prefs.edit().clear().commit(); secure.clear() }

    @Test fun publishesOnlyOwnUrisAndDownloadsCompletePartnerSnapshot() = runBlocking {
        local.save(own, listOf(uri))
        replies += 404 to ""
        replies += 200 to "{}"
        replies += 200 to manifest("version", 1)
        replies += 200 to snapshot(listOf(uri))
        cloud.sync(own)
        assertEquals(setOf(uri), local.read(peer))
        assertTrue(requests.all { it.header("Authorization") == "Bearer token" })
        val writes = body(requests.first { it.url.encodedPath.endsWith(":commit") }).getJSONArray("writes")
        assertEquals(2, writes.length())
        assertTrue(writes.getJSONObject(0).getJSONObject("update").getString("name")
            .contains("/sharedLikes/$own/parts/"))
        assertFalse(writes.toString().contains("email"))
        assertTrue(replies.isEmpty())
    }

    @Test fun emptySnapshotClearsRemovedLikesButMissingOrIncompleteSnapshotKeepsCache() = runBlocking {
        local.save(peer, listOf(uri))
        replies += 404 to ""
        cloud.sync(own)
        assertEquals(setOf(uri), local.read(peer))
        replies += 200 to manifest("version", 1)
        replies += 200 to snapshot(listOf(uri), includePart = false)
        try { cloud.sync(own); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(setOf(uri), local.read(peer))
        replies += 200 to manifest("version", 0)
        replies += 200 to snapshot(emptyList())
        cloud.sync(own)
        assertEquals(emptySet<String>(), local.read(peer))
    }

    @Test fun largeSnapshotsAreChunkedAndNeverPublishImportedPartnerLikes() = runBlocking {
        local.save(own, (0..500).map { "spotify:track:${it.toString().padStart(22, '0')}" })
        local.save(peer, listOf(uri))
        replies += 404 to ""
        replies += 200 to "{}"
        replies += 404 to ""
        cloud.sync(own)
        val writes = body(requests.first { it.url.encodedPath.endsWith(":commit") }).getJSONArray("writes")
        assertEquals(3, writes.length())
        assertFalse(writes.toString().contains("/sharedLikes/$peer/"))
    }

    @Test fun mismatchedGoogleAccountCannotUploadOrRead() = runBlocking {
        try { cloud.sync(peer); fail() } catch (_: IllegalArgumentException) { }
        assertTrue(requests.isEmpty())
    }

    @Test fun unchangedOwnSnapshotSkipsWritesAndShrinkingSnapshotDeletesObsoleteParts() = runBlocking {
        local.save(own, emptyList())
        val emptyRevision = java.security.MessageDigest.getInstance("SHA-256")
            .digest(byteArrayOf()).joinToString("") { "%02x".format(it) }
        replies += 200 to manifest(emptyRevision, 0)
        replies += 404 to ""
        cloud.sync(own)
        assertFalse(requests.any { it.url.encodedPath.endsWith(":commit") })
        replies += 200 to manifest("old", 2)
        replies += 200 to "{}"
        replies += 404 to ""
        cloud.sync(own)
        val writes = body(requests.single { it.url.encodedPath.endsWith(":commit") }).getJSONArray("writes")
        assertEquals(3, writes.length())
        assertTrue(writes.getJSONObject(0).getString("delete").endsWith("/000"))
        assertTrue(writes.getJSONObject(1).getString("delete").endsWith("/001"))
    }

    private fun manifest(revision: String, count: Int) = JSONObject().put("fields", JSONObject()
        .put("revision", JSONObject().put("stringValue", revision))
        .put("count", JSONObject().put("integerValue", count.toString()))).toString()

    private fun body(request: Request) = JSONObject(okio.Buffer().also {
        requireNotNull(request.body).writeTo(it)
    }.readUtf8())

    private fun snapshot(uris: List<String>, includePart: Boolean = true): String {
        fun text(value: String) = JSONObject().put("stringValue", value)
        fun doc(id: String, fields: JSONObject) = JSONObject().put("document", JSONObject()
            .put("name", "projects/fixture/databases/(default)/documents/sharedLikes/$peer/parts/$id")
            .put("fields", fields.put("revision", text("version"))))
        return JSONArray().apply {
            put(doc("manifest", JSONObject().put("count", JSONObject().put("integerValue", if (uris.isEmpty()) "0" else "1"))))
            if (uris.isNotEmpty() && includePart) put(doc("000", JSONObject().put("uris", text(uris.joinToString("\n")))))
        }.toString()
    }
}
