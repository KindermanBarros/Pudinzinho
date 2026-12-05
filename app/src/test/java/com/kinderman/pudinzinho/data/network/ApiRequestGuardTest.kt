package com.kinderman.pudinzinho.data.network

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class ApiRequestGuardTest {
    @Test fun concurrentLimitFailsBeforeOpeningAnotherRequest() {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val guard = ApiRequestGuard(mapOf("example.test" to ApiRequestGuard.Limit(10, 1)))
        val client = OkHttpClient.Builder().addInterceptor(guard).addInterceptor { chain ->
            entered.countDown()
            check(release.await(2, java.util.concurrent.TimeUnit.SECONDS))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("fixture")
                .code(200).body("".toResponseBody()).build()
        }.build()
        val request = Request.Builder().url("https://example.test/test").build()
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val first = executor.submit<Boolean> { client.newCall(request).execute().use { it.isSuccessful } }
            assertTrue(entered.await(1, java.util.concurrent.TimeUnit.SECONDS))
            assertTrue(runCatching { client.newBuilder().build().newCall(request).execute() }
                .exceptionOrNull() is HttpFailure)
            release.countDown()
            assertTrue(first.get(1, java.util.concurrent.TimeUnit.SECONDS))
        } finally { release.countDown(); executor.shutdownNow() }
    }

    @Test fun serverDateCooldownDoesNotBlockUnrelatedHosts() {
        var now = 1_000_000L
        var calls = 0
        val guard = ApiRequestGuard(nowMs = { now })
        val client = OkHttpClient.Builder().addInterceptor(guard).addInterceptor { chain ->
            calls++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("fixture")
                .code(if (chain.request().url.host == "limited.test") 429 else 200)
                .header("Retry-After", "Thu, 1 Jan 1970 00:20:00 GMT").body("".toResponseBody()).build()
        }.build()
        fun get(host: String) = client.newCall(Request.Builder().url("https://$host/test").build()).execute().close()
        get("limited.test")
        now += 61_000
        assertTrue(runCatching { get("limited.test") }.exceptionOrNull() is HttpFailure)
        get("other.test")
        assertEquals(2, calls)
        now += 140_000
        get("limited.test")
        assertEquals(3, calls)
    }

    @Test fun hostBudgetsAndServerCooldownAreSharedAcrossDerivedClients() {
        var now = 1000L
        var requests = 0
        var limited = false
        val guard = ApiRequestGuard(mapOf("example.test" to ApiRequestGuard.Limit(2, 1)), { now })
        val client = OkHttpClient.Builder().addInterceptor(guard).addInterceptor { chain ->
            requests++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("fixture")
                .code(if (limited) 429 else 200).header("Retry-After", "120").body("".toResponseBody()).build()
        }.build()
        fun get(http: OkHttpClient = client) = runCatching {
            http.newCall(Request.Builder().url("https://example.test/path").build()).execute().close()
        }
        assertTrue(get().isSuccess)
        assertTrue(get(client.newBuilder().build()).isSuccess)
        assertTrue(get().exceptionOrNull() is HttpFailure)
        assertEquals(2, requests)
        now += 60_001
        limited = true
        assertTrue(get().isSuccess)
        now += 61_000
        assertTrue(get(client.newBuilder().build()).exceptionOrNull() is HttpFailure)
        assertEquals(3, requests)
        now += 60_001
        assertTrue(get().isSuccess)
        assertEquals(4, requests)
    }
}
