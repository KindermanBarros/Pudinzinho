package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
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
}
