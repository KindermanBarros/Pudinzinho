package com.kinderman.pudinzinho.data.tts

import com.kinderman.pudinzinho.core.BookChapter
import com.kinderman.pudinzinho.core.BookParagraph
import com.kinderman.pudinzinho.core.BookSentence
import com.kinderman.pudinzinho.core.OrpheusVoiceReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsPipelineTest {
    @Test fun paragraphProgressCompletesOnlyAfterItsLastUnitIncludingAcrossChapters() {
        val segments = listOf(
            NarratableSentence(0, 0, 0, 0, "First unit.", 140),
            NarratableSentence(0, 0, 0, 1, "Second unit.", 340),
            NarratableSentence(0, 1, 1, 0, "Next paragraph.", 340),
            NarratableSentence(1, 0, 2, 0, "Next chapter first unit.", 140),
            NarratableSentence(1, 0, 2, 1, "Next chapter last unit.", 340),
        )
        assertEquals(setOf(1, 2, 4), AudiobookSentencePlanner.paragraphEndIndices(segments))
        assertTrue(AudiobookSentencePlanner.paragraphEndIndices(emptyList()).isEmpty())
    }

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

    @Test fun sentencePlannerKeepsParagraphContinuousWithoutCommaSplits() {
        val chapter = BookChapter(
            index = 0,
            title = "Capítulo 1",
            paragraphs = listOf(
                BookParagraph(
                    index = 0,
                    sentences = listOf(
                        BookSentence(0, "Naquela noite, sob a chuva fina, caminhamos pela praça."),
                        BookSentence(1, "Conversamos sobre tudo, sem pressa, até amanhecer."),
                    ),
                ),
                BookParagraph(
                    index = 1,
                    sentences = listOf(
                        BookSentence(2, "Terceiro parágrafo, curto."),
                    ),
                ),
            ),
        )
        val planned = AudiobookSentencePlanner.flattenChapter(chapter, engine = TtsEngineType.KOKORO)
        assertEquals(2, planned.size)
        assertEquals(0, planned[0].paragraphIndex)
        assertEquals("Naquela noite, sob a chuva fina, caminhamos pela praça. Conversamos sobre tudo, sem pressa, até amanhecer.", planned[0].text)
        assertEquals(340, planned[0].pauseMs)
        assertEquals(1, planned[1].paragraphIndex)
        assertEquals("Terceiro parágrafo, curto.", planned[1].text)
        assertEquals(340, planned[1].pauseMs)
    }

    @Test fun longParagraphProducesSingleMediaItemWithSafeSentenceUnits() {
        val s1 = "Primeira frase longa com vírgulas, pausas naturais, detalhes da viagem e observações sobre a estrada que seguia até o horizonte distante."
        val s2 = "Segunda frase também longa, cheia de descrições, nomes de lugares antigos e lembranças de quem passou por ali antes."
        val s3 = "Terceira frase que completa o parágrafo e ultrapassa o limite de 360 caracteres para Kokoro com bastante folga na narração."
        val chapter = BookChapter(
            index = 0,
            title = "Capítulo 2",
            paragraphs = listOf(
                BookParagraph(0, listOf(BookSentence(10, s1), BookSentence(11, s2), BookSentence(12, s3))),
            ),
        )
        val planned = AudiobookSentencePlanner.flattenChapter(chapter, engine = TtsEngineType.KOKORO)
        assertEquals(1, planned.size)
        val para = planned.single()
        assertEquals(3, para.units.size)
        assertTrue(para.units.all { it.text.length <= 200 })
        assertEquals(140, para.units[0].pauseMs)
        assertEquals(140, para.units[1].pauseMs)
        assertEquals(340, para.units[2].pauseMs)
        assertEquals(10, para.globalIndex)
    }

    @Test fun splitsOversizeSingleSentenceOnlyWhenExceedingEngineLimit() {
        val longProse = "He rode out across the salt flats and the sun burned red behind the mountains and " +
            "the horses kicked up dust along the dry arroyo; they stopped beside an old adobe wall, " +
            "and the kid watched the horizon where the storm was gathering and the wind carried ash " +
            "from the burned timber across the plain and no man spoke until nightfall, " +
            "while the cold stars rose above the desert ridge and the coyotes called from the canyon."
        val chapter = BookChapter(
            index = 0,
            title = "Part One",
            paragraphs = listOf(
                BookParagraph(0, listOf(BookSentence(42, longProse))),
            ),
        )
        val planned = AudiobookSentencePlanner.flattenChapter(chapter, engine = TtsEngineType.KOKORO)
        assertEquals(1, planned.size)
        val units = planned.single().units
        assertTrue(units.size >= 3)
        assertTrue(units.all { it.text.length <= 200 })
        assertEquals(340, units.last().pauseMs)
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

    @Test fun trimEdgesRemovesLeadingAndTrailingDeadAir() {
        val silence = FloatArray(2400) { 0f }
        val voiced = FloatArray(1000) { 0.3f }
        val input = silence + voiced + silence
        val trimmed = PcmAudioEncoder.trimEdges(input, sampleRate = 24_000, threshold = 0.0035f, keepMarginMs = 20)
        assertEquals(1000 + 480 + 480, trimmed.size)
    }

    @Test fun stitchSegmentsAppliesMicroFadeAndPadsExactSilence() {
        val seg1 = FloatArray(1200) { 0.5f }
        val seg2 = FloatArray(1200) { -0.4f }
        val stitched = PcmAudioEncoder.stitchSegments(
            listOf(seg1 to 100, seg2 to 200),
            sampleRate = 24_000,
        )
        // 1200 + 2400 (100ms) + 1200 + 4800 (200ms) = 9600
        assertEquals(9600, stitched.size)
        assertEquals(0f, stitched[0], 0.0001f)
        assertEquals(0f, stitched[1199], 0.001f)
        assertEquals(0f, stitched[3600], 0.0001f)
    }

    @Test fun persistentOutputDirTakesPriorityInGetCachedIfPresent() {
        val cacheDir = java.nio.file.Files.createTempDirectory("opus-cache").toFile()
        val persistDir = java.nio.file.Files.createTempDirectory("opus-persist").toFile()
        try {
            val cache = OpusAudioCache(cacheDir)
            val key = cache.cacheKey("KOKORO", "kokoro-q8", "pf_dora", 1.0f, "Olá.", 340)
            val written = cache.getOrEncode(key, floatArrayOf(0f, 0.2f, -0.2f), 24_000, preferFastWav = true, outputDir = persistDir)
            assertTrue(written.parentFile == persistDir)
            val found = cache.getCachedIfPresent(key, persistentDir = persistDir)
            assertEquals(written.canonicalPath, found?.canonicalPath)
        } finally {
            cacheDir.deleteRecursively()
            persistDir.deleteRecursively()
        }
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

    @Test fun thermalPolicyCapsLargeLlmThreadsToBigCores() {
        val coolLlm = ThermalPolicy.compute(thermalLevel = 0, availableCores = 8, isLargeLlm = true)
        assertEquals(4, coolLlm.threads)
        val hotLlm = ThermalPolicy.compute(thermalLevel = 3, availableCores = 8, isLargeLlm = true)
        assertEquals(2, hotLlm.threads)
    }

    @Test fun blendedProgressInterpolatesMonotonicallyWithinParagraph() {
        val p0 = com.kinderman.pudinzinho.core.computeBlendedProgress(0L, 100L, 0.0f, 400L)
        val pMid = com.kinderman.pudinzinho.core.computeBlendedProgress(0L, 100L, 0.5f, 400L)
        val pEnd = com.kinderman.pudinzinho.core.computeBlendedProgress(0L, 100L, 1.0f, 400L)
        assertEquals(0.0f, p0, 0.001f)
        assertEquals(0.125f, pMid, 0.001f)
        assertEquals(0.25f, pEnd, 0.001f)
    }

    @Test fun etaTrackerResetTracksFromInitialWorkOnResume() {
        val tracker = com.kinderman.pudinzinho.core.EtaTracker()
        tracker.reset(initialCompletedWork = 500L, nowElapsedMs = 1_000L)
        val snap = tracker.update(completedWork = 750L, totalWork = 1_000L, nowElapsedMs = 2_000L)
        assertEquals(0.75f, snap.fraction, 0.001f)
        assertEquals(1L, snap.remainingSeconds)
    }

    @Test fun orpheusPlannerStreamsPerUnitWhilePreservingParagraphHighlight() {
        val chapter = BookChapter(
            index = 0,
            title = "Cap 1",
            paragraphs = listOf(
                BookParagraph(
                    index = 0,
                    sentences = listOf(
                        BookSentence(0, "Primeira frase longa para testar a divisão de unidades em stream contínuo do Orpheus."),
                        BookSentence(1, "Segunda frase igualmente longa para garantir duas unidades separadas no mesmo parágrafo."),
                    ),
                ),
            ),
        )
        val planned = AudiobookSentencePlanner.flattenChapter(chapter, engine = TtsEngineType.ORPHEUS)
        assertTrue(planned.size >= 2)
        assertTrue(planned.all { it.paragraphIndex == 0 && it.globalIndex == 0 })
        assertEquals(0, planned[0].chunkIndex)
        assertEquals(1, planned[1].chunkIndex)
    }

    @Test fun bufferedParagraphCounterCountsDistinctAheadParagraphs() {
        val mediaIds = listOf(
            "book|b1|0|0|0|0",
            "book|b1|0|0|0|1",
            "book|b1|0|2|1|0",
            "book|b1|0|2|1|1",
            "book|b1|0|4|2|0",
            "book|b1|0|6|3|0",
        )
        assertEquals(3, TtsPlaybackController.countBufferedParagraphsAhead(mediaIds, currentIndex = 0))
        assertEquals(2, TtsPlaybackController.countBufferedParagraphsAhead(mediaIds, currentIndex = 2))
    }
}
