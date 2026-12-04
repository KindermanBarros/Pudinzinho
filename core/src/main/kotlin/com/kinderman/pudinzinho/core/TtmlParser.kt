package com.kinderman.pudinzinho.core

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToLong

/** Parses bounded, absolute-clock or parent-relative offset TTML; never resolves external XML. */
object TtmlParser {
    private const val MAX_CHARS = 1_000_000
    private const val MAX_TIME_MS = 86_400_000L
    private val forbiddenDeclaration = Regex("<!\\s*(DOCTYPE|ENTITY)", RegexOption.IGNORE_CASE)
    private val whitespace = Regex("[\\t\\n\\r ]+")
    private val clock = Regex("(?:\\d+:)?\\d{1,2}:\\d{2}(?:\\.\\d+)?")
    private val offset = Regex("(\\d+(?:\\.\\d+)?)(ms|s|m|h)?")

    fun parse(xml: String): List<LyricLine> {
        require(xml.length <= MAX_CHARS && !forbiddenDeclaration.containsMatchIn(xml))
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
            isExpandEntityReferences = false
        }
        val builder = factory.newDocumentBuilder().apply {
            setEntityResolver { _, _ -> throw IllegalArgumentException("External XML is unsupported") }
        }
        val document = builder.parse(InputSource(StringReader(xml)))
        val root = document.documentElement
        require(root.localName == "tt" && root.namespaceURI == "http://www.w3.org/ns/ttml")
        val bodies = root.getElementsByTagNameNS(root.namespaceURI, "body")
        require(bodies.length == 1)
        val paragraphs = (bodies.item(0) as Element).getElementsByTagNameNS(root.namespaceURI, "p")
        require(paragraphs.length <= 5000)
        var totalChars = 0
        val lines = (0 until paragraphs.length).mapNotNull { index ->
            val paragraph = paragraphs.item(index) as Element
            val start = time(paragraph.getAttribute("begin"), 0)
            val end = ending(paragraph, 0, start)
            require(end > start)
            val text = StringBuilder()
            val spans = mutableListOf<LyricWordSpan>()
            collect(paragraph, start, end, text, spans, 0)
            val leading = text.length - text.toString().trimStart().length
            val display = text.toString().trim()
            totalChars += display.length
            require(totalChars <= 100_000 && spans.size <= 5000)
            val adjusted = spans.mapNotNull { span ->
                val first = (span.charStart - leading).coerceIn(0, display.length)
                val last = (span.charEnd - leading).coerceIn(0, display.length)
                if (last <= first) null else span.copy(charStart = first, charEnd = last)
            }
            adjusted.zipWithNext().forEach { (a, b) ->
                require(b.startMs >= requireNotNull(a.endMs)) { "Overlapping word timing" }
            }
            if (display.isBlank()) null else LyricLine(start, display, adjusted, end)
        }.sortedBy { it.startMs }
        var coveredUntil = 0L
        val filtered = lines.dropLastWhile { isTrailingCredit(it.text) }
        return buildList {
            filtered.forEachIndexed { index, line ->
                add(line)
                coveredUntil = maxOf(coveredUntil, requireNotNull(line.endMs))
                val nextStart = filtered.getOrNull(index + 1)?.startMs
                if (nextStart == null || nextStart - coveredUntil >= 3_000L) {
                    add(LyricLine(coveredUntil, ""))
                }
            }
        }
    }

    private fun collect(
        element: Element,
        parentStart: Long,
        parentEnd: Long,
        text: StringBuilder,
        spans: MutableList<LyricWordSpan>,
        depth: Int,
    ) {
        require(depth <= 48 && text.length <= 100_000 && spans.size <= 5000)
        val children = element.childNodes
        for (index in 0 until children.length) {
            val node = children.item(index)
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> text.append(whitespace.replace(node.nodeValue, " "))
                Node.ELEMENT_NODE -> {
                    val child = node as Element
                    val role = child.getAttributeNS("http://www.w3.org/ns/ttml#metadata", "role")
                    if (role in setOf("x-bg", "x-translation", "x-roman")) continue
                    if (child.localName == "br") { text.append(' '); continue }
                    require(child.localName == "span") { "Unsupported lyric markup" }
                    val begin = child.getAttribute("begin")
                    if (begin.isEmpty()) {
                        collect(child, parentStart, parentEnd, text, spans, depth + 1)
                    } else {
                        val start = time(begin, parentStart)
                        val end = ending(child, parentStart, start)
                        require(start >= parentStart && end > start && end <= parentEnd)
                        val first = text.length
                        val initialSpans = spans.size
                        collect(child, start, end, text, spans, depth + 1)
                        if (spans.size == initialSpans && text.length > first) {
                            spans += LyricWordSpan(start, first, text.length, end)
                        }
                    }
                }
            }
        }
    }

    private fun ending(element: Element, origin: Long, start: Long): Long {
        val end = element.getAttribute("end")
        return if (end.isNotEmpty()) time(end, origin)
        else (start + time(element.getAttribute("dur"), 0)).also { require(it <= MAX_TIME_MS) }
    }

    private fun time(raw: String, origin: Long): Long {
        val value = raw.trim()
        val milliseconds = if (clock.matches(value)) {
            val parts = value.split(':')
            require(parts.last().toDouble() < 60 && (parts.size < 3 || parts[1].toInt() < 60))
            parts.fold(0.0) { sum, part -> sum * 60 + part.toDouble() } * 1000
        } else {
            val match = requireNotNull(offset.matchEntire(value)) { "Unsupported TTML time" }
            val unit = match.groupValues[2]
            val factor = when (unit) { "ms" -> 1; "m" -> 60_000; "h" -> 3_600_000; else -> 1000 }
            match.groupValues[1].toDouble() * factor + if (unit.isEmpty()) 0 else origin
        }
        require(milliseconds.isFinite() && milliseconds in 0.0..MAX_TIME_MS.toDouble())
        return milliseconds.roundToLong()
    }
}
