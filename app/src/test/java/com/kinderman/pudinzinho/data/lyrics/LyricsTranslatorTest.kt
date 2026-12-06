package com.kinderman.pudinzinho.data.lyrics

import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricWordSpan
import com.kinderman.pudinzinho.core.LyricsDocument
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTranslatorTest {

    @Test
    fun translatesTimedLinesPreservingStartEndTimingsAndWordSyncSpans() = runBlocking {
        val translator = LyricsTranslator(
            detectLanguage = { "en" },
            translateBatch = { lang, lines ->
                assertEquals("en", lang)
                lines.map { "pt:$it" }
            },
        )
        val original = LyricsDocument(
            source = "Unison",
            plainText = "Hello world\n\nGoodnight",
            lines = listOf(
                LyricLine(
                    startMs = 1_000,
                    text = "Hello world",
                    spans = listOf(
                        LyricWordSpan(1_000, 0, 5, 1_500),
                        LyricWordSpan(1_600, 6, 11, 2_500),
                    ),
                    endMs = 2_500,
                ),
                LyricLine(startMs = 2_600, text = ""),
                LyricLine(startMs = 3_000, text = "Goodnight", endMs = 4_000),
            ),
        )

        val translated = translator.translateToPortuguese("spotify:track:1", original)

        assertEquals(3, translated.lines.size)
        assertEquals(1_000L, translated.lines[0].startMs)
        assertEquals(2_500L, translated.lines[0].endMs)
        assertEquals("pt:Hello world", translated.lines[0].text)
        assertEquals(2, translated.lines[0].spans.size)
        assertEquals(1_000L, translated.lines[0].spans[0].startMs)
        assertEquals(1_500L, translated.lines[0].spans[0].endMs)
        assertEquals(0, translated.lines[0].spans[0].charStart)
        assertEquals(1_600L, translated.lines[0].spans[1].startMs)
        assertEquals(2_500L, translated.lines[0].spans[1].endMs)
        assertEquals("pt:Hello world".length, translated.lines[0].spans[1].charEnd)
        assertEquals(2_600L, translated.lines[1].startMs)
        assertEquals("", translated.lines[1].text)
        assertEquals(3_000L, translated.lines[2].startMs)
        assertEquals(4_000L, translated.lines[2].endMs)
        assertEquals("pt:Goodnight", translated.lines[2].text)
        assertEquals("pt:Hello world\n\npt:Goodnight", translated.plainText)
    }

    @Test
    fun translatesPlainTextPreservingBlankLines() = runBlocking {
        val translator = LyricsTranslator(
            detectLanguage = { "es" },
            translateBatch = { _, lines -> lines.map { "pt:$it" } },
        )
        val original = LyricsDocument(
            source = "LRCLIB",
            plainText = "Hola mundo\n\nBuenas noches",
        )

        val translated = translator.translateToPortuguese("spotify:track:2", original)

        assertTrue(translated.lines.isEmpty())
        assertEquals("pt:Hola mundo\n\npt:Buenas noches", translated.plainText)
    }

    @Test
    fun returnsOriginalDocumentWhenAlreadyPortuguese() = runBlocking {
        var translateCalls = 0
        val translator = LyricsTranslator(
            detectLanguage = { "pt" },
            translateBatch = { _, lines ->
                translateCalls++
                lines
            },
        )
        val original = LyricsDocument(
            source = "LRCLIB",
            plainText = "Eu te amo",
            lines = listOf(LyricLine(1_000, "Eu te amo")),
        )

        val translated = translator.translateToPortuguese("spotify:track:3", original)

        assertEquals(original, translated)
        assertEquals(0, translateCalls)
    }

    @Test
    fun cachesTranslationPerTrackAndDocument() = runBlocking {
        var translateCalls = 0
        val translator = LyricsTranslator(
            detectLanguage = { "en" },
            translateBatch = { _, lines ->
                translateCalls++
                lines.map { "pt:$it" }
            },
        )
        val original = LyricsDocument(
            source = "LRCLIB",
            plainText = "Hello",
            lines = listOf(LyricLine(500, "Hello")),
        )

        val first = translator.translateToPortuguese("spotify:track:4", original)
        val second = translator.translateToPortuguese("spotify:track:4", original)

        assertEquals(first, second)
        assertEquals(1, translateCalls)
    }
}
