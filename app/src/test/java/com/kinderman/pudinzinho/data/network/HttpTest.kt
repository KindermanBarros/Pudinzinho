package com.kinderman.pudinzinho.data.network

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

class HttpTest {
    @Test fun preservesQuotaReasonWithoutExposingResponseContent() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "61887")
            .setBody("""{"error":{"reason":"QUOTA_EXCEEDED","message":"private content"}}"""))
        val error = runCatching {
            client.newCall(Request.Builder().url(server.url("/")).build()).awaitText()
        }.exceptionOrNull() as HttpFailure
        assertEquals("QUOTA_EXCEEDED", error.reason)
        assertEquals("61887", error.retryAfter)
        assertFalse(error.message.orEmpty().contains("private content"))
    }

    @Test fun malformedRateLimitBodyStillPreservesHttpFailure() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setBody("not JSON"))
        val error = runCatching {
            client.newCall(Request.Builder().url(server.url("/")).build()).awaitText()
        }.exceptionOrNull() as HttpFailure
        assertNull(error.reason)
        assertEquals(429, error.status)
    }

    @get:Rule val server = MockWebServer()
    private val client = OkHttpClient.Builder().callTimeout(2, TimeUnit.SECONDS).build()

    @Test fun returnsBody() = runBlocking {
        server.enqueue(MockResponse().setBody("response"))
        assertEquals("response", client.newCall(Request.Builder().url(server.url("/")).build()).awaitText())
    }

    @Test fun boundedReadsAcceptTheLimitAndRejectLargerBodies() = runBlocking {
        server.enqueue(MockResponse().setBody("1234"))
        assertEquals("1234", client.newCall(Request.Builder().url(server.url("/")).build()).awaitText(4))
        server.enqueue(MockResponse().setBody("12345"))
        try {
            client.newCall(Request.Builder().url(server.url("/")).build()).awaitText(4)
            fail("Expected bounded response failure")
        } catch (_: IOException) { }
    }

    @Test fun preservesRateLimitStatusAndRetryAfter() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "30"))
        try {
            client.newCall(Request.Builder().url(server.url("/")).build()).awaitText()
            fail("Expected HTTP failure")
        } catch (error: HttpFailure) {
            assertEquals(429, error.status)
            assertEquals("30", error.retryAfter)
        }
    }

    @Test(timeout = 5000) fun truncatedResponseBodyFailsWithoutHangingTheCoroutine() = runBlocking {
        server.enqueue(MockResponse().setBody("x".repeat(20_000))
            .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        try {
            withTimeout(3000) {
                client.newCall(Request.Builder().url(server.url("/")).build()).awaitText()
            }
            fail("Expected a truncated-body IOException")
        } catch (expected: IOException) {
            // Cancellation/timeout would fail this test: the body error must reach the caller.
        }
    }
}
