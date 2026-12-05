package com.kinderman.pudinzinho.core

import kotlin.math.roundToLong

private val trailingCreditRegex = Regex(
    "^\\s*(?:letras?\\s+de|enviadas?\\s+por|enviado\\s+por|composta\\s+por|lyrics?\\s+by|submitted\\s+by|provided\\s+by|paroles\\s+de)\\b.*$",
    RegexOption.IGNORE_CASE,
)

internal fun isTrailingCredit(text: String): Boolean =
    text.isNotBlank() && trailingCreditRegex.matches(text.trim())

fun stripTrailingLyricCredits(plain: String): String =
    plain.lines().dropLastWhile { it.isBlank() || isTrailingCredit(it) }.joinToString("\n")

private val editorialCreditRegex = Regex(
    "^\\s*[\\[【(（]?\\s*(?:作[词詞曲]|[编編]曲|作[词詞]\\s*[/／&、]\\s*作曲|" +
        "[词詞]\\s*[/／&、]\\s*曲|[词詞曲]|[译譯]者|翻[译譯]|" +
        "作詞者|作曲者|演唱|歌手|制作人|製作人|" +
        "lyrics?\\s+by|written\\s+by|compos(?:er|ers|ed\\s+by)|" +
        "songwriters?|lyricists?|arrang(?:er|ed\\s+by)|produc(?:er|ed\\s+by)|" +
        "作詞・作曲|作詞/作曲)\\s*[:：].+?[\\]】)）]?\\s*$",
    RegexOption.IGNORE_CASE,
)

private val labelledCreditRegex = Regex(
    "^(?:(?:original|additional|executive|co[- ]?)\\s+)?(?:" +
        "lyrics?|music|words|written|songwrit(?:er|ers|ing)|compos(?:er|ers|ition)|" +
        "lyricists?|vocals?|singers?|performers?|artists?|" +
        "produc(?:er|ers|tion)|arrang(?:er|ers|ement)|mix(?:ing|ed)?|master(?:ing|ed)?|" +
        "record(?:ing|ed)|engineer(?:ing)?|translat(?:or|ors|ion)|" +
        "transcri(?:ber|ption)|edit(?:or|ing)|synchroni[sz](?:ation|ed)|" +
        "uploaded|submitted|provided|contributed|credits?|" +
        "letra|m[uú]sica|composi[çc][aã]o|compositor(?:es)?|autor(?:es)?|" +
        "produ[çc][aã]o|produtor(?:es)?|arranjo|mixagem|masteriza[çc][aã]o|" +
        "tradu[çc][aã]o|tradutor(?:a)?|transcri[çc][aã]o|revis[aã]o|" +
        "sincroniza[çc][aã]o|enviad[ao]|colabora[çc][aã]o|cr[eé]ditos|" +
        "letras|m[uú]sica|composici[oó]n|producci[oó]n|traducci[oó]n|" +
        "paroles|musique|traduction|interpr[eè]te)" +
        "(?:\\s*(?:/|&|and|e|y|et)\\s*(?:lyrics?|music|words|letra|m[uú]sica))?" +
        "(?:\\s+(?:by|por|de))?\\s*[:：=–—-]\\s*\\S.*$",
    RegexOption.IGNORE_CASE,
)

private val attributionCreditRegex = Regex(
    "^(?:lyrics?\\s+by|music\\s+by|words\\s+by|written\\s+by|" +
        "composed\\s+by|produced\\s+by|arranged\\s+by|mixed\\s+by|mastered\\s+by|" +
        "translated\\s+by|transcribed\\s+by|synced\\s+by|synchroni[sz]ed\\s+by|" +
        "submitted\\s+by|uploaded\\s+by|provided\\s+by|" +
        "letra\\s+(?:de|por)|composi[çc][aã]o\\s+(?:de|por)|" +
        "tradu[çc][aã]o\\s+(?:de|por)|enviad[ao]\\s+por|paroles\\s+de)" +
        "\\s*[:：-]?\\s+\\S.*$",
    RegexOption.IGNORE_CASE,
)

private val lyricMetadataRegex = Regex(
    "^\\[(?:ar|ti|al|au|by|re|ve|length|offset):[^\\]]*]$",
    RegexOption.IGNORE_CASE,
)

private val promotionalCreditRegex = Regex(
    "^(?:(?:https?://|www\\.)\\S+|" +
        "(?:visit|more\\s+lyrics\\s+(?:at|on)|lyrics\\s+(?:from|at)|" +
        "download\\s+(?:the\\s+)?(?:song|lyrics)\\s+(?:at|from))\\s+" +
        "(?:https?://|www\\.)\\S+|" +
        "\\d*\\s*contributors?|\\d*\\s*embed)$",
    RegexOption.IGNORE_CASE,
)

private fun isEditorialCredit(text: String): Boolean {
    val normalized = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
        .trim().trim('\uFEFF', '\u200B').trim()
    val unwrapped = normalized.trim('[', ']', '【', '】', '(', ')', '（', '）', '*').trim()
    return editorialCreditRegex.matches(normalized) ||
        labelledCreditRegex.matches(unwrapped) || attributionCreditRegex.matches(unwrapped) ||
        lyricMetadataRegex.matches(normalized) || promotionalCreditRegex.matches(unwrapped)
}

/** Removes editorial attribution and provider debris, preserving sung text and word offsets. */
fun LyricsDocument.withoutEditorialCredits(): LyricsDocument = copy(
    plainText = plainText.lines().filterNot(::isEditorialCredit).joinToString("\n"),
    lines = lines.filterNot { isEditorialCredit(it.text) },
)

data class LyricWordSpan(val startMs: Long, val charStart: Int, val charEnd: Int, val endMs: Long? = null)
data class LyricLine(
    val startMs: Long,
    val text: String,
    val spans: List<LyricWordSpan> = emptyList(),
    val endMs: Long? = null,
) {
    val hasWordTiming: Boolean get() = spans.any { it.charEnd > it.charStart }
}

data class LyricsCredit(
    val providerName: String,
    val providerUrl: String,
    val contributorName: String,
    val contributorUrl: String,
)
data class LyricsDocument(
    val source: String,
    val plainText: String,
    val lines: List<LyricLine> = emptyList(),
    val instrumental: Boolean = false,
    val credit: LyricsCredit? = null,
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
        }.sortedBy { it.startMs }.distinct().toList().dropLastWhile { isTrailingCredit(it.text) }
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
        val end = lines[index].endMs ?: lines.getOrNull(index + 1)?.startMs ?: durationMs.coerceAtLeast(start)
        val position = positionMs + offsetMs
        if (position < start) return 0f
        if (end <= start) return 1f
        return ((position - start).toDouble() / (end - start)).toFloat().coerceIn(0f, 1f)
    }

    /** Source word timing drives letter fill; line-only lyrics highlight at the line timestamp. */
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
        val end = line.endMs ?: lines.getOrNull(index + 1)?.startMs ?: durationMs.coerceAtLeast(start)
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
        return display.length.toFloat()
    }

    private fun spanCharProgress(display: String, spans: List<LyricWordSpan>, position: Long, lineEnd: Long): Float {
        if (position < spans.first().startMs) return 0f
        var completed = 0f
        for (i in spans.indices) {
            val span = spans[i]
            if (position < span.startMs) return completed
            if (span.endMs != null) {
                val end = minOf(span.endMs, lineEnd)
                if (position < end && end > span.startMs) {
                    val fraction = (position - span.startMs).toFloat() / (end - span.startMs)
                    return span.charStart + (span.charEnd - span.charStart) * fraction
                }
                completed = span.charEnd.toFloat()
                continue
            }
            val spanText = display.substring(span.charStart.coerceIn(0, display.length), span.charEnd.coerceIn(0, display.length))
            val weights = FloatArray(spanText.length) { charWeight(spanText[it]) }
            val totalWeight = weights.sum().coerceAtLeast(1f)
            val nextStart = spans.getOrNull(i + 1)?.startMs ?: lineEnd
            if (position < nextStart || i == spans.lastIndex) {
                if (position >= nextStart) return display.length.toFloat()
                val frac = ((position - span.startMs).toDouble() / (nextStart - span.startMs).coerceAtLeast(1L)).toFloat().coerceIn(0f, 1f)
                return (span.charStart + weightedCharIndex(weights, totalWeight * frac)).coerceIn(0f, display.length.toFloat())
            }
        }
        return if (spans.last().endMs != null) completed else display.length.toFloat()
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
