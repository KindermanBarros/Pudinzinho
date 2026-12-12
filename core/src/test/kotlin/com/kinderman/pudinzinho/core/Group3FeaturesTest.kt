package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class Group3FeaturesTest {
    private val k = Couple.kinderman.spotifyId
    private val l = Couple.lyndsay.spotifyId
    private val uriA = "spotify:track:" + "a".repeat(22)
    private val uriB = "spotify:track:" + "b".repeat(22)

    @Test
    fun letterDiscoveryTriggersOnCrossingDeduplicatesAndRespectsPauseAndRepeat() {
        val letter = MusicalLetter(
            id = "let-1", authorId = k, recipientId = l, trackUri = uriA,
            trackTitle = "No One Noticed", trackArtist = "The Marías",
            timestampMs = 42_000L, message = "Pensei em você aqui ♡", createdAtMs = 1_000L,
        )
        // Paused never triggers
        assertTrue(
            LetterDiscoveryEngine.findTriggered(listOf(letter), l, uriA, 40_000L, 45_000L, paused = true).isEmpty(),
        )
        // Crossing target triggers once
        val hit = LetterDiscoveryEngine.findTriggered(listOf(letter), l, uriA, 40_000L, 45_000L, paused = false)
        assertEquals(listOf("let-1"), hit.map { it.id })
        // Deduplicated within same occurrence
        assertTrue(
            LetterDiscoveryEngine.findTriggered(
                listOf(letter), l, uriA, 40_000L, 45_000L, paused = false, shownIds = setOf("let-1"),
            ).isEmpty(),
        )
        // Already discovered without repeatAllowed does not retrigger
        val discovered = letter.copy(discoveredAtMs = 5_000L, repeatAllowed = false)
        assertTrue(
            LetterDiscoveryEngine.findTriggered(listOf(discovered), l, uriA, 40_000L, 45_000L, paused = false).isEmpty(),
        )
        // Repeat opt-in allows triggering again
        val repeatable = discovered.copy(repeatAllowed = true)
        assertEquals(
            listOf("let-1"),
            LetterDiscoveryEngine.findTriggered(listOf(repeatable), l, uriA, 40_000L, 45_000L, paused = false).map { it.id },
        )
    }

    @Test
    fun coincidenceAnalyzerDetectsSameDayNearTimeOverlapAndJaccard() {
        val base = 1_700_000_000_000L
        val playsK = listOf(
            ListeningPlay(uriA, "Song A", listOf("Art"), playedAtMs = base, durationMs = 180_000L),
            ListeningPlay(uriB, "Song B", listOf("Art"), playedAtMs = base + 3_600_000L, durationMs = 180_000L),
        )
        val playsL = listOf(
            ListeningPlay(uriA, "Song A", listOf("Art"), playedAtMs = base + 60_000L, durationMs = 180_000L),
        )
        val metrics = CoincidenceAnalyzer.analyze(playsK, playsL, ZoneOffset.UTC)
        assertEquals(1, metrics.sameDayCount)
        assertEquals(1, metrics.withinFiveMinutesCount)
        assertEquals(1, metrics.overlappingCount)
        assertEquals(50, metrics.sintoniaPercent)
        assertEquals(uriA, metrics.topSharedTrack?.uri)
        assertNull(CoincidenceAnalyzer.analyze(emptyList(), emptyList(), ZoneOffset.UTC).sintoniaPercent)
    }

    @Test
    fun mapPlacesSupportFutureConversionFilteringAndCombinedSoundtrack() {
        val futurePlace = MemoryPlace(
            id = "p-1", name = "Lisboa", lat = 38.7223, lon = -9.1393, future = true,
            entries = listOf(PlaceMemoryEntry("m-1", k, "2026-12-01", "Sonho", uriA, "Song A", "Art A")),
        )
        val visited = futurePlace.convertToVisited()
        assertFalse(visited.future)
        assertEquals(1, visited.entries.size)
        val withSecond = visited.addEntry(PlaceMemoryEntry("m-2", l, "2026-12-12", "Chegamos!", uriB, "Song B", "Art B"))
        assertEquals(listOf(uriA, uriB), MapPlaceEngine.combinedSoundtrack(listOf(withSecond)).map { it.trackUri })
    }

    @Test
    fun weeklyCreditsPrefersUniqueTracksAndOmitsEmptyDays() {
        val diary = listOf(
            DiaryEntry("d-1", "2026-12-07", k, "Segunda chuvosa", uriA, "Song A", "Art A"),
            DiaryEntry("d-2", "2026-12-08", l, "Terça só foto", null, null, null),
        )
        val plays = listOf(
            // Dec 7: Song A (already used in diary)
            ListeningPlay(uriA, "Song A", listOf("Art A"), playedAtMs = 1796644800000L, durationMs = 180_000L),
            // Dec 9 (Wed): Song A and Song B -> should pick Song B for uniqueness!
            ListeningPlay(uriA, "Song A", listOf("Art A"), playedAtMs = 1796817600000L, durationMs = 180_000L),
            ListeningPlay(uriB, "Song B", listOf("Art B"), playedAtMs = 1796821200000L, durationMs = 180_000L),
        )
        val credits = WeeklyCreditsBuilder.build("2026-12-07", diary, plays, ZoneOffset.UTC)
        assertEquals(3, credits.chapters.size)
        assertEquals("2026-12-07", credits.chapters[0].dateIso)
        assertEquals(uriA, credits.chapters[0].trackUri)
        assertEquals("2026-12-08", credits.chapters[1].dateIso)
        assertNull(credits.chapters[1].trackUri) // visual/note-only chapter: no invented soundtrack!
        assertEquals("2026-12-09", credits.chapters[2].dateIso)
        assertEquals(uriB, credits.chapters[2].trackUri) // unique track chosen over already-used uriA
        assertEquals(listOf(uriA, uriB), credits.soundtrackUris)
    }
}
