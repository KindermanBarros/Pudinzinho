package com.kinderman.pudinzinho.core

import org.junit.Assert.*
import org.junit.Test

class LyricsfileParserTest {
    private val yaml = """
        version: '1.0'
        metadata:
          title: Example
          artist: Artist
        lines:
          - text: 'Our song'
            start_ms: 10000
            end_ms: 14000
            words:
              - text: 'Our '
                start_ms: 10000
                end_ms: 11000
              - text: 'song'
                start_ms: 13000
                end_ms: 14000
        plain: |
          Our song
    """.trimIndent()

    @Test fun usesWordBoundsAndKeepsInstrumentalSilence() {
        val doc = LyricsfileParser.parse(yaml, "LRCLIB")
        assertEquals("Our song", doc.lines.first().text)
        assertEquals(11_000L, doc.lines.first().spans.first().endMs)
        assertEquals(4f, LyricsTimeline.charProgress(doc.lines, 0, 12_000, 60_000), 0f)
        assertEquals(14_000L, doc.lines.last().startMs)
        assertEquals("", doc.lines.last().text)
    }

    @Test fun acceptsWordStartsWhenOptionalWordEndsAreAbsentWithoutFabricatingEnds() {
        val doc = LyricsfileParser.parse(yaml.replace("        end_ms: 11000\n", "")
            .replace("        end_ms: 14000\n", ""), "LRCLIB")
        assertTrue(doc.lines.first().hasWordTiming)
        assertTrue(doc.lines.first().spans.all { it.endMs == null })
    }

    @Test fun malformedUnsafeVersionsAndDuplicateKeysAreRejected() {
        for (source in listOf(yaml.replace("'1.0'", "'9.0'"),
            yaml + "\nversion: '1.0'", "!!java.lang.ProcessBuilder {}",
            yaml.replace("start_ms: 13000", "start_ms: -1"),
            yaml.replace("text: 'Our song'", "text: 'Different'"))) {
            assertTrue(runCatching { LyricsfileParser.parse(source, "LRCLIB") }.isFailure)
        }
    }
}
