package com.kinderman.pudinzinho.core

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor

/** Safe, bounded Lyricsfile 1.0 decoding; missing word ends remain absent, never fabricated. */
object LyricsfileParser {
    fun parse(yaml: String, source: String): LyricsDocument {
        require(yaml.length <= 1_000_000)
        val options = LoaderOptions().apply {
            codePointLimit = 1_000_000
            nestingDepthLimit = 32
            maxAliasesForCollections = 0
            isAllowDuplicateKeys = false
        }
        val root = requireNotNull(Yaml(SafeConstructor(options)).load<Any>(yaml) as? Map<*, *>)
        require(root["version"] == "1.0")
        val metadata = requireNotNull(root["metadata"] as? Map<*, *>)
        require(metadata["offset_ms"] == null || (metadata["offset_ms"] as? Number)?.toLong() == 0L)
        val instrumental = metadata["instrumental"] == true
        val plain = root["plain"]?.let { requireNotNull(it as? String) }.orEmpty()
        val records = root["lines"]?.let { requireNotNull(it as? List<*>) }.orEmpty()
        require(records.size <= 5000 && plain.length <= 100_000)
        var totalChars = 0
        val lines = records.map { record ->
            val line = requireNotNull(record as? Map<*, *>)
            val text = requireNotNull(line["text"] as? String)
            totalChars += text.length
            require(totalChars <= 100_000)
            val start = timestamp(line["start_ms"])
            val end = line["end_ms"]?.let(::timestamp)
            require(end == null || end >= start)
            val words = line["words"]?.let { requireNotNull(it as? List<*>) }.orEmpty()
            require(words.size <= 5000)
            val joined = StringBuilder()
            val spans = words.map { item ->
                val word = requireNotNull(item as? Map<*, *>)
                val segment = requireNotNull(word["text"] as? String)
                val first = joined.length
                joined.append(segment)
                require(joined.length <= 100_000)
                val wordStart = timestamp(word["start_ms"])
                val wordEnd = word["end_ms"]?.let(::timestamp)
                require(wordStart >= start && (end == null || wordStart <= end))
                require(wordEnd == null || (wordEnd >= wordStart && (end == null || wordEnd <= end)))
                LyricWordSpan(wordStart, first, joined.length, wordEnd)
            }
            if (words.isNotEmpty()) require(joined.toString() == text)
            spans.zipWithNext().forEach { (a, b) -> require(b.startMs >= a.startMs) }
            LyricLine(start, text, spans, end ?: spans.mapNotNull { it.endMs }.maxOrNull())
        }.sortedBy { it.startMs }
        require(!instrumental || (lines.isEmpty() && plain.isBlank()))
        val filtered = lines.dropLastWhile { isTrailingCredit(it.text) }
        val timed = buildList {
            var coveredUntil = 0L
            filtered.forEachIndexed { index, line ->
                add(line)
                line.endMs?.let { end ->
                    coveredUntil = maxOf(coveredUntil, end)
                    val nextStart = filtered.getOrNull(index + 1)?.startMs
                    if (nextStart == null || nextStart - coveredUntil >= 3_000L) {
                        add(LyricLine(coveredUntil, ""))
                    }
                }
            }
        }
        return LyricsDocument(source, plain.ifBlank { lines.joinToString("\n") { it.text } }, timed, instrumental)
    }

    private fun timestamp(value: Any?): Long {
        require(value is Int || value is Long)
        return (value as Number).toLong().also { require(it in 0L..86_400_000L) }
    }
}
