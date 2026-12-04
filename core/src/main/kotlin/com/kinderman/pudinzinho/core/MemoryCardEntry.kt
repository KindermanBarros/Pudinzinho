package com.kinderman.pudinzinho.core

/** An original memory with a verified recording and excerpt start, in milliseconds. */
data class MemoryCardEntry(
    val id: Int,
    val title: String,
    val artist: String,
    val album: String,
    val excerpt: String,
    val trackUri: String,
    val imageUrl: String?,
    val accentHex: String,
    val startMs: Long,
    val durationMs: Long,
) {
    init {
        require(id in 1..60)
        require(title.isNotBlank() && artist.isNotBlank() && excerpt.isNotBlank())
        require(trackUri.matches(Regex("spotify:track:[A-Za-z0-9]{22}")))
        require(accentHex.matches(Regex("#[A-Fa-f0-9]{6}")))
        require(durationMs > 0 && startMs in 0 until durationMs)
    }
}
