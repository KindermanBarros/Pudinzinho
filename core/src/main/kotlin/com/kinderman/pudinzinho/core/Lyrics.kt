package com.kinderman.pudinzinho.core

import kotlin.math.roundToLong

data class LyricLine(val startMs: Long, val text: String)
data class LyricsDocument(
    val source: String,
    val plainText: String,
    val lines: List<LyricLine> = emptyList(),
    val instrumental: Boolean = false,
)

object LrcParser {
    private val timestamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val offset = Regex("\\[offset:([+-]?\\d+)]", RegexOption.IGNORE_CASE)
    fun parse(lrc: String): List<LyricLine> {
        val offsetMs = offset.find(lrc)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return lrc.lineSequence().flatMap { raw ->
            val matches = timestamp.findAll(raw).toList()
            val text = timestamp.replace(raw, "").trim()
            matches.asSequence().mapNotNull { match ->
                val seconds = match.groupValues[2].toLong()
                if (seconds >= 60) return@mapNotNull null
                val millis = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0
                LyricLine((match.groupValues[1].toLong() * 60_000 + seconds * 1_000 + millis + offsetMs).coerceAtLeast(0), text)
            }
        }.sortedBy { it.startMs }.distinct().toList()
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
