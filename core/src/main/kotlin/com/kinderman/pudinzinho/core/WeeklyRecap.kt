package com.kinderman.pudinzinho.core

data class ListeningPlay(
    val trackUri: String,
    val title: String,
    val artists: List<String>,
    val playedAtMs: Long,
    val durationMs: Long,
    val album: String = "",
    val listenedMs: Long? = null,
    val observedUntilMs: Long? = null,
    val imageUrl: String? = null,
)

data class ListeningRank(val name: String, val plays: Int)

data class LastPlayedTrack(
    val trackUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val observedAtMs: Long,
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val playing: Boolean = false,
    val updatedAtMs: Long = 0,
)

/** Rolling seven-day stats from observed Spotify history; duration is an estimate, not measured time. */
data class WeeklyRecap(
    val playCount: Int,
    val uniqueTracks: Int,
    val estimatedMinutes: Long,
    val tracks: List<ListeningRank>,
    val artists: List<ListeningRank>,
    val earliestPlayMs: Long?,
    val uniqueArtists: Int = 0,
    val uniqueAlbums: Int = 0,
    val albums: List<ListeningRank> = emptyList(),
    val observedListeningMs: Long = 0,
    val dailyPlays: List<Int> = List(7) { 0 },
    val hourlyPlays: List<Int> = List(24) { 0 },
) {
    companion object {
        const val WINDOW_MS = 7 * 86_400_000L

        fun from(history: List<ListeningPlay>, nowMs: Long): WeeklyRecap {
            val plays = history.filter { it.playedAtMs in (nowMs - WINDOW_MS)..nowMs }
                .distinctBy { it.trackUri to it.playedAtMs }
            fun ranked(names: List<String>) = names.groupingBy { it }.eachCount()
                .map { ListeningRank(it.key, it.value) }
                .sortedWith(compareByDescending<ListeningRank> { it.plays }.thenBy { it.name })
                .take(5)
            val tracks = plays.groupBy { it.trackUri }.values
                .map { ListeningRank(it.first().title, it.size) }
                .sortedWith(compareByDescending<ListeningRank> { it.plays }.thenBy { it.name }).take(5)
            val zone = java.time.ZoneId.systemDefault()
            val today = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
            val dates = plays.map { java.time.Instant.ofEpochMilli(it.playedAtMs).atZone(zone) }
            val artistNames = plays.flatMap { it.artists.distinct() }
            val albumNames = plays.map { it.album }.filter(String::isNotBlank)
            return WeeklyRecap(plays.size, plays.distinctBy { it.trackUri }.size,
                plays.sumOf { (it.listenedMs ?: it.durationMs).coerceAtLeast(0) } / 60_000,
                tracks, ranked(artistNames), plays.minOfOrNull { it.playedAtMs },
                artistNames.distinct().size, albumNames.distinct().size, ranked(albumNames),
                plays.sumOf { it.listenedMs?.coerceAtLeast(0) ?: 0 },
                List(7) { index -> dates.count { it.toLocalDate() == today.minusDays(6L - index) } },
                List(24) { hour -> dates.count { it.hour == hour } })
        }
    }
}
