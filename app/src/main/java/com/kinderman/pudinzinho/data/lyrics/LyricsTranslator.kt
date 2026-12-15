package com.kinderman.pudinzinho.data.lyrics

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.kinderman.pudinzinho.core.LyricWordSpan
import com.kinderman.pudinzinho.core.LyricsDocument
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Translates lyrics on-device to Brazilian Portuguese using ML Kit Language Identification and
 * Translation while preserving line and word-level timing rhythm.
 */
class LyricsTranslator(
    private val detectLanguage: suspend (String) -> String? = ::mlKitDetectLanguage,
    private val translateBatch: suspend (String, List<String>) -> List<String> = ::mlKitTranslateToPortuguese,
) {
    private val cache = ConcurrentHashMap<String, Pair<Int, LyricsDocument>>()

    suspend fun translateToPortuguese(
        trackUri: String,
        document: LyricsDocument,
    ): LyricsDocument {
        if (document.instrumental) return document
        val docHash = document.hashCode()
        cache[trackUri]?.takeIf { it.first == docHash }?.let { return it.second }

        val sample = buildSample(document)
        if (sample.isBlank()) return document

        val detected = detectLanguage(sample)?.lowercase()
        if (detected == "pt" || detected?.startsWith("pt-") == true) {
            cache[trackUri] = docHash to document
            return document
        }
        val sourceLang = detected
            ?.takeIf { it != "und" }
            ?: throw UnsupportedOperationException("Não foi possível identificar o idioma da letra.")

        val translated = if (document.lines.isNotEmpty()) {
            val nonBlankIndices = mutableListOf<Int>()
            val nonBlankTexts = mutableListOf<String>()
            document.lines.forEachIndexed { index, line ->
                if (line.text.isNotBlank()) {
                    nonBlankIndices += index
                    nonBlankTexts += line.text
                }
            }
            val translatedTexts = translateBatch(sourceLang, nonBlankTexts)
            val byIndex = HashMap<Int, String>(nonBlankIndices.size)
            nonBlankIndices.forEachIndexed { i, lineIndex ->
                byIndex[lineIndex] = translatedTexts.getOrElse(i) { document.lines[lineIndex].text }
            }
            val translatedLines = document.lines.mapIndexed { index, line ->
                val translatedText = byIndex[index] ?: line.text
                line.copy(
                    text = translatedText,
                    spans = projectSpans(line.text, line.spans, translatedText),
                )
            }
            document.copy(
                lines = translatedLines,
                plainText = translatedLines.joinToString("\n") { it.text },
            )
        } else {
            val rawLines = document.plainText.lines()
            val nonBlankIndices = mutableListOf<Int>()
            val nonBlankTexts = mutableListOf<String>()
            rawLines.forEachIndexed { index, line ->
                if (line.isNotBlank()) {
                    nonBlankIndices += index
                    nonBlankTexts += line
                }
            }
            val translatedTexts = translateBatch(sourceLang, nonBlankTexts)
            val byIndex = HashMap<Int, String>(nonBlankIndices.size)
            nonBlankIndices.forEachIndexed { i, lineIndex ->
                byIndex[lineIndex] = translatedTexts.getOrElse(i) { rawLines[lineIndex] }
            }
            document.copy(
                plainText = rawLines.mapIndexed { index, line -> byIndex[index] ?: line }
                    .joinToString("\n"),
            )
        }

        cache[trackUri] = docHash to translated
        return translated
    }

    private fun projectSpans(
        originalText: String,
        spans: List<LyricWordSpan>,
        translatedText: String,
    ): List<LyricWordSpan> {
        if (spans.isEmpty() || originalText.isEmpty() || translatedText.isEmpty()) return emptyList()
        val origLen = originalText.length
        val transLen = translatedText.length
        return spans.map { span ->
            val start = ((span.charStart.toLong() * transLen) / origLen).toInt().coerceIn(0, transLen)
            val end = if (span.charEnd >= origLen) {
                transLen
            } else {
                ((span.charEnd.toLong() * transLen) / origLen).toInt().coerceIn(start, transLen)
            }
            span.copy(charStart = start, charEnd = end)
        }
    }

    private fun buildSample(document: LyricsDocument): String {
        val sourceLines = if (document.lines.isNotEmpty()) {
            document.lines.asSequence().map { it.text }
        } else {
            document.plainText.lineSequence()
        }
        return sourceLines
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .take(1_000)
    }
}

private suspend fun mlKitDetectLanguage(sample: String): String? = withContext(Dispatchers.Default) {
    val identifier = LanguageIdentification.getClient()
    try {
        identifier.identifyLanguage(sample).await()
    } finally {
        identifier.close()
    }
}

private suspend fun mlKitTranslateToPortuguese(
    sourceTag: String,
    lines: List<String>,
): List<String> = withContext(Dispatchers.Default) {
    val sourceLang = TranslateLanguage.fromLanguageTag(sourceTag)
        ?: throw UnsupportedOperationException("Idioma não suportado para tradução: $sourceTag")
    val options = TranslatorOptions.Builder()
        .setSourceLanguage(sourceLang)
        .setTargetLanguage(TranslateLanguage.PORTUGUESE)
        .build()
    val translator = Translation.getClient(options)
    try {
        val conditions = DownloadConditions.Builder().build()
        translator.downloadModelIfNeeded(conditions).await()
        lines.map { line ->
            coroutineContext.ensureActive()
            translator.translate(line).await()
        }
    } catch (e: CancellationException) {
        throw e
    } finally {
        translator.close()
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { error ->
        if (cont.isActive) cont.resumeWithException(error)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}
