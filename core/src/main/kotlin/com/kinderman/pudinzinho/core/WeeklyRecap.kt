package com.kinderman.pudinzinho.core

data class ListeningPlay(
    val trackUri: String,
    val title: String,
    val artists: List<String>,
    val playedAtMs: Long,
    val durationMs: Long,
)

data class ListeningRank(val name: String, val plays: Int)

data class LastPlayedTrack(
    val trackUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val observedAtMs: Long,
)

/** Rolling seven-day stats from observed Spotify history; duration is an estimate, not measured time. */
data class WeeklyRecap(
    val playCount: Int,
    val uniqueTracks: Int,
    val estimatedMinutes: Long,
    val tracks: List<ListeningRank>,
    val artists: List<ListeningRank>,
    val earliestPlayMs: Long?,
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
            return WeeklyRecap(plays.size, plays.distinctBy { it.trackUri }.size,
                plays.sumOf { it.durationMs.coerceAtLeast(0) } / 60_000,
                tracks, ranked(plays.flatMap { it.artists.distinct() }), plays.minOfOrNull { it.playedAtMs })
        }
    }
}
