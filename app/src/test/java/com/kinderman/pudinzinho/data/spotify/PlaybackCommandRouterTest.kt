package com.kinderman.pudinzinho.data.spotify

import com.kinderman.pudinzinho.data.network.HttpFailure

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlaybackCommandRouterTest {
    @Test fun concurrentCommandsWaitForTheInFlightCommand() = runBlocking {
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val router = PlaybackCommandRouter({ false }, { false })
        var secondCalls = 0
        val first = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            router.execute(true, {}, { release.await() })
        }
        val second = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            router.execute(true, {}, { secondCalls++ })
        }
        try {
            assertEquals(0, secondCalls)
        } finally {
            release.complete(Unit)
            first.join()
            second.join()
        }
        assertEquals(1, secondCalls)
    }

    @Test fun existingSdkConnectionWorksWithoutWebAuthorizationOrAnotherConnectAttempt() = runBlocking {
        var sdk = 0
        val router = PlaybackCommandRouter({ true }, { fail("Already connected"); false })
        assertTrue(router.execute(false, { sdk++ }, { fail("No API call expected") }))
        assertEquals(1, sdk)
    }

    @Test fun triesSilentSdkRecoveryBeforeWebCommand() = runBlocking {
        val events = mutableListOf<String>()
        val router = PlaybackCommandRouter({ false }, { events += "connect"; true })
        assertTrue(router.execute(true, { events += "sdk" }, { events += "web" }))
        assertEquals(listOf("connect", "sdk"), events)
    }

    @Test fun apiNoDeviceFailureRechecksSdkConnectionThatArrivedDuringTheRequest() = runBlocking {
        var connected = false
        var sdk = 0
        val router = PlaybackCommandRouter({ connected }, { false })
        assertTrue(router.execute(true, { sdk++ }, {
            connected = true
            throw IllegalStateException("no device", HttpFailure(404))
        }))
        assertEquals(1, sdk)
    }

    @Test fun webPlaybackStillWorksIfTheSdkIsUnavailable() = runBlocking {
        var web = 0
        val router = PlaybackCommandRouter({ false }, { false })
        assertTrue(router.execute(true, { fail("SDK unavailable") }, { web++ }))
        assertEquals(1, web)
    }

    @Test fun permissionsAndRateLimitsDoNotTriggerADuplicateCommand() = runBlocking {
        for (status in listOf(403, 429, 500)) {
            val failure = HttpFailure(status)
            val router = PlaybackCommandRouter({ false }, { false })
            try {
                router.execute(true, { fail("No SDK command expected") }, { throw failure })
                fail("Expected HTTP $status")
            } catch (actual: HttpFailure) { assertSame(failure, actual) }
        }
    }

    @Test fun cancellationIsNotConvertedIntoAPlaybackFallback() = runBlocking {
        val router = PlaybackCommandRouter({ false }, { false })
        try {
            router.execute(true, {}, { throw CancellationException("cancelled") })
            fail("Expected cancellation")
        } catch (actual: CancellationException) { assertEquals("cancelled", actual.message) }
    }

    @Test fun actualNoDeviceErrorRemainsWhenNeitherRouteIsAvailable() = runBlocking {
        val failure = IllegalStateException("no device", HttpFailure(404))
        val router = PlaybackCommandRouter({ false }, { false })
        try {
            router.execute(true, { fail("SDK unavailable") }, { throw failure })
            fail("Expected original error")
        } catch (actual: IllegalStateException) { assertSame(failure, actual) }
        assertFalse(router.execute(false, { fail("SDK unavailable") }, { fail("Web unauthorized") }))
    }

    @Test fun preferWebUsesWebFirstAndFallsBackToSdkWhenWebFails() = runBlocking {
        val events = mutableListOf<String>()
        val router = PlaybackCommandRouter({ false }, { events += "connect"; true })
        assertTrue(router.execute(true, { events += "sdk" }, {
            events += "web"
            throw HttpFailure(403)
        }, preferWeb = true))
        assertEquals(listOf("web", "connect", "sdk"), events)
    }

    @Test fun usesAndroidFallbackWhenSdkAndWebAreUnavailable() = runBlocking {
        var fallbackCalls = 0
        val router = PlaybackCommandRouter({ false }, { false })
        assertTrue(router.execute(false, { fail("SDK unavailable") }, { fail("Web unauthorized") }, fallback = {
            fallbackCalls++
            true
        }))
        assertEquals(1, fallbackCalls)
    }

    @Test fun usesAndroidFallbackWhenWebFailsWithNon404Error() = runBlocking {
        var fallbackCalls = 0
        val router = PlaybackCommandRouter({ false }, { false })
        assertTrue(router.execute(true, { fail("SDK unavailable") }, { throw HttpFailure(403) }, fallback = {
            fallbackCalls++
            true
        }))
        assertEquals(1, fallbackCalls)
    }
}
