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

    private fun normalize(value: String): String =
        DIACRITICS.replace(Normalizer.normalize(value.trim(), Normalizer.Form.NFD), "")
            .lowercase(Locale.ROOT)
}
