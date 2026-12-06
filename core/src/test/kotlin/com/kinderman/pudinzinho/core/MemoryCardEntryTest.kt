package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryCardEntryTest {
    @Test fun retainsExactExcerptAndPosition() {
        val entry = MemoryCardEntry(1, "Title", "Artist", "Album", "First\nSecond",
            "spotify:track:6iYCxsk2wgJhex5IUMyZE4", "memories/art/1.jpg", "#702219", 1234, 2000)
        assertEquals("First\nSecond", entry.excerpt)
        assertEquals(1234L, entry.startMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPositionOutsideTrack() {
        MemoryCardEntry(1, "Title", "Artist", "Album", "Line",
            "spotify:track:6iYCxsk2wgJhex5IUMyZE4", null, "#702219", 3000, 2000)
    }
}
