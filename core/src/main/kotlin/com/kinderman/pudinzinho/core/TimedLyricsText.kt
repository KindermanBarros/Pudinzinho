package com.kinderman.pudinzinho.core

/** Stable character ranges let duplicate verses highlight independently without rebuilding per tick. */
data class TimedLyricsText(val text: String, val ranges: List<IntRange?>) {
    companion object {
        fun from(lines: List<LyricLine>, maxChars: Int = 100_000): TimedLyricsText {
            require(maxChars > 0)
            val text = StringBuilder()
            val ranges = lines.mapIndexed { index, line ->
                if (index > 0 && text.length < maxChars) {
                    text.append("\n\n".take(maxChars - text.length))
                }
                val start = text.length
                text.append(line.text.ifBlank { "♪" }.take(maxChars - text.length))
                if (start < text.length) start until text.length else null
            }
            return TimedLyricsText(text.toString(), ranges)
        }
    }
}
