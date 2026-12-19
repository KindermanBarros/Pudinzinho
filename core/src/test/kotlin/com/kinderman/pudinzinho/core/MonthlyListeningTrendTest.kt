package com.kinderman.pudinzinho.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MonthlyListeningTrendTest {
    @Test fun currentMonthComparesTheSameNumberOfCalendarDaysInBothMonths() {
        val trend = MonthlyListeningTrend.from(
            mapOf(
                LocalDate.of(2026, 1, 1) to 600_000L,
                LocalDate.of(2026, 1, 20) to 1_200_000L,
                LocalDate.of(2026, 2, 10) to 900_000L,
            ),
            LocalDate.of(2026, 2, 10),
        )

        assertEquals(30L, trend.months[0].minutes)
        assertEquals(15L, trend.months[1].minutes)
        assertEquals(50, trend.months[1].percentChange)
        assertEquals(10, trend.months[1].comparisonDays)
        assertNull(trend.months[2].minutes)
    }

    @Test fun completedJanuaryComparesWithPreviousDecemberAndMissingMonthsStayUnknown() {
        val trend = MonthlyListeningTrend.from(
            mapOf(
                LocalDate.of(2025, 12, 31) to 600_000L,
                LocalDate.of(2026, 1, 1) to 300_000L,
                LocalDate.of(2026, 3, 1) to 900_000L,
            ),
            LocalDate.of(2026, 3, 10),
        )

        assertEquals(-50, trend.months[0].percentChange)
        assertNull(trend.months[0].comparisonDays)
        assertNull(trend.months[1].minutes)
        assertNull(trend.months[2].percentChange)
    }

    @Test fun comparisonStopsAtTheLengthOfTheShorterMonth() {
        val trend = MonthlyListeningTrend.from(
            mapOf(
                LocalDate.of(2026, 2, 28) to 120_000L,
                LocalDate.of(2026, 3, 28) to 180_000L,
                LocalDate.of(2026, 3, 29) to 600_000L,
            ),
            LocalDate.of(2026, 3, 30),
        )

        assertEquals(13L, trend.months[2].minutes)
        assertEquals(28, trend.months[2].comparisonDays)
        assertEquals(50, trend.months[2].percentChange)
    }
}
