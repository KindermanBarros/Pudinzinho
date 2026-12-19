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

/** Single-metric comparison between the signed-in user and their partner for the active 7-day window. */
data class RecapMetricDelta(
    val self: Long,
    val peer: Long?,
    val percentDelta: Int?,
    val sharePercent: Int?,
) {
    companion object {
        fun of(self: Long, peer: Long?): RecapMetricDelta {
            val safeSelf = self.coerceAtLeast(0)
            val safePeer = peer?.coerceAtLeast(0)
            val percentDelta = if (safePeer != null && safePeer > 0) {
                kotlin.math.round(((safeSelf - safePeer).toDouble() / safePeer) * 100.0).toInt()
            } else null
            val sharePercent = if (safePeer != null && safeSelf + safePeer > 0) {
                kotlin.math.round((safeSelf.toDouble() / (safeSelf + safePeer)) * 100.0).toInt()
            } else null
            return RecapMetricDelta(safeSelf, safePeer, percentDelta, sharePercent)
        }
    }
}

/** Side-by-side summary of observed seven-day listening metrics without exposing peer rankings on Home. */
data class WeeklyRecapComparison(
    val minutes: RecapMetricDelta,
    val plays: RecapMetricDelta,
    val uniqueTracks: RecapMetricDelta,
    val uniqueArtists: RecapMetricDelta,
    val uniqueAlbums: RecapMetricDelta,
    val activeDays: RecapMetricDelta,
    val peakHour: Int,
    val combinedMinutes: Long,
    val hasPeerData: Boolean,
) {
    companion object {
        fun between(self: WeeklyRecap?, peer: WeeklyRecap?): WeeklyRecapComparison {
            val selfMinutes = (self?.observedListeningMs ?: 0L).coerceAtLeast(0L) / 60_000L
            val peerHasData = peer != null && peer.playCount > 0
            val peerMinutes = if (peerHasData) peer.observedListeningMs.coerceAtLeast(0L) / 60_000L else null
            val selfDays = (self?.dailyPlays?.count { it > 0 } ?: 0).toLong()
            val peerDays = if (peerHasData) peer.dailyPlays.count { it > 0 }.toLong() else null
            val peakHour = self?.hourlyPlays?.indices?.maxByOrNull { self.hourlyPlays[it] } ?: 0
            return WeeklyRecapComparison(
                minutes = RecapMetricDelta.of(selfMinutes, peerMinutes),
                plays = RecapMetricDelta.of((self?.playCount ?: 0).toLong(), if (peerHasData) peer.playCount.toLong() else null),
                uniqueTracks = RecapMetricDelta.of((self?.uniqueTracks ?: 0).toLong(), if (peerHasData) peer.uniqueTracks.toLong() else null),
                uniqueArtists = RecapMetricDelta.of((self?.uniqueArtists ?: 0).toLong(), if (peerHasData) peer.uniqueArtists.toLong() else null),
                uniqueAlbums = RecapMetricDelta.of((self?.uniqueAlbums ?: 0).toLong(), if (peerHasData) peer.uniqueAlbums.toLong() else null),
                activeDays = RecapMetricDelta.of(selfDays, peerDays),
                peakHour = peakHour,
                combinedMinutes = selfMinutes + (peerMinutes ?: 0L),
                hasPeerData = peerHasData,
            )
        }
    }
}
