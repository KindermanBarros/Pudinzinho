package com.kinderman.pudinzinho.core

import kotlin.math.roundToLong

data class LyricWordSpan(val startMs: Long, val charStart: Int, val charEnd: Int)
data class LyricLine(val startMs: Long, val text: String, val spans: List<LyricWordSpan> = emptyList())
data class LyricsDocument(
    val source: String,
    val plainText: String,
    val lines: List<LyricLine> = emptyList(),
    val instrumental: Boolean = false,
)

object LrcParser {
    private val timestamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val wordTimestamp = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")
    private val offset = Regex("\\[offset:([+-]?\\d+)]", RegexOption.IGNORE_CASE)
    fun parse(lrc: String): List<LyricLine> {
        val offsetMs = offset.find(lrc)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return lrc.lineSequence().flatMap { raw ->
            val matches = timestamp.findAll(raw).toList()
            val body = timestamp.replace(raw, "").trim()
            matches.asSequence().flatMap { match ->
                val seconds = match.groupValues[2].toLong()
                if (seconds >= 60) return@flatMap emptySequence()
                val millis = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0
                val startMs = (match.groupValues[1].toLong() * 60_000 + seconds * 1_000 + millis + offsetMs).coerceAtLeast(0)
                val (text, spans) = parseWordSpans(body, offsetMs, startMs)
                val line = LyricLine(startMs, text, spans)
                val endMarker = spans.lastOrNull()?.takeIf {
                    it.charStart == it.charEnd && it.startMs > startMs
                }
                if (endMarker == null) sequenceOf(line)
                else sequenceOf(line, LyricLine(endMarker.startMs, ""))
            }
        }.sortedBy { it.startMs }.distinct().toList()
    }

    private fun parseWordSpans(body: String, offsetMs: Long, lineStartMs: Long): Pair<String, List<LyricWordSpan>> {
        val tags = wordTimestamp.findAll(body).toList()
        if (tags.isEmpty()) return body to emptyList()
        val out = StringBuilder(body.substring(0, tags.first().range.first).trim())
        val spans = mutableListOf<LyricWordSpan>()
        if (out.isNotEmpty()) spans += LyricWordSpan(lineStartMs, 0, out.length)
        for (i in tags.indices) {
            val tag = tags[i]
            val seconds = tag.groupValues[2].toLong()
            if (seconds >= 60) continue
            val millis = tag.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0
            val startMs = (tag.groupValues[1].toLong() * 60_000 + seconds * 1_000 + millis + offsetMs).coerceAtLeast(0)
            val segEnd = if (i + 1 < tags.size) tags[i + 1].range.first else body.length
            val segment = body.substring(tag.range.last + 1, segEnd).trim()
            if (segment.isEmpty()) {
                if (out.isNotEmpty()) spans += LyricWordSpan(startMs, out.length, out.length)
                continue
            }
            if (out.isNotEmpty()) out.append(' ')
            val charStart = out.length
            out.append(segment)
            spans += LyricWordSpan(startMs, charStart, out.length)
        }
        return out.toString() to spans
    }
}

/** All time calculations use the same caller-supplied monotonic clock. */
data class PlaybackAnchor(
    val positionMs: Long = 0,
    val observedAtMs: Long = 0,
    val speed: Float = 0f,
    val durationMs: Long = 0,
) {
    fun positionAt(nowMs: Long): Long =
        (positionMs + ((nowMs - observedAtMs).coerceAtLeast(0) * speed).roundToLong())
            .coerceIn(0, durationMs.coerceAtLeast(0))

    fun audiblePositionAt(nowMs: Long, acousticLatencyMs: Long = 0L): Long {
        val raw = positionAt(nowMs)
        if (speed <= 0f || acousticLatencyMs <= 0L) return raw
        return (raw - (acousticLatencyMs * speed).roundToLong()).coerceIn(0, durationMs.coerceAtLeast(0))
    }
}

object LyricsTimeline {
    /** Timestamp-based fill, with the track end closing the final line. */
    fun lineProgress(
        lines: List<LyricLine>,
        index: Int,
        positionMs: Long,
        durationMs: Long,
        offsetMs: Long = 0,
    ): Float {
        val start = lines.getOrNull(index)?.startMs ?: return 0f
        val end = lines.getOrNull(index + 1)?.startMs ?: durationMs.coerceAtLeast(start)
        val position = positionMs + offsetMs
        if (position < start) return 0f
        if (end <= start) return 1f
        return ((position - start).toDouble() / (end - start)).toFloat().coerceIn(0f, 1f)
    }

    /** Character-level progress using Enhanced LRC word spans when present, else vocal-cadence weighting. */
    fun charProgress(
        lines: List<LyricLine>,
        index: Int,
        positionMs: Long,
        durationMs: Long,
        offsetMs: Long = 0,
    ): Float {
        val line = lines.getOrNull(index) ?: return 0f
        val display = line.text.ifBlank { "..." }
        val start = line.startMs
        val end = lines.getOrNull(index + 1)?.startMs ?: durationMs.coerceAtLeast(start)
        val position = positionMs + offsetMs
        if (position < start) return 0f
        if (end <= start) return display.length.toFloat()
        if (line.text.isBlank()) {
            val fraction = ((position - start).toDouble() / (end - start)).toFloat().coerceIn(0f, 1f)
            return display.length * fraction
        }
        if (line.spans.isNotEmpty()) {
            return spanCharProgress(display, line.spans, position, end)
        }
        val weights = FloatArray(display.length) { charWeight(display[it]) }
        val totalWeight = weights.sum().coerceAtLeast(1f)
        val maxVocalMs = estimatedVocalDuration(lines, index, totalWeight)
        val sungEnd = minOf(end, start + maxVocalMs)
        if (position >= sungEnd) return display.length.toFloat()
        val fraction = ((position - start).toDouble() / (sungEnd - start).coerceAtLeast(1L)).toFloat().coerceIn(0f, 1f)
        return weightedCharIndex(weights, totalWeight * fraction)
    }

    private fun spanCharProgress(display: String, spans: List<LyricWordSpan>, position: Long, lineEnd: Long): Float {
        if (position < spans.first().startMs) return 0f
        for (i in spans.indices) {
            val span = spans[i]
            val spanText = display.substring(span.charStart.coerceIn(0, display.length), span.charEnd.coerceIn(0, display.length))
            val weights = FloatArray(spanText.length) { charWeight(spanText[it]) }
            val totalWeight = weights.sum().coerceAtLeast(1f)
            val nextStart = spans.getOrNull(i + 1)?.startMs ?: minOf(lineEnd, span.startMs + (700L + (totalWeight * 145f).roundToLong()).coerceAtLeast(900L))
            if (position < nextStart || i == spans.lastIndex) {
                if (position >= nextStart) return display.length.toFloat()
                val frac = ((position - span.startMs).toDouble() / (nextStart - span.startMs).coerceAtLeast(1L)).toFloat().coerceIn(0f, 1f)
                return (span.charStart + weightedCharIndex(weights, totalWeight * frac)).coerceIn(0f, display.length.toFloat())
            }
        }
        return display.length.toFloat()
    }

    private fun weightedCharIndex(weights: FloatArray, targetWeight: Float): Float {
        var acc = 0f
        for (i in weights.indices) {
            val w = weights[i]
            if (acc + w >= targetWeight) {
                return i + ((targetWeight - acc) / w).coerceIn(0f, 1f)
            }
            acc += w
        }
        return weights.size.toFloat()
    }

    /**
     * Estimates unmarked vocal duration from nearby verses, excluding explicit rests and long gaps.
     * ponytail: line-only LRC cannot identify the exact vocal end; nearby cadence is still an estimate.
     */
    private fun estimatedVocalDuration(lines: List<LyricLine>, index: Int, weight: Float): Long {
        val rates = (maxOf(0, index - 8) until index).mapNotNull { previous ->
            val line = lines[previous]
            val next = lines[previous + 1]
            if (line.text.isBlank()) return@mapNotNull null
            val markedEnd = line.spans.lastOrNull()?.takeIf { it.charStart == it.charEnd }?.startMs
            if (markedEnd == null && next.text.isBlank()) return@mapNotNull null
            val duration = (markedEnd ?: next.startMs) - line.startMs
            if (duration !in 250L..10_000L) return@mapNotNull null
            val previousWeight = line.text.sumOf { charWeight(it).toDouble() }
            duration / previousWeight.coerceAtLeast(1.0)
        }.sorted()
        if (rates.isEmpty()) return (900L + (weight * 145f).roundToLong()).coerceAtLeast(1800L)
        val middle = rates.size / 2
        val rate = if (rates.size % 2 == 0) (rates[middle - 1] + rates[middle]) / 2 else rates[middle]
        return (weight * rate).roundToLong().coerceAtLeast(250L)
    }

    private fun charWeight(c: Char): Float = when {
        c == ' ' || c == '\t' -> 0.35f
        c in ",;:—-…!?.()" -> 2.2f
        c.lowercaseChar() in "aeiouáéíóúâêôãõàü" -> 1.6f
        c.isLetterOrDigit() -> 1.0f
        else -> 0.6f
    }

    /** Positive offset advances the highlight relative to the audio. */
    fun activeLine(lines: List<LyricLine>, positionMs: Long, offsetMs: Long = 0): Int {
        val target = positionMs + offsetMs
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].startMs <= target) { result = mid; low = mid + 1 }
            else high = mid - 1
        }
        return result
    }
}
