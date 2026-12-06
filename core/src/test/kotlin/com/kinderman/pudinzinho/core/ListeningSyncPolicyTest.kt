package com.kinderman.pudinzinho.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class ListeningSyncPolicyTest {
    private val now = 1_800_000_000_000L

    @Test fun automaticImportsWaitSixHoursAndTheFirstImportIsAllowed() {
        assertTrue(ListeningSyncPolicy.canSync(now, 0))
        assertFalse(ListeningSyncPolicy.canSync(now, now - 6 * 3_600_000 + 1))
        assertTrue(ListeningSyncPolicy.canSync(now, now - 6 * 3_600_000))
    }

    @Test fun manualImportsReuseRecentResultsAndNeverBypassServerCooldown() {
        assertFalse(ListeningSyncPolicy.canSync(now, now - 60_000, manual = true))
        assertTrue(ListeningSyncPolicy.canSync(now, now - 15 * 60_000, manual = true))
        assertFalse(ListeningSyncPolicy.canSync(now, 0, retryAtMs = now + 1, manual = true))
        assertFalse(ListeningSyncPolicy.canSync(now, now + 1, manual = true))
    }

    @Test fun retryAfterSupportsSecondsAndHttpDatesWithoutImmediateRetry() {
        assertEquals(now + 3_600_000, ListeningSyncPolicy.retryAt(now, "3600"))
        val date = java.time.Instant.ofEpochMilli(now + 7_200_000)
            .atZone(java.time.ZoneOffset.UTC).format(java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
        assertEquals(now + 7_200_000, ListeningSyncPolicy.retryAt(now, date))
        assertEquals(now + 15 * 60_000, ListeningSyncPolicy.retryAt(now, "invalid"))
    }
}
