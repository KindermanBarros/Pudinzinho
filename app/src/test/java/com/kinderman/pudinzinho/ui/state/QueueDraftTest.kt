package com.kinderman.pudinzinho.ui.state

import com.kinderman.pudinzinho.data.spotify.MusicTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueDraftTest {
    private fun track(id: Int) = MusicTrack("spotify:track:${id.toString().padStart(22, '0')}", "Track $id", "Artist", "Album", 1000)

    @Test
    fun addRespectsMaxSize() {
        val full = (1..QueueDraft.MAX_SIZE).map { track(it) }
        assertNull(QueueDraft.add(full, track(999)))
        assertEquals(2, QueueDraft.add(listOf(track(1)), track(2))?.size)
    }

    @Test
    fun moveAndRemoveHandleBoundsSafely() {
        val list = listOf(track(1), track(2), track(3))
        assertEquals(listOf(track(2), track(1), track(3)), QueueDraft.move(list, 0, 1))
        assertEquals(list, QueueDraft.move(list, 0, -1))
        assertEquals(listOf(track(1), track(3)), QueueDraft.remove(list, 1))
        assertEquals(list, QueueDraft.remove(list, 5))
    }
}
