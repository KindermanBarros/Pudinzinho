package com.kinderman.pudinzinho.data.tts

import com.kinderman.pudinzinho.core.BookChapter
import com.kinderman.pudinzinho.core.BookParagraph
import com.kinderman.pudinzinho.core.BookSentence
import com.kinderman.pudinzinho.core.OrpheusVoiceReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsPipelineTest {
    @Test fun thermalSchedulerReducesThreadsAndLookaheadUnderHeat() {
        val cool = ThermalPolicy.compute(thermalLevel = 0, availableCores = 8)
        assertEquals(6, cool.threads)
        assertEquals(3, cool.lookaheadDepth)
        assertEquals(0L, cool.cooldownMs)

        val severe = ThermalPolicy.compute(thermalLevel = 3, availableCores = 8)
        assertEquals(2, severe.threads)
        assertEquals(1, severe.lookaheadDepth)
        assertTrue(severe.cooldownMs >= 250L)
    }

    @Test fun wavWriterProducesValid24KhzMonoHeader() {
        val pcm = floatArrayOf(0f, 0.5f, -0.5f, 1.0f)
        val wav = PcmAudioEncoder.toWavBytes(pcm, sampleRate = 24_000)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals(44 + pcm.size * 2, wav.size)
    }

    @Test fun zeroShotReferenceJsonParsesCleanly() {
        val json = """{"language":"pt-br","transcript":"Oi amor.","audioTokens":"<custom_token_10>"}"""
        val parsed = OrpheusVoiceReferenceLoader.parseJson(json)
        assertEquals(OrpheusVoiceReference("Oi amor.", "<custom_token_10>"), parsed)
    }

    @Test fun appendSilencePadsExactSampleCount() {
        val pcm = floatArrayOf(0.1f, -0.2f)
        val padded = PcmAudioEncoder.appendSilence(pcm, silenceMs = 200, sampleRate = 24_000)
        assertEquals(2 + 4_800, padded.size)
        assertEquals(0f, padded.last(), 0f)
    }

    @Test fun sentencePlannerAssignsIntraAndParagraphEndPauses() {
        val chapter = BookChapter(
            index = 0,
            title = "Capítulo 1",
            paragraphs = listOf(
                BookParagraph(
                    index = 0,
                    sentences = listOf(
                        BookSentence(0, "Primeira frase."),
                        BookSentence(1, "Segunda frase."),
                    ),
                ),
                BookParagraph(
                    index = 1,
                    sentences = listOf(
                        BookSentence(2, "Terceira frase."),
                    ),
                ),
            ),
        )
        val planned = AudiobookSentencePlanner.flattenChapter(chapter)
        assertEquals(3, planned.size)
        assertEquals(180, planned[0].pauseMs)
        assertEquals(450, planned[1].pauseMs)
        assertEquals(450, planned[2].pauseMs)
    }

    @Test fun splitsLongRunOnSentenceIntoBoundedBreathClauses() {
        val longProse = "He rode out across the salt flats and the sun burned red behind the mountains and " +
            "the horses kicked up dust along the dry arroyo; they stopped beside an old adobe wall, " +
            "and the kid watched the horizon where the storm was gathering and the wind carried ash " +
            "from the burned timber across the plain and no man spoke until nightfall."
        val chapter = BookChapter(
            index = 0,
            title = "Part One",
            paragraphs = listOf(
                BookParagraph(0, listOf(BookSentence(42, longProse))),
            ),
        )
        val planned = AudiobookSentencePlanner.flattenChapter(chapter)
        assertTrue(planned.size >= 3)
        assertTrue(planned.all { it.text.length <= 180 })
        assertTrue(planned.all { it.globalIndex == 42 })
        assertEquals(450, planned.last().pauseMs)
        assertTrue(planned.dropLast(1).all { it.pauseMs in 40..120 })
    }

    @Test fun skipsPunctuationOnlyDividers() {
        val chapter = BookChapter(
            index = 0,
            title = "Divider",
            paragraphs = listOf(
                BookParagraph(0, listOf(BookSentence(0, "---"), BookSentence(1, "* * *"), BookSentence(2, "Real line."))),
            ),
        )
        val planned = AudiobookSentencePlanner.flattenChapter(chapter)
        assertEquals(1, planned.size)
        assertEquals("Real line.", planned.single().text)
    }

    @Test fun firstSentenceUsesFastStartClauseLimit() {
        val longFirst = "He is pale and thin, he wears a thin and ragged linen shirt and he stokes the scullery fire in the dark."
        val chapter = BookChapter(
            index = 0,
            title = "Part One",
            paragraphs = listOf(BookParagraph(0, listOf(BookSentence(0, longFirst)))),
        )
        val planned = AudiobookSentencePlanner.flattenChapter(chapter, startGlobalSentenceIndex = 0)
        assertTrue(planned.size >= 2)
        assertTrue(planned.first().text.length <= 80)
        assertEquals(0, planned.first().globalIndex)
    }

    @Test fun fastStartWavSkipsMediaCodecAndWritesValidWav() {
        val dir = java.nio.file.Files.createTempDirectory("opus-fast-wav").toFile()
        try {
            val cache = OpusAudioCache(dir)
            val file = cache.getOrEncode("fast_key", floatArrayOf(0f, 0.25f, -0.25f), 24_000, preferFastWav = true)
            assertTrue(file.name.endsWith(".wav"))
            assertTrue(file.isFile && file.length() > 44L)
        } finally {
            dir.deleteRecursively()
        }
    }
}
