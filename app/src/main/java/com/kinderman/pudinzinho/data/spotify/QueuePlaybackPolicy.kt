package com.kinderman.pudinzinho.data.spotify

internal const val MAX_PLAYBACK_SEQUENCE = 100

/** A full observation window may hide more remote items after the desired queue ends. */
internal fun observedQueueMatches(desired: List<String>, observed: List<String?>?): Boolean =
    observed != null && observed.size < 20 && observed == desired

/** Match the live window without guessing between identical occurrences. */
internal fun managedCursor(songs: List<String>, current: String, next: List<String>): Int? =
    songs.indices.asSequence().filter { i ->
        songs[i] == current && songs.size - i - 1 >= next.size &&
            (next.size >= 20 || songs.size - i - 1 == next.size) &&
            next.indices.all { songs[i + 1 + it] == next[it] }
    }.take(2).singleOrNull()

/** Spotify's insertion index refers to the list before the move. */
internal fun singleMove(before: List<String>, after: List<String>): Pair<Int, Int>? {
    if (before.size != after.size) return null
    val first = before.indices.firstOrNull { before[it] != after[it] } ?: return null
    val last = before.indices.last { before[it] != after[it] }
    for ((from, to) in listOf(first to last, last to first)) {
        val moved = before.toMutableList().apply { add(to, removeAt(from)) }
        if (moved == after) return from to if (from < to) to + 1 else to
    }
    return null
}

/** A URI deletion must not also remove a retained occurrence. */
internal fun removableUris(before: List<String>, after: List<String>): List<String>? {
    if (after.size >= before.size) return null
    val retained = after.toSet()
    val removed = before.filterNot { it in retained }.distinct()
    return removed.takeIf { it.size in 1..100 && before.filter { uri -> uri in retained } == after }
}

internal fun insertedUris(before: List<String>, after: List<String>): Pair<Int, List<String>>? {
    val count = after.size - before.size
    if (count !in 1..100) return null
    val offset = before.indices.firstOrNull { before[it] != after[it] } ?: before.size
    if (before.drop(offset) != after.drop(offset + count)) return null
    return offset to after.subList(offset, offset + count)
}
