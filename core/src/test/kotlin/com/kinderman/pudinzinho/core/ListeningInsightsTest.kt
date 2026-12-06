package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ListeningInsightsTest {
    private val now = 1_800_000_000_000L
    private fun play(uri: String, at: Long, observed: Long? = null) = ListeningPlay(
        uri, "Song $uri", listOf("Artist"), at, 180_000, "Album", observed,
        observed?.let { at + it },
    )

    @Test fun webAndObservedCopiesCountOnceAndKeepOnlyMeasuredListeningTime() {
        val web = play("a", now - 120_000)
        val local = play("a", now - 60_000, 30_000)
        val merged = ListeningInsights.merge(listOf(local), listOf(web), now)
        assertEquals(1, merged.size)
        assertEquals(web.playedAtMs, merged.single().playedAtMs)
        assertEquals(30_000L, merged.single().listenedMs)
        assertEquals(30_000L, WeeklyRecap.from(merged, now).observedListeningMs)
    }

    @Test fun repeatedRecordingIsNotCollapsedIntoOnePlay() {
        val first = play("a", now - 400_000)
        val second = play("a", now - 200_000)
        val local = play("a", now - 190_000, 60_000)
        val merged = ListeningInsights.merge(listOf(local), listOf(first, second), now)
        assertEquals(2, merged.size)
        assertEquals(null, merged.first().listenedMs)
        assertEquals(60_000L, merged.last().listenedMs)
    }

    @Test fun partialObservationsOfOneWebPlayAreCombinedWithoutCountingTheSongTwice() {
        val web = play("a", now - 180_000)
        val parts = listOf(play("a", now - 170_000, 20_000), play("a", now - 80_000, 30_000))
        val merged = ListeningInsights.merge(parts, listOf(web), now)
        assertEquals(1, merged.size)
        assertEquals(50_000L, merged.single().listenedMs)
    }

    @Test fun importsDoNotInventObservedMinutesAndExpiredDataIsExcluded() {
        val expired = play("old", now - WeeklyRecap.WINDOW_MS - 1)
        val merged = ListeningInsights.merge(listOf(expired), listOf(play("new", now - 1_000)), now)
        assertEquals(listOf("new"), merged.map { it.trackUri })
        assertEquals(0L, WeeklyRecap.from(merged, now).observedListeningMs)
    }

    @Test fun overlappingDeviceObservationsDoNotDoubleCreditMeasuredMinutes() {
        val web = play("a", now - 180_000)
        val overlapping = listOf(play("a", now - 80_000, 60_000), play("a", now - 70_000, 60_000))
        assertEquals(60_000L, ListeningInsights.merge(overlapping, listOf(web), now).single().listenedMs)
    }

    @Test fun comparisonsMatchRecordingsByUriAndKeepSeparatePartnerCounts() {
        val mine = listOf(play("same", now - 1_000), play("same", now - 2_000),
            play("mine", now - 3_000).copy(title = "Identical title"))
        val theirs = listOf(play("same", now - 1_000),
            play("theirs", now - 3_000).copy(title = "Identical title"))
        val shared = ListeningInsights.sharedTracks(mine, theirs, now)
        assertEquals(1, shared.size)
        assertEquals("same", shared.single().trackUri)
        assertEquals(2, shared.single().mine)
        assertEquals(1, shared.single().theirs)
        assertEquals(3, ListeningInsights.sharedArtists(mine, theirs, now).single().mine)
        assertEquals(2, ListeningInsights.sharedArtists(mine, theirs, now).single().theirs)
    }
}
