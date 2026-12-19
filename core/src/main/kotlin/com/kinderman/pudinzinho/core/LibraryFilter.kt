package com.kinderman.pudinzinho.core

import java.text.Normalizer
import java.util.Locale

enum class LibrarySort {
    ORIGINAL,
    TITLE,
    ARTIST,
    DURATION,
}

/** Pure local filtering and sorting so displayed views never mutate source collections. */
object LibraryFilter {
    private val DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun <T> apply(
        items: List<T>,
        query: String,
        sort: LibrarySort,
        title: (T) -> String,
        artist: (T) -> String,
        album: (T) -> String,
        durationMs: (T) -> Long,
    ): List<T> {
        val needle = normalize(query)
        val filtered = if (needle.isEmpty()) items else items.filter { item ->
            normalize(title(item)).contains(needle) ||
                normalize(artist(item)).contains(needle) ||
                normalize(album(item)).contains(needle)
        }
        return when (sort) {
            LibrarySort.ORIGINAL -> filtered
            LibrarySort.TITLE -> filtered.sortedBy { normalize(title(it)) }
            LibrarySort.ARTIST -> filtered.sortedWith(
                compareBy<T> { normalize(artist(it)) }.thenBy { normalize(title(it)) },
            )
            LibrarySort.DURATION -> filtered.sortedBy(durationMs)
        }
    }

    fun updateRecentQueries(current: List<String>, query: String, maxSize: Int = 8): List<String> {
        val trimmed = query.trim()
        if (trimmed.isBlank() || maxSize <= 0) return current.take(maxSize.coerceAtLeast(0))
        val needle = normalize(trimmed)
        return (listOf(trimmed) + current.filterNot { normalize(it) == needle }).take(maxSize)
    }

    fun isTechnicalPlaylist(name: String): Boolean {
        val normalized = normalize(name)
        return normalized == "pudinzinho — fila" ||
            normalized == "pudinzinho - fila" ||
            normalized == "pudinzinho — creditos finais" ||
            normalized == "pudinzinho - creditos finais"
    }

    fun togglePinned(pinned: Set<String>, id: String): Set<String> =
        if (id in pinned) pinned - id else pinned + id

    fun <T> sortWithPinned(items: List<T>, pinned: Set<String>, id: (T) -> String): List<T> {
        if (pinned.isEmpty()) return items
        val (first, rest) = items.partition { id(it) in pinned }
        return first + rest
    }

    private fun normalize(value: String): String =
        DIACRITICS.replace(Normalizer.normalize(value.trim(), Normalizer.Form.NFD), "")
            .lowercase(Locale.ROOT)
}
