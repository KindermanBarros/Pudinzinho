package com.kinderman.pudinzinho.core

import org.junit.Assert.*
import org.junit.Test

class PlaybackRefreshPolicyTest {
    @Test fun healthySdkEliminatesWebPollingAndDisconnectedFallbackStaysBounded() {
        var last = 0L
        var reads = 0
        for (now in 0L..60_000L step 5_000L) {
            if (PlaybackRefreshPolicy.shouldReadWeb(false, now, last, 0, now == 0L)) {
                reads++
                last = now
            }
        }
        assertEquals(5, reads)
        assertFalse(PlaybackRefreshPolicy.shouldReadWeb(true, 90_000, last, 0, true))
        assertFalse(PlaybackRefreshPolicy.shouldReadWeb(false, 90_000, last, 100_000, true))
        assertTrue(PlaybackRefreshPolicy.shouldReadWeb(false, 100_000, last, 100_000, true))
    }

    @Test fun returningToAppRefreshesImmediatelyWithoutOverlappingRequests() {
        val policy = PlaybackRefreshPolicy()
        val first = requireNotNull(policy.begin(0))
        assertNull(policy.begin(100, force = true))
        assertTrue(policy.finish(first))
        assertNull(policy.begin(100))
        val resumed = requireNotNull(policy.begin(100, force = true))
        assertTrue(policy.finish(resumed))
        assertNotNull(policy.begin(5_100))
    }

    @Test fun snapshotCannotUndoMoreRecentTrackPauseOrSeekEvent() {
        val policy = PlaybackRefreshPolicy()
        val snapshot = requireNotNull(policy.begin(0))
        policy.onEvent()
        assertFalse(policy.finish(snapshot))
        assertTrue(policy.finish(requireNotNull(policy.begin(5_000))))
    }

    @Test fun missingCallbackDoesNotBlockAllFutureUpdates() {
        val policy = PlaybackRefreshPolicy()
        val lost = requireNotNull(policy.begin(0))
        assertNull(policy.begin(5_000))
        val recovered = requireNotNull(policy.begin(10_000))
        assertFalse(policy.finish(lost))
        assertTrue(policy.finish(recovered))
    }

    @Test fun disconnectDiscardsOldResponsesAndAllowsImmediateRefresh() {
        val policy = PlaybackRefreshPolicy()
        val oldConnection = requireNotNull(policy.begin(0))
        policy.reset()
        val newConnection = requireNotNull(policy.begin(100))
        assertFalse(policy.finish(oldConnection))
        assertTrue(policy.finish(newConnection))
        assertFalse(policy.finish(newConnection))
    }
}
