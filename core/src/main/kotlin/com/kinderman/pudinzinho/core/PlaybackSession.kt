package com.kinderman.pudinzinho.core

import kotlin.random.Random

/** A unique occurrence, even when the same provider URI appears more than once. */
data class QueueEntry(
    val id: String,
    val uri: String,
    val source: String? = null,
    val priority: Boolean = false,
) {
    init {
        require(id.isNotBlank() && id.length <= 128)
        require(uri.isNotBlank() && uri.length <= 256)
        require(source == null || source.length <= 256)
    }
}

/**
 * Local playback intention; confirmation is separate from edits and playback checkpoints.
 * Position is milliseconds. Acknowledgments apply only to the revision currently in flight.
 */
data class PlaybackSession(
    val entries: List<QueueEntry> = emptyList(),
    val currentId: String? = null,
    val originalOrder: List<String> = entries.map { it.id },
    val revision: Long = 0,
    val confirmedRevision: Long? = null,
    val applyingRevision: Long? = null,
    val positionMs: Long = 0,
    val paused: Boolean = true,
    val error: String? = null,
    val conflict: Boolean = false,
    val undoEntries: List<QueueEntry>? = null,
    val source: String? = null,
    val contextUri: String? = null,
) {
    init {
        require(entries.size <= MAX_ENTRIES)
        require(entries.map { it.id }.toSet().size == entries.size)
        require(currentId == null || entries.any { it.id == currentId })
        require(originalOrder.size <= MAX_ENTRIES && originalOrder.toSet().size == originalOrder.size)
        val originalIds = originalOrder.toSet()
        require(entries.all { it.id in originalIds })
        require(revision >= 0 && positionMs >= 0)
        require(confirmedRevision == null || confirmedRevision in 0..revision)
        require(applyingRevision == null || applyingRevision in 0..revision)
        require(source == null || source.length <= 256)
        require(contextUri == null || contextUri.length <= 256)
        require(undoEntries == null || (undoEntries.size <= MAX_ENTRIES &&
            undoEntries.map { it.id }.toSet().size == undoEntries.size &&
            (currentId == null || undoEntries.any { it.id == currentId })))
    }

    private val currentIndex get() = entries.indexOfFirst { it.id == currentId }
    val current get() = entries.getOrNull(currentIndex)
    val played get() = entries.take(currentIndex.coerceAtLeast(0))
    val upcoming get() = entries.drop(currentIndex + 1)
    val hasPendingChanges get() = confirmedRevision != revision

    fun append(entry: QueueEntry, playNext: Boolean = false): PlaybackSession {
        require(entries.size < MAX_ENTRIES && entries.none { it.id == entry.id })
        val item = entry.copy(priority = playNext)
        val insertAt = if (playNext) {
            currentIndex + 1 + upcoming.takeWhile { it.priority }.size
        } else entries.size
        val next = entries.toMutableList().apply { add(insertAt, item) }
        val retainedIds = entries.map { it.id }.toSet()
        return edited(next, originalOrder.filter { it in retainedIds } + entry.id)
    }

    /** Only upcoming entries can be moved; priority and regular sections stay distinct. */
    fun move(id: String, delta: Int): PlaybackSession {
        if (delta != -1 && delta != 1) return this
        val index = entries.indexOfFirst { it.id == id }
        val target = index + delta
        if (index <= currentIndex || index !in entries.indices ||
            target <= currentIndex || target !in entries.indices ||
            entries[index].priority != entries[target].priority
        ) return this
        return edited(entries.toMutableList().apply { add(target, removeAt(index)) })
    }

    fun remove(id: String): PlaybackSession = removeAll(setOf(id))

    fun removeAll(ids: Set<String>): PlaybackSession = edited(
        entries.filterIndexed { index, entry -> index <= currentIndex || entry.id !in ids },
    )

    fun clearUpcoming(): PlaybackSession = edited(entries.take(currentIndex + 1))

    fun shuffle(random: Random = Random.Default): PlaybackSession = edited(
        entries.take(currentIndex + 1) + upcoming.filter { it.priority } +
            upcoming.filterNot { it.priority }.shuffled(random),
    )

    fun restoreOriginalOrder(): PlaybackSession {
        val order = originalOrder.withIndex().associate { it.value to it.index }
        return edited(entries.take(currentIndex + 1) +
            upcoming.sortedWith(compareBy<QueueEntry> { !it.priority }.thenBy { order[it.id] }))
    }

    fun undo(): PlaybackSession {
        val previous = undoEntries ?: return this
        return edited(previous).copy(undoEntries = null)
    }

    /** A deliberate user jump places skipped occurrences in history and marks pending sync. */
    fun jumpTo(id: String): PlaybackSession {
        if (id == currentId || entries.none { it.id == id }) return this
        return copy(
            currentId = id,
            positionMs = 0,
            revision = Math.addExact(revision, 1),
            undoEntries = null,
            error = null,
        )
    }

    /** Natural progression observed from the player without triggering a remote rebuild. */
    fun advanceTo(id: String): PlaybackSession {
        if (id == currentId || entries.none { it.id == id }) return this
        return copy(currentId = id, positionMs = 0, undoEntries = null)
    }

    /** Extend a confirmed, partially loaded collection without changing its occurrence IDs. */
    fun extendObservedCollection(prefix: List<String>, tail: List<QueueEntry>): PlaybackSession {
        if (hasPendingChanges || entries.map { it.uri } != prefix || tail.isEmpty()) return this
        val appended = tail.take(MAX_ENTRIES - entries.size)
        return copy(entries = entries + appended, originalOrder = originalOrder + appended.map { it.id })
    }

    /** Match an observed track against current, next, previous, or a short forward skip window. */
    fun reconcileObservedTrack(trackUri: String): PlaybackSession? {
        if (current?.uri == trackUri) return this
        upcoming.firstOrNull()?.takeIf { it.uri == trackUri }?.let { return advanceTo(it.id) }
        played.lastOrNull()?.takeIf { it.uri == trackUri }?.let { return advanceTo(it.id) }
        upcoming.take(5).firstOrNull { it.uri == trackUri }?.let { return advanceTo(it.id) }
        return null
    }

    fun checkpoint(positionMs: Long, paused: Boolean): PlaybackSession {
        require(positionMs >= 0)
        return copy(positionMs = positionMs, paused = paused)
    }

    fun beginApply(): PlaybackSession =
        if (conflict || applyingRevision != null || !hasPendingChanges) this
        else copy(applyingRevision = revision, error = null)

    fun acknowledge(sentRevision: Long): PlaybackSession =
        if (applyingRevision != sentRevision) this
        else copy(confirmedRevision = sentRevision, applyingRevision = null, error = null)

    fun failApply(sentRevision: Long, message: String): PlaybackSession =
        if (applyingRevision != sentRevision) this
        else copy(applyingRevision = null, error = message)

    /** Preserve local intent and stop applying when a different remote context is observed. */
    fun externalChange(): PlaybackSession = copy(conflict = true, applyingRevision = null)

    private fun edited(
        next: List<QueueEntry>,
        order: List<String> = originalOrder,
    ): PlaybackSession {
        if (next == entries) return this
        return copy(entries = next, originalOrder = order, revision = Math.addExact(revision, 1),
            undoEntries = entries, error = null)
    }

    companion object {
        const val MAX_ENTRIES = 10_000
    }
}
