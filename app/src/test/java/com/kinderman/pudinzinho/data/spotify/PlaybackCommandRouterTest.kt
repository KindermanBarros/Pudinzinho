package com.kinderman.pudinzinho.data.spotify

import com.kinderman.pudinzinho.data.network.HttpFailure

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlaybackCommandRouterTest {
    @Test fun existingSdkConnectionDoesNotNeedAnApiDeviceOrAnotherConnectAttempt() = runBlocking {
        var sdk = 0
        val router = PlaybackCommandRouter({ true }, { fail("Already connected"); false })
        assertTrue(router.execute(false, true, { sdk++ }, { fail("No API call expected") }))
        assertEquals(1, sdk)
    }

    @Test fun missingApiDeviceTriesSilentSdkRecoveryBeforeTheWebCommand() = runBlocking {
        val events = mutableListOf<String>()
        val router = PlaybackCommandRouter({ false }, { events += "connect"; true })
        assertTrue(router.execute(false, true, { events += "sdk" }, { events += "web" }))
        assertEquals(listOf("connect", "sdk"), events)
    }

    @Test fun apiNoDeviceFailureRechecksSdkConnectionThatArrivedDuringTheRequest() = runBlocking {
        var connected = false
        var sdk = 0
        val router = PlaybackCommandRouter({ connected }, { fail("Connection is now ready"); false })
        assertTrue(router.execute(true, true, { sdk++ }, {
            connected = true
            throw IllegalStateException("no device", HttpFailure(404))
        }))
        assertEquals(1, sdk)
    }

    @Test fun apiNoDeviceFailureRecoversSdkBeforeSurfacingAnError() = runBlocking {
        var sdk = 0
        val router = PlaybackCommandRouter({ false }, { true })
        assertTrue(router.execute(true, true, { sdk++ }, { throw HttpFailure(404) }))
        assertEquals(1, sdk)
    }

    @Test fun webPlaybackStillWorksIfTheSdkIsUnavailable() = runBlocking {
        var web = 0
        val router = PlaybackCommandRouter({ false }, { false })
        assertTrue(router.execute(false, true, { fail("SDK unavailable") }, { web++ }))
        assertEquals(1, web)
    }

    @Test fun permissionsAndRateLimitsDoNotTriggerADuplicateCommand() = runBlocking {
        for (status in listOf(403, 429, 500)) {
            val failure = HttpFailure(status)
            val router = PlaybackCommandRouter({ false }, { fail("No device recovery expected"); false })
            try {
                router.execute(true, true, { fail("No SDK command expected") }, { throw failure })
                fail("Expected HTTP $status")
            } catch (actual: HttpFailure) { assertSame(failure, actual) }
        }
    }

    @Test fun cancellationIsNotConvertedIntoAPlaybackFallback() = runBlocking {
        val router = PlaybackCommandRouter({ false }, { fail("No reconnection expected"); false })
        try {
            router.execute(true, true, {}, { throw CancellationException("cancelled") })
            fail("Expected cancellation")
        } catch (actual: CancellationException) { assertEquals("cancelled", actual.message) }
    }

    @Test fun actualNoDeviceErrorRemainsWhenNeitherRouteIsAvailable() = runBlocking {
        val failure = IllegalStateException("no device", HttpFailure(404))
        val router = PlaybackCommandRouter({ false }, { false })
        try {
            router.execute(true, true, { fail("SDK unavailable") }, { throw failure })
            fail("Expected original error")
        } catch (actual: IllegalStateException) { assertSame(failure, actual) }
        assertFalse(router.execute(false, false, { fail("SDK unavailable") }, { fail("Web unauthorized") }))
    }
}
