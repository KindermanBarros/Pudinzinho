package com.kinderman.pudinzinho.core

import java.util.Locale
import kotlin.math.abs

data class SharedListeningRank(
    val name: String,
    val mine: Int,
    val theirs: Int,
    val trackUri: String? = null,
)

/** Presentation-only union of histories belonging to the same verified owner. */
object ListeningInsights {
    private fun recent(history: List<ListeningPlay>, nowMs: Long) = history
        .filter { it.playedAtMs in (nowMs - WeeklyRecap.WINDOW_MS)..nowMs }
        .groupBy { it.trackUri to it.playedAtMs }.values
        .map { copies -> copies.maxBy { it.listenedMs ?: -1 } }

    /** Matches a bounded recording interval; separate replays retain their Spotify timestamps. */
    fun merge(local: List<ListeningPlay>, spotify: List<ListeningPlay>, nowMs: Long): List<ListeningPlay> {
        val web = recent(spotify, nowMs).sortedBy { it.playedAtMs }
        val candidates = web.indices.groupBy { web[it].trackUri }
        val matched = mutableMapOf<Int, MutableList<ListeningPlay>>()
        val unmatched = mutableListOf<ListeningPlay>()
        for (observed in recent(local, nowMs)) {
            val index = candidates[observed.trackUri].orEmpty().filter { index ->
                val imported = web[index]
                observed.playedAtMs >= imported.playedAtMs - 15_000 &&
                    observed.playedAtMs < imported.playedAtMs +
                    maxOf(imported.durationMs, observed.durationMs, 1)
            }.minByOrNull { abs(web[it].playedAtMs - observed.playedAtMs) }
            if (index == null) unmatched += observed
            else matched.getOrPut(index) { mutableListOf() } += observed
        }
        return (web.mapIndexed { index, imported ->
            val observations = matched[index].orEmpty()
            if (observations.isEmpty()) imported else {
                val duration = maxOf(imported.durationMs, observations.maxOf { it.durationMs })
                val measured = measuredTime(observations)
                imported.copy(
                    listenedMs = if (duration > 0) measured.coerceAtMost(duration) else measured,
                    observedUntilMs = observations.mapNotNull { it.observedUntilMs }.maxOrNull(),
                    album = imported.album.ifBlank { observations.first().album },
                    imageUrl = imported.imageUrl ?: observations.firstNotNullOfOrNull { it.imageUrl },
                )
            }
        } + unmatched).sortedBy { it.playedAtMs }
    }

    /** ponytail: overlapping observations retain the longest measured segment to avoid double credit. */
    private fun measuredTime(observations: List<ListeningPlay>): Long {
        var total = 0L
        var end = Long.MIN_VALUE
        var longest = 0L
        for (play in observations.sortedBy { it.playedAtMs }) {
            val measured = play.listenedMs?.coerceAtLeast(0) ?: 0
            if (play.playedAtMs >= end) {
                total += longest
                longest = measured
            } else longest = maxOf(longest, measured)
            end = maxOf(end, play.observedUntilMs ?: (play.playedAtMs + measured))
        }
        return total + longest
    }

    fun sharedTracks(mine: List<ListeningPlay>, theirs: List<ListeningPlay>, nowMs: Long): List<SharedListeningRank> {
        val a = recent(mine, nowMs).groupBy { it.trackUri }
        val b = recent(theirs, nowMs).groupBy { it.trackUri }
        return (a.keys intersect b.keys).map { uri ->
            SharedListeningRank(a.getValue(uri).last().title, a.getValue(uri).size,
                b.getValue(uri).size, uri)
        }.sortedWith(compareByDescending<SharedListeningRank> { it.mine + it.theirs }.thenBy { it.name })
    }

    fun sharedArtists(mine: List<ListeningPlay>, theirs: List<ListeningPlay>, nowMs: Long): List<SharedListeningRank> {
        fun artists(history: List<ListeningPlay>) = recent(history, nowMs)
            .flatMap { it.artists.distinctBy { name -> name.trim().lowercase(Locale.ROOT) } }
            .filter(String::isNotBlank).groupBy { it.trim().lowercase(Locale.ROOT) }
        val a = artists(mine)
        val b = artists(theirs)
        return (a.keys intersect b.keys).map { key ->
            SharedListeningRank(a.getValue(key).first(), a.getValue(key).size, b.getValue(key).size)
        }.sortedWith(compareByDescending<SharedListeningRank> { it.mine + it.theirs }.thenBy { it.name })
    }
}
