package com.kinderman.pudinzinho.core

import java.util.Locale

data class BookSentence(val globalIndex: Int, val text: String)
data class BookParagraph(val index: Int, val sentences: List<BookSentence>)
data class BookChapter(val index: Int, val title: String, val paragraphs: List<BookParagraph>)

/** Segments plain text or Markdown headings without changing the text of each sentence. */
object BookSegmenter {
    private val heading = Regex("^#{1,6}\\s+(.+)$")
    private val abbreviations = setOf("dr", "dra", "sr", "sra", "mr", "mrs", "ms", "prof", "etc", "cap", "vol", "pág", "st")
    private val ptStopwords = setOf("não", "que", "para", "com", "uma", "você", "está", "nosso", "nossa", "como", "mais", "também", "coração", "então", "através")
    private val enStopwords = setOf("the", "and", "that", "with", "for", "from", "there", "this", "have", "your", "their", "would", "through", "heart")

    /** Heuristic offline PT-BR vs EN detection for automatic TTS voice selection. */
    fun detectLanguage(text: String): String {
        val sample = text.take(4000).lowercase(Locale.ROOT)
        var ptScore = sample.count { it in "ãõçáéíóúâêôà" } * 2
        var enScore = 0
        Regex("[\\p{L}']+").findAll(sample).forEach { match ->
            val word = match.value
            if (word in ptStopwords) ptScore += 3
            if (word in enStopwords) enScore += 3
        }
        return if (ptScore >= enScore && ptScore > 0) "pt-br" else if (enScore > 0) "en-us" else "pt-br"
    }

    fun segment(text: String): List<BookChapter> {
        val chapters = mutableListOf<BookChapter>()
        val paragraphs = mutableListOf<BookParagraph>()
        val paragraph = StringBuilder()
        var title = ""
        var sentenceIndex = 0
        fun flushParagraph() {
            if (paragraph.isNotBlank()) {
                val sentences = splitSentences(paragraph.toString().trim()).map {
                    BookSentence(sentenceIndex++, it)
                }
                paragraphs += BookParagraph(paragraphs.size, sentences)
                paragraph.clear()
            }
        }
        fun flushChapter() {
            flushParagraph()
            if (paragraphs.isNotEmpty()) {
                chapters += BookChapter(chapters.size, title, paragraphs.toList())
                paragraphs.clear()
            }
        }
        for (line in text.replace("\r\n", "\n").replace('\r', '\n').lineSequence()) {
            val match = heading.matchEntire(line.trim())
            when {
                match != null -> { flushChapter(); title = match.groupValues[1].trim() }
                line.isBlank() -> flushParagraph()
                else -> {
                    if (paragraph.isNotEmpty()) paragraph.append(' ')
                    paragraph.append(line.trim())
                }
            }
        }
        flushChapter()
        return chapters
    }

    private fun splitSentences(text: String): List<String> {
        val result = mutableListOf<String>()
        var start = 0
        var cursor = 0
        while (cursor < text.length) {
            val mark = text[cursor]
            if (mark !in ".!?…") { cursor++; continue }
            val token = text.substring(start, cursor).takeLastWhile { it.isLetter() }
            if (mark == '.' && (token.lowercase(java.util.Locale.ROOT) in abbreviations ||
                    (cursor > 0 && text[cursor - 1].isDigit() &&
                        text.getOrNull(cursor + 1)?.isDigit() == true))) {
                cursor++
                continue
            }
            var end = cursor + 1
            while (end < text.length && text[end] in ".!?…\"'”’»") end++
            if (end == text.length || text[end].isWhitespace()) {
                result += text.substring(start, end).trim()
                while (end < text.length && text[end].isWhitespace()) end++
                start = end
            }
            cursor = end
        }
        if (start < text.length) result += text.substring(start).trim()
        return result
    }
}
