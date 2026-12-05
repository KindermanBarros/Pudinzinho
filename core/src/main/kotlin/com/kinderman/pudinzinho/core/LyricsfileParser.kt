package com.kinderman.pudinzinho.core

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.nodes.NodeId
import org.yaml.snakeyaml.nodes.Tag
import org.yaml.snakeyaml.representer.Representer
import org.yaml.snakeyaml.resolver.Resolver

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
        val resolver = object : Resolver() {
            override fun resolve(kind: NodeId, value: String?, implicit: Boolean): Tag {
                val tag = super.resolve(kind, value, implicit)
                return if (implicit && tag == Tag.BOOL &&
                    !value.equals("true", ignoreCase = true) &&
                    !value.equals("false", ignoreCase = true)
                ) Tag.STR else tag
            }
        }
        val dumper = DumperOptions()
        val parser = Yaml(SafeConstructor(options), Representer(dumper), dumper, options, resolver)
        val root = requireNotNull(parser.load<Any>(yaml) as? Map<*, *>)
        require(root["version"] == "1.0")
        val metadata = requireNotNull(root["metadata"] as? Map<*, *>)
        val offsetMs = (metadata["offset_ms"] as? Number)?.toLong() ?: 0L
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
            val start = (timestamp(line["start_ms"]) + offsetMs).coerceAtLeast(0L)
            val end = line["end_ms"]?.let { maxOf(start, (timestamp(it) + offsetMs).coerceAtLeast(0L)) }
            val words = line["words"]?.let { requireNotNull(it as? List<*>) }.orEmpty()
            require(words.size <= 5000)
            val joined = StringBuilder()
            val spans = words.map { item ->
                val word = requireNotNull(item as? Map<*, *>)
                val segment = requireNotNull(word["text"] as? String)
                val first = joined.length
                joined.append(segment)
                require(joined.length <= 100_000)
                val rawWordStart = (timestamp(word["start_ms"]) + offsetMs).coerceAtLeast(0L)
                val wordStart = if (end != null) rawWordStart.coerceIn(start, end) else maxOf(start, rawWordStart)
                val rawWordEnd = word["end_ms"]?.let { (timestamp(it) + offsetMs).coerceAtLeast(0L) }
                val wordEnd = rawWordEnd?.let { if (end != null) it.coerceIn(wordStart, end) else maxOf(wordStart, it) }
                LyricWordSpan(wordStart, first, joined.length, wordEnd)
            }
            if (words.isNotEmpty()) require(joined.toString().trim() == text.trim())
            val validSpans = spans.sortedBy { it.startMs }
            LyricLine(start, text, validSpans, end ?: validSpans.mapNotNull { it.endMs }.maxOrNull())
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
        require(value is Number)
        val ms = value.toDouble()
        require(ms.isFinite())
        return ms.toLong().also { require(it in 0L..86_400_000L) }
    }
}
