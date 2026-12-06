package com.kinderman.pudinzinho.core

/** A reviewed LRCLIB revision; blank timestamped rows intentionally represent musical gaps. */
data class LyricsContribution(val plain: String = "", val synced: String = "") {
    enum class Problem { Empty, TooLong, InvalidTiming }

    val document: LyricsDocument
        get() = LyricsDocument("LRCLIB", plainLyrics, LrcParser.parse(synced))
    val plainLyrics: String
        get() = plain.trim().ifBlank { LrcParser.parse(synced).joinToString("\n") { it.text } }

    fun problem(durationMs: Long): Problem? {
        if (plain.length > 50_000 || synced.length > 50_000) return Problem.TooLong
        if (plainLyrics.isBlank()) return Problem.Empty
        if (synced.isBlank()) return null
        val rows = synced.lineSequence().filter { it.isNotBlank() }.toList()
        val lines = rows.map { LrcParser.parse(it) }
        if (lines.any { it.size != 1 } || rows.any { !it.startsWith("[") }) {
            return Problem.InvalidTiming
        }
        val times = lines.map { it.single().startMs }
        if (durationMs <= 0 || times.any { it >= durationMs } ||
            times.zipWithNext().any { (a, b) -> b <= a }) return Problem.InvalidTiming
        return null
    }
}
