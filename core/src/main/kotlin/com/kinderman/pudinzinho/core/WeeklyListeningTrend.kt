package com.kinderman.pudinzinho.core

import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

data class WeeklyListeningTrend(
    val plays: RecapMetricDelta,
    val uniqueTracks: RecapMetricDelta,
    val uniqueArtists: RecapMetricDelta,
    val uniqueAlbums: RecapMetricDelta,
) {
    companion object {
        /** Compare the elapsed part of this calendar week with the same part of last week. */
        fun from(
            history: List<ListeningPlay>,
            now: ZonedDateTime,
            availableFromMs: Long = Long.MIN_VALUE,
        ): WeeklyListeningTrend {
            val start = now.toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(now.zone)
            fun recap(from: ZonedDateTime, through: ZonedDateTime): WeeklyRecap {
                val endMs = through.toInstant().toEpochMilli()
                val range = from.toInstant().toEpochMilli()..endMs
                return WeeklyRecap.from(history.filter { it.playedAtMs in range }, endMs)
            }
            val current = recap(start, now)
            val previousStart = start.minusWeeks(1)
            val previous = if (previousStart.toInstant().toEpochMilli() >= availableFromMs) {
                recap(previousStart, now.minusWeeks(1)).takeIf { it.playCount > 0 }
            } else null
            return WeeklyListeningTrend(
                RecapMetricDelta.of(current.playCount.toLong(), previous?.playCount?.toLong()),
                RecapMetricDelta.of(current.uniqueTracks.toLong(), previous?.uniqueTracks?.toLong()),
                RecapMetricDelta.of(current.uniqueArtists.toLong(), previous?.uniqueArtists?.toLong()),
                RecapMetricDelta.of(current.uniqueAlbums.toLong(), previous?.uniqueAlbums?.toLong()),
            )
        }
    }
}
