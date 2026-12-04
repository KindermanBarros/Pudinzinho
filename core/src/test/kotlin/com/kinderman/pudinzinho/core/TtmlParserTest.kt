package com.kinderman.pudinzinho.core

import org.junit.Assert.*
import org.junit.Test

class TtmlParserTest {
    private fun ttml(body: String) =
        """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body><div>$body</div></body></tt>"""

    @Test fun preservesSyllableSpacingEndsAndInstrumentalGaps() {
        val lines = TtmlParser.parse(ttml("""<p begin="0:10.000" end="00:00:14.000"><span begin="0:10.000" end="0:10.500">Hel</span><span begin="0:10.500" end="0:11.000">lo</span> <span begin="0:13.000" end="0:14.000">you</span></p>"""))
        assertEquals(listOf("Hello you", ""), lines.map { it.text })
        assertEquals(10_000L, lines.first().startMs)
        assertEquals(14_000L, lines.first().endMs)
        assertEquals(listOf(LyricWordSpan(10_000, 0, 3, 10_500),
            LyricWordSpan(10_500, 3, 5, 11_000), LyricWordSpan(13_000, 6, 9, 14_000)), lines.first().spans)
        assertEquals(5f, LyricsTimeline.charProgress(lines, 0, 12_000, 60_000), 0f)
        assertEquals(7.5f, LyricsTimeline.charProgress(lines, 0, 13_500, 60_000), .01f)
        assertEquals(1, LyricsTimeline.activeLine(lines, 40_000))
    }

    @Test fun supportsNestedSyllablesEntitiesAndOffsetTimesWithoutAddingSpaces() {
        val lines = TtmlParser.parse(ttml("""<p begin="10s" end="14s"><span><span begin="0s" end="1s">You &amp; </span><span begin="1s" dur="1s">me</span></span></p>"""))
        assertEquals("You & me", lines.first().text)
        assertEquals(11_000L, lines.first().spans.last().startMs)
        assertEquals(12_000L, lines.first().spans.last().endMs)
        assertEquals(8f, LyricsTimeline.charProgress(lines, 0, 12_500, 60_000), 0f)
    }

    @Test fun backgroundAndTranslationAnnotationsDoNotCorruptTheLeadTiming() {
        val lines = TtmlParser.parse(ttml("""<p begin="0:01" end="0:04"><span begin="0:01" end="0:03">Lead</span><span ttm:role="x-bg"><span begin="0:02" end="0:04">Background</span></span><span ttm:role="x-translation">Translated</span></p>"""))
        assertEquals("Lead", lines.first().text)
        assertEquals(1, lines.first().spans.size)
    }

    @Test fun preservesOverlappingLineEndsWithoutInsertingSilenceOverAnotherLine() {
        val lines = TtmlParser.parse(ttml("""<p begin="0:01" end="0:04"><span begin="0:01" end="0:04">One</span></p><p begin="0:03" end="0:05"><span begin="0:03" end="0:05">Two</span></p>"""))
        assertEquals(listOf("One", "Two", ""), lines.map { it.text })
        assertTrue(LyricsTimeline.charProgress(lines, 0, 3500, 60_000) < 3f)
    }

    @Test fun rejectsUnsafeMalformedAndUnsupportedTiming() {
        for (xml in listOf(
            """<!DOCTYPE tt [<!ENTITY x SYSTEM "file:///secret">]>""" + ttml("&x;"),
            "<tt><body>",
            ttml("""<p begin="0:01" end="0:03"><span begin="0:02" end="0:01">Backwards</span></p>"""),
            ttml("""<p begin="0:01" end="0:03"><span begin="1f" end="2f">Frames</span></p>"""),
        )) {
            assertTrue(runCatching { TtmlParser.parse(xml) }.isFailure)
        }
    }
}
