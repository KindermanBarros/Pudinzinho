package com.kinderman.pudinzinho.ui.state

import com.kinderman.pudinzinho.data.spotify.MusicTrack

/** Pure operations for the editable playback sequence. */
object QueueDraft {
    const val MAX_SIZE = 100

    fun add(current: List<MusicTrack>, track: MusicTrack): List<MusicTrack>? =
        if (current.size >= MAX_SIZE) null else current + track

    fun move(current: List<MusicTrack>, index: Int, delta: Int): List<MusicTrack> {
        val target = index + delta
        if (index !in current.indices || target !in current.indices) return current
        return current.toMutableList().apply { add(target, removeAt(index)) }
    }

    fun remove(current: List<MusicTrack>, index: Int): List<MusicTrack> {
        if (index !in current.indices) return current
        return current.toMutableList().apply { removeAt(index) }
    }
}
