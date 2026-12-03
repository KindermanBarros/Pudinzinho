package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressEtaEstimatorTest {
    @Test
    fun formatsSecondsMinutesAndHoursCleanly() {
        assertEquals("~0 s", formatDurationShort(0))
        assertEquals("~45 s", formatDurationShort(45))
        assertEquals("~2 min", formatDurationShort(120))
        assertEquals("~2 min 15 s", formatDurationShort(135))
        assertEquals("~1 h 05 min", formatDurationShort(3900))
    }

    @Test
    fun etaTrackerIgnoresInitialCachedBaselineOnResume() {
        val tracker = EtaTracker()
        // Resuming at 500 / 1000 already cached
        val initial = tracker.update(500L, 1000L, 1000L)
        assertEquals(0.5f, initial.fraction, 0.001f)
        assertNull(initial.remainingSeconds)

        // 2 seconds later, 100 more units processed -> 50 units/sec -> 400 left -> ~8s
        val next = tracker.update(600L, 1000L, 3000L)
        assertEquals(0.6f, next.fraction, 0.001f)
        assertNotNull(next.remainingSeconds)
        assertTrue(next.remainingSeconds!! in 7L..9L)
        assertEquals("~8 s", next.formattedEta)
    }

    @Test
    fun etaTrackerReturnsZeroWhenComplete() {
        val tracker = EtaTracker()
        tracker.update(0L, 100L, 0L)
        val done = tracker.update(100L, 100L, 5000L)
        assertEquals(1f, done.fraction, 0.001f)
        assertEquals(0L, done.remainingSeconds)
        assertEquals("~0 s", done.formattedEta)
    }
}
