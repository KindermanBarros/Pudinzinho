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
}
