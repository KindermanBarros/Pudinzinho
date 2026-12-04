package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricFillTest {
    private val lines = listOf(LyricLine(1000, "first"), LyricLine(3000, ""), LyricLine(5000, "last"))

    @Test fun fillsBetweenTimestampsIncludingBlankIntervals() {
        assertEquals(0f, LyricsTimeline.lineProgress(lines, 0, 0, 7000), 0f)
        assertEquals(.5f, LyricsTimeline.lineProgress(lines, 0, 2000, 7000), 0f)
        assertEquals(1f, LyricsTimeline.lineProgress(lines, 0, 3000, 7000), 0f)
        assertEquals(.5f, LyricsTimeline.lineProgress(lines, 1, 4000, 7000), 0f)
        assertEquals(.5f, LyricsTimeline.lineProgress(lines, 2, 6000, 7000), 0f)
    }

    @Test fun seekingAndOffsetsRecomputeProgressWithoutAnimationDrift() {
        assertEquals(.75f, LyricsTimeline.lineProgress(lines, 0, 2000, 7000, 500), 0f)
        assertEquals(0f, LyricsTimeline.lineProgress(lines, 2, 2000, 7000), 0f)
        assertEquals(1f, LyricsTimeline.lineProgress(lines, 2, 9000, 7000), 0f)
        assertEquals(0f, LyricsTimeline.lineProgress(emptyList(), 0, 2000, 7000), 0f)
    }

    @Test fun duplicateTimestampsAndUnknownDurationStayFinite() {
        val simultaneous = listOf(LyricLine(1000, "a"), LyricLine(1000, "b"))
        assertEquals(1f, LyricsTimeline.lineProgress(simultaneous, 0, 1000, 0), 0f)
        assertEquals(1f, LyricsTimeline.lineProgress(simultaneous, 1, 1000, 0), 0f)
    }

    @Test fun parsesEnhancedLrcWordTimestampsAndMapsExactCharacterSpans() {
        val parsed = LrcParser.parse("[00:10.00] <00:10.00> Eu <00:10.50> te <00:11.20> amo")
        assertEquals(1, parsed.size)
        val line = parsed.single()
        assertEquals("Eu te amo", line.text)
        assertEquals(3, line.spans.size)
        assertEquals(LyricWordSpan(10_000, 0, 2), line.spans[0])
        assertEquals(LyricWordSpan(10_500, 3, 5), line.spans[1])
        assertEquals(LyricWordSpan(11_200, 6, 9), line.spans[2])

        val atEu = LyricsTimeline.charProgress(parsed, 0, 10_250, 20_000)
        val atTe = LyricsTimeline.charProgress(parsed, 0, 10_850, 20_000)
        val atAmo = LyricsTimeline.charProgress(parsed, 0, 11_500, 20_000)
        assertEquals(true, atEu > 0f && atEu < 2f)
        assertEquals(true, atTe > 3f && atTe < 5f)
        assertEquals(true, atAmo > 6f && atAmo < 9f)
    }

    @Test fun lineOnlyFallbackUsesTheLineTimestampWithoutInventingWordTiming() {
        val gapped = listOf(LyricLine(0, "Eu te amo"), LyricLine(10_000, "Next"))
        assertEquals("Eu te amo".length.toFloat(), LyricsTimeline.charProgress(gapped, 0, 0, 20_000), 0f)
        assertEquals("Eu te amo".length.toFloat(), LyricsTimeline.charProgress(gapped, 0, 4_000, 20_000), 0.01f)
    }

    @Test fun audiblePositionSubtractsAcousticLatencyScaledByPlaybackSpeed() {
        val playing = PlaybackAnchor(positionMs = 5_000, observedAtMs = 1_000, speed = 1.5f, durationMs = 60_000)
        assertEquals(6_200L, playing.audiblePositionAt(nowMs = 2_000, acousticLatencyMs = 200))

        val paused = playing.copy(speed = 0f)
        assertEquals(5_000L, paused.audiblePositionAt(nowMs = 2_000, acousticLatencyMs = 200))
    }

    @Test fun explicitVocalEndStopsTheFinalWordBeforeTheInstrumentalOutro() {
        val parsed = LrcParser.parse("[00:10.00]<00:10.00>Stay<00:14.00>")
        assertEquals("Stay", parsed.first().text)
        assertEquals(true, LyricsTimeline.charProgress(parsed, 0, 12_000, 60_000) in 2f..3f)
        assertEquals(4f, LyricsTimeline.charProgress(parsed, 0, 14_000, 60_000), 0f)
        assertEquals(4f, LyricsTimeline.charProgress(parsed, 0, 40_000, 60_000), 0f)
    }

    @Test fun emptyWordMarkerHoldsFillDuringAnInstrumentalInsideTheLine() {
        val parsed = LrcParser.parse("[00:10.00]<00:10.00>Stay<00:12.00><00:20.00>here<00:22.00>")
        assertEquals("Stay here", parsed.first().text)
        assertEquals(4f, LyricsTimeline.charProgress(parsed, 0, 16_000, 60_000), 0f)
        assertEquals(4f, LyricsTimeline.charProgress(parsed, 0, 19_000, 60_000, -3000), 0f)
        assertEquals(0f, LyricsTimeline.charProgress(parsed, 0, 9000, 60_000), 0f)
    }

    @Test fun lineOnlyFinalVerseDoesNotAnimateLettersThroughTheOutro() {
        val local = listOf(LyricLine(0, "Stay"), LyricLine(1000, "Stay"),
            LyricLine(2000, "Stay"), LyricLine(3000, "Stay"))
        assertEquals(4f, LyricsTimeline.charProgress(local, 3, 4000, 60_000), 0f)
        assertEquals(4f, LyricsTimeline.charProgress(local, 3, 3000, 60_000), 0f)
        assertEquals(4f, LyricsTimeline.charProgress(local, 3, 30_000, 60_000), 0f)
        assertEquals(0f, LyricsTimeline.charProgress(local, 3, 2999, 60_000), 0f)
    }

    @Test fun suffixOnlyEndMarkerPreservesTheVerseAndCreatesAnExplicitOutroInterval() {
        val parsed = LrcParser.parse("[offset:500]\n[00:10.00]Stay<00:14.00>")
        assertEquals(listOf("Stay", ""), parsed.map { it.text })
        assertEquals(listOf(10_500L, 14_500L), parsed.map { it.startMs })
        assertEquals(0, LyricsTimeline.activeLine(parsed, 14_499))
        assertEquals(1, LyricsTimeline.activeLine(parsed, 40_000))
        assertEquals(0f, LyricsTimeline.charProgress(parsed, 0, 10_000, 60_000), 0f)
    }

    @Test fun knownAndLongInstrumentalGapsDoNotDistortLearnedVocalCadence() {
        val local = listOf(LyricLine(0, "Stay"), LyricLine(1000, "Stay"),
            LyricLine(2000, "Stay"), LyricLine(4000, ""),
            LyricLine(20_000, "Stay"), LyricLine(50_000, "Stay"))
        assertEquals(4f, LyricsTimeline.charProgress(local, 5, 51_000, 90_000), 0f)
    }
}
