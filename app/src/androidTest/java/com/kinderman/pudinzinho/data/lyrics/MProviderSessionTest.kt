package com.kinderman.pudinzinho.data.lyrics

import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.data.auth.SecureStore
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class MProviderSessionTest {
    private val store = SecureStore(InstrumentationRegistry.getInstrumentation().targetContext, "mxm_session_test")
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Song", "Artist", "Album", 60_000)
    private val requests = Collections.synchronizedList(mutableListOf<Request>())
    private var now = 1_000_000L
    private val rich = """{"message":{"header":{"status_code":200},"body":{"macro_calls":{"track.richsync.get":{"message":{"header":{"status_code":200},"body":{"richsync":{"richsync_body":"[{\"ts\":1,\"te\":3,\"l\":[{\"c\":\"Our \",\"o\":0},{\"c\":\"song\",\"o\":1}]}]"}}}}}}}}"""
    private fun token(value: String) = """{"message":{"header":{"status_code":200},"body":{"user_token":"$value"}}}"""
    private fun status(value: Int) = """{"message":{"header":{"status_code":$value},"body":{}}}"""
    private fun client(answer: (Request) -> Pair<Int, String>) = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        val (code, body) = answer(chain.request())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("fixture")
            .code(code).body(body.toResponseBody()).build()
    }.build()
    private fun tokens() = requests.count { it.url.encodedPath.endsWith("token.get") }

    @Before fun reset() { store.clear() }
    @After fun clear() { store.clear() }

    @Test fun concurrentLookupsShareTokenAndReuseEncryptedSessionAcrossRecreation() = runBlocking {
        val http = client { request ->
            if (request.url.encodedPath.endsWith("token.get")) {
                Thread.sleep(50)
                200 to token("session-one")
            } else 200 to rich
        }
        val provider = MProvider(http, store) { now }
        coroutineScope {
            val first = async { provider.find(track) }
            val second = async { provider.find(track) }
            assertNotNull(first.await())
            assertNotNull(second.await())
        }
        now += 61_000
        assertNotNull(MProvider(http, store) { now }.find(track))
        assertEquals(1, tokens())
    }

    @Test fun rejectedCachedTokenRefreshesOnceForHttpAndNestedApiFailures() = runBlocking {
        for (httpFailure in listOf(true, false)) {
            store.clear()
            requests.clear()
            val issued = AtomicInteger()
            var reject = false
            val http = client { request ->
                when {
                    request.url.encodedPath.endsWith("token.get") -> 200 to token("session-${issued.incrementAndGet()}")
                    reject && request.url.queryParameter("usertoken") == "session-1" ->
                        if (httpFailure) 401 to "" else 200 to
                            """{"message":{"header":{"status_code":200},"body":{"macro_calls":{"track.richsync.get":${status(401)}}}}}"""
                    else -> 200 to rich
                }
            }
            val provider = MProvider(http, store) { now }
            assertNotNull(provider.find(track))
            reject = true
            assertNotNull(provider.find(track))
            assertEquals(2, tokens())
            assertEquals(5, requests.size)
        }
    }

    @Test fun transportFailureRetriesOnceButTokenRejectionBacksOff() = runBlocking {
        var failTransport = true
        var reject = false
        val http = client { request ->
            if (failTransport) { failTransport = false; throw IOException("temporary disconnect") }
            when {
                reject -> 200 to status(401)
                request.url.encodedPath.endsWith("token.get") -> 200 to token("session")
                else -> 200 to rich
            }
        }
        val provider = MProvider(http, store) { now }
        assertNotNull(provider.find(track))
        assertEquals(2, tokens())
        store.clear()
        reject = true
        val blocked = MProvider(http, store) { now }
        assertNull(blocked.find(track))
        val count = requests.size
        assertNull(MProvider(http, store) { now }.find(track))
        assertEquals(count, requests.size)
        now += 60_001
        assertNull(blocked.find(track))
        assertEquals(count + 1, requests.size)
    }

    @Test fun repeatedLookupRejectionIsBoundedAndServerRateLimitSurvivesRecreation() = runBlocking {
        val rejected = client { request ->
            200 to if (request.url.encodedPath.endsWith("token.get")) token("rejected") else status(401)
        }
        val provider = MProvider(rejected, store) { now }
        assertNull(provider.find(track))
        assertEquals(4, requests.size)
        assertNull(provider.find(track))
        assertEquals(4, requests.size)
        for (retryAfter in listOf("120", "Thu, 1 Jan 1970 00:20:00 GMT")) {
            store.clear()
            now = 1_000_000L
            requests.clear()
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                requests += chain.request()
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("limited")
                    .code(429).header("Retry-After", retryAfter).body("".toResponseBody()).build()
            }.build()
            assertNull(MProvider(http, store) { now }.find(track))
            now += 61_000
            assertNull(MProvider(http, store) { now }.find(track))
            assertEquals(1, requests.size)
            now += 200_000
            assertNull(MProvider(http, store) { now }.find(track))
            assertEquals(2, requests.size)
        }
    }

    @Test fun missingSongDoesNotBackOffOtherLookupsOrDiscardSession() = runBlocking {
        var missing = true
        val http = client { request ->
            when {
                request.url.encodedPath.endsWith("token.get") -> 200 to token("session")
                missing -> 404 to ""
                else -> 200 to rich
            }
        }
        val provider = MProvider(http, store) { now }
        assertNull(provider.find(track))
        missing = false
        assertNotNull(provider.find(track))
        assertEquals(1, tokens())
        assertEquals(3, requests.size)
    }
}
