package com.kinderman.pudinzinho.core

data class ListeningObservation(
    val track: ListeningPlay?,
    val positionMs: Long,
    val playing: Boolean,
    val connected: Boolean,
    val elapsedMs: Long,
    val wallTimeMs: Long,
)

/** Conservative observed time: no credit for unobserved gaps, seeks, pauses or disconnected playback. */
class SdkListeningTracker {
    private var previous: ListeningObservation? = null
    private var active: ListeningPlay? = null

    fun reset() { previous = null; active = null }

    fun restore(play: ListeningPlay?) { reset(); active = play }

    fun observe(current: ListeningObservation): ListeningPlay? {
        if (previous?.let { current.elapsedMs < it.elapsedMs } == true) return active
        val track = current.track
        if (!current.connected || track == null ||
            !track.trackUri.matches(Regex("spotify:track:[A-Za-z0-9]{22}"))
        ) {
            previous = null
            return active
        }
        val before = previous
        if (before == null && active?.observedUntilMs?.let { current.wallTimeMs - it > 30_000 } == true) active = null
        val elapsed = before?.let { current.elapsedMs - it.elapsedMs } ?: 0L
        val same = active?.trackUri == track.trackUri
        val naturalRepeat = same && before?.playing == true && current.playing &&
            elapsed in 1..15_000 && track.durationMs > 0 && before.positionMs + elapsed >= track.durationMs &&
            current.positionMs <= elapsed &&
            kotlin.math.abs(before.positionMs + elapsed - track.durationMs - current.positionMs) <= 1500
        if (!same || naturalRepeat) active = null
        if (active == null && current.playing) {
            active = track.copy(playedAtMs = current.wallTimeMs, listenedMs = 0,
                observedUntilMs = current.wallTimeMs)
        } else if (active != null && before != null && before.playing && same && elapsed in 1..15_000) {
            val advanced = current.positionMs - before.positionMs
            if (advanced in 1..(elapsed + 1500)) {
                active = active?.let { it.copy(listenedMs = (it.listenedMs ?: 0) + minOf(elapsed, advanced)) }
            }
        }
        previous = current
        if (current.playing || before?.playing == true) active = active?.copy(observedUntilMs = current.wallTimeMs)
        return active
    }
}
