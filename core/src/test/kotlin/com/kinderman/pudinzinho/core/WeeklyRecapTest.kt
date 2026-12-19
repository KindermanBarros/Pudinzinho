package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyRecapTest {
    @Test fun sevenDayWindowDeduplicatesPlaysAndCountsArtistsIndividually() {
        val now = 10 * 86_400_000L
        val first = ListeningPlay("spotify:track:a", "A", listOf("Artist", "Guest"), now - 1000, 180_000)
        val second = first.copy(playedAtMs = now - 2000)
        val other = ListeningPlay("spotify:track:b", "B", listOf("Guest"), now - 3000, 60_000)
        val recap = WeeklyRecap.from(listOf(first, first, second, other,
            first.copy(playedAtMs = now - 7 * 86_400_000L - 1), first.copy(playedAtMs = now + 1)), now)
        assertEquals(3, recap.playCount)
        assertEquals(2, recap.uniqueTracks)
        assertEquals(7L, recap.estimatedMinutes)
        assertEquals("A", recap.tracks.first().name)
        assertEquals(2, recap.tracks.first().plays)
        assertEquals("Guest", recap.artists.first().name)
        assertEquals(3, recap.artists.first().plays)
    }

    @Test fun includesWindowStartAndEmptyDataDoesNotInventStats() {
        val now = 10 * 86_400_000L
        assertEquals(1, WeeklyRecap.from(listOf(ListeningPlay("a", "A", listOf("B"),
            now - 7 * 86_400_000L, 1000)), now).playCount)
        val recap = WeeklyRecap.from(emptyList(), now)
        assertEquals(0, recap.playCount)
        assertTrue(recap.tracks.isEmpty())
        assertTrue(recap.artists.isEmpty())
    }

    @Test fun comparisonComputesDeltasAndCoupleShareAgainstPeer() {
        val self = WeeklyRecap(
            playCount = 30,
            uniqueTracks = 18,
            estimatedMinutes = 95,
            tracks = emptyList(),
            artists = emptyList(),
            earliestPlayMs = null,
            uniqueArtists = 10,
            uniqueAlbums = 8,
            observedListeningMs = 120 * 60_000L,
            dailyPlays = listOf(0, 4, 6, 0, 5, 7, 8),
            hourlyPlays = List(24) { if (it == 21) 12 else 0 },
        )
        val peer = WeeklyRecap(
            playCount = 20,
            uniqueTracks = 12,
            estimatedMinutes = 70,
            tracks = emptyList(),
            artists = emptyList(),
            earliestPlayMs = null,
            uniqueArtists = 10,
            uniqueAlbums = 10,
            observedListeningMs = 80 * 60_000L,
            dailyPlays = listOf(2, 2, 0, 0, 4, 6, 6),
            hourlyPlays = List(24) { if (it == 18) 9 else 0 },
        )
        val comparison = WeeklyRecapComparison.between(self, peer)
        assertTrue(comparison.hasPeerData)
        assertEquals(120L, comparison.minutes.self)
        assertEquals(80L, comparison.minutes.peer)
        assertEquals(50, comparison.minutes.percentDelta)
        assertEquals(60, comparison.minutes.sharePercent)
        assertEquals(200L, comparison.combinedMinutes)
        assertEquals(50, comparison.plays.percentDelta)
        assertEquals(0, comparison.uniqueArtists.percentDelta)
        assertEquals(-20, comparison.uniqueAlbums.percentDelta)
        assertEquals(5L, comparison.activeDays.self)
        assertEquals(21, comparison.peakHour)
    }

    @Test fun comparisonWithoutPeerLeavesDeltasNullAndZeroesSafe() {
        val self = WeeklyRecap(
            playCount = 5,
            uniqueTracks = 4,
            estimatedMinutes = 15,
            tracks = emptyList(),
            artists = emptyList(),
            earliestPlayMs = null,
            uniqueArtists = 3,
            uniqueAlbums = 2,
            observedListeningMs = 15 * 60_000L,
            dailyPlays = listOf(0, 0, 0, 0, 0, 2, 3),
            hourlyPlays = List(24) { if (it == 14) 5 else 0 },
        )
        val comparison = WeeklyRecapComparison.between(self, null)
        assertFalse(comparison.hasPeerData)
        assertNull(comparison.minutes.peer)
        assertNull(comparison.minutes.percentDelta)
        assertNull(comparison.minutes.sharePercent)
        assertEquals(15L, comparison.combinedMinutes)
        assertEquals(2L, comparison.activeDays.self)
        assertEquals(14, comparison.peakHour)
    }
}
