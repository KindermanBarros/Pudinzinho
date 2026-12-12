package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryFilterTest {
    private data class Song(val title: String, val artist: String, val album: String, val durationMs: Long)

    private val songs = listOf(
        Song("Último Romance", "Los Hermanos", "Ventura", 265_000),
        Song("Ainda Bem", "Marisa Monte", "O Que Você Quer Saber", 215_000),
        Song("De Janeiro a Janeiro", "Nando Reis", "Drês", 192_000),
    )

    @Test
    fun blankQueryAndOriginalSortPreservesSourceOrderWithoutMutation() {
        val snapshot = songs.toList()
        val result = LibraryFilter.apply(
            items = songs,
            query = "   ",
            sort = LibrarySort.ORIGINAL,
            title = { it.title },
            artist = { it.artist },
            album = { it.album },
            durationMs = { it.durationMs },
        )
        assertEquals(snapshot, result)
        assertEquals(snapshot, songs)
    }

    @Test
    fun sortOrdersByTitleArtistOrDurationWithoutMutatingSource() {
        val byTitle = LibraryFilter.apply(
            songs, "", LibrarySort.TITLE, { it.title }, { it.artist }, { it.album }, { it.durationMs },
        )
        assertEquals(listOf("Ainda Bem", "De Janeiro a Janeiro", "Último Romance"), byTitle.map { it.title })

        val byArtist = LibraryFilter.apply(
            songs, "", LibrarySort.ARTIST, { it.title }, { it.artist }, { it.album }, { it.durationMs },
        )
        assertEquals(listOf("Los Hermanos", "Marisa Monte", "Nando Reis"), byArtist.map { it.artist })

        val byDuration = LibraryFilter.apply(
            songs, "", LibrarySort.DURATION, { it.title }, { it.artist }, { it.album }, { it.durationMs },
        )
        assertEquals(listOf(192_000L, 215_000L, 265_000L), byDuration.map { it.durationMs })
    }

    @Test
    fun queryMatchesTitleArtistOrAlbumIgnoringCaseAndAccents() {
        val byTitle = LibraryFilter.apply(
            songs, "ultimo", LibrarySort.ORIGINAL, { it.title }, { it.artist }, { it.album }, { it.durationMs },
        )
        assertEquals(listOf("Último Romance"), byTitle.map { it.title })

        val byAlbum = LibraryFilter.apply(
            songs, "dres", LibrarySort.ORIGINAL, { it.title }, { it.artist }, { it.album }, { it.durationMs },
        )
        assertEquals(listOf("De Janeiro a Janeiro"), byAlbum.map { it.title })

        val byArtist = LibraryFilter.apply(
            songs, "MARISA", LibrarySort.ORIGINAL, { it.title }, { it.artist }, { it.album }, { it.durationMs },
        )
        assertEquals(listOf("Ainda Bem"), byArtist.map { it.title })
    }
}
