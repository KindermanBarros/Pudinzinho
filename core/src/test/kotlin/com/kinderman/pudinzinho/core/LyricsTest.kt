package com.kinderman.pudinzinho.core

import org.junit.Assert.*
import org.junit.Test

class LyricsTest {
    @Test fun parsesMultipleTagsFractionsOffsetAndBlankIntervals() {
        val lines = LrcParser.parse("[ar:Example]\n[offset:-100]\n[00:02.50][00:04.005]first\n[00:03.000]\n[00:99.00]invalid")
        assertEquals(listOf(2400L, 2900L, 3905L), lines.map { it.startMs })
        assertEquals(listOf("first", "", "first"), lines.map { it.text })
    }
    @Test fun recomputesHighlightAfterSeekingBackAndUsesOffset() {
        val lines = listOf(LyricLine(1000, "a"), LyricLine(2000, "b"))
        assertEquals(-1, LyricsTimeline.activeLine(lines, 0))
        assertEquals(1, LyricsTimeline.activeLine(lines, 2500))
        assertEquals(0, LyricsTimeline.activeLine(lines, 1500))
        assertEquals(1, LyricsTimeline.activeLine(lines, 1500, 500))
        assertEquals(-1, LyricsTimeline.activeLine(emptyList(), 1000))
    }
    @Test fun clockFreezesWhenPausedAndClampsAtDuration() {
        assertEquals(1500L, PlaybackAnchor(1000, 10_000, 1f, 5000).positionAt(10_500))
        assertEquals(1000L, PlaybackAnchor(1000, 10_000, 0f, 5000).positionAt(10_500))
        assertEquals(5000L, PlaybackAnchor(1000, 10_000, 1f, 5000).positionAt(20_000))
        assertEquals(1000L, PlaybackAnchor(1000, 10_000, 1f, 5000).positionAt(9000))
    }
    @Test fun usesRfc7636ChallengeVector() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }
    @Test fun onlyRecognizesTheTwoFixedAccounts() {
        assertEquals(Couple.lyndsay, Couple.other(Couple.kinderman.spotifyId))
        assertNull(Couple.identify("someone-else"))
        assertNull(Couple.other("someone-else"))
    }
    @Test fun stripsTrailingProviderCreditsFromPlainAndSyncedLyrics() {
        val plain = "Primeira linha\nSegunda linha\n\nLetras de: Fulano\nEnviadas por: Ciclano"
        assertEquals("Primeira linha\nSegunda linha", stripTrailingLyricCredits(plain))
        val synced = LrcParser.parse("[00:05.00]Primeira linha\n[00:10.00]Letras de: Fulano\n[00:12.00]Enviadas por Ciclano")
        assertEquals(listOf("Primeira linha"), synced.map { it.text })
    }
}
