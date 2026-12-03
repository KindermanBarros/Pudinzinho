package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimedLyricsTextTest {
    @Test fun repeatedVersesHaveDifferentHighlightRanges() {
        val text = TimedLyricsText.from(listOf(LyricLine(0, "Nós"), LyricLine(1000, "Nós")))
        assertEquals("Nós\n\nNós", text.text)
        assertEquals(0..2, text.ranges[0])
        assertEquals(5..7, text.ranges[1])
    }

    @Test fun blankVersesAndTruncationKeepOffsetsInsideTheDisplayedText() {
        val text = TimedLyricsText.from(listOf(LyricLine(0, ""), LyricLine(1000, "abcdef"),
            LyricLine(2000, "later")), maxChars = 5)
        assertEquals("♪\n\nab", text.text)
        assertEquals(0..0, text.ranges[0])
        assertEquals(3..4, text.ranges[1])
        assertNull(text.ranges[2])
    }
}
