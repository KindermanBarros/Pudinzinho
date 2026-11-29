package com.kinderman.pudinzinho.core

import org.junit.Assert.*
import org.junit.Test

class PlaybackRefreshPolicyTest {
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
