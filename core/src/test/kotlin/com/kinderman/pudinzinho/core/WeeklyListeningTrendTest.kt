package com.kinderman.pudinzinho.core

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeeklyListeningTrendTest {
    private val now = ZonedDateTime.parse("2026-12-09T12:00-04:00[America/La_Paz]")

    @Test fun comparesTheSameElapsedTimeAndCountsDistinctMusic() {
        val current = play("current", now.minusDays(2))
        val previous = play("previous", now.minusWeeks(1))
        val trend = WeeklyListeningTrend.from(
            listOf(current, current, current.copy(playedAtMs = current.playedAtMs + 1000),
                previous, play("late", now.minusWeeks(1).plusMinutes(1))),
            now,
        )

        assertEquals(2L, trend.plays.self)
        assertEquals(1L, trend.plays.peer)
        assertEquals(100, trend.plays.percentDelta)
        assertEquals(0, trend.uniqueTracks.percentDelta)
        assertEquals(1L, trend.uniqueArtists.self)
        assertEquals(1L, trend.uniqueAlbums.self)
    }

    @Test fun aMissingPreviousWeekProducesNoPercent() {
        val trend = WeeklyListeningTrend.from(listOf(play("current", now)), now)
        assertEquals(1L, trend.plays.self)
        assertNull(trend.plays.peer)
        assertNull(trend.plays.percentDelta)
    }

    @Test fun anIncompleteBaselineDoesNotProduceGrowthFromPartialHistory() {
        val previous = now.minusWeeks(1)
        val trend = WeeklyListeningTrend.from(
            listOf(play("current", now), play("previous", previous)),
            now,
            availableFromMs = previous.minusDays(1).toInstant().toEpochMilli(),
        )
        assertEquals(1L, trend.plays.self)
        assertNull(trend.plays.percentDelta)
    }

    private fun play(id: String, time: ZonedDateTime) = ListeningPlay(
        "spotify:track:$id", id, listOf("Artist"), time.toInstant().toEpochMilli(), 120_000, "Album",
    )
}
