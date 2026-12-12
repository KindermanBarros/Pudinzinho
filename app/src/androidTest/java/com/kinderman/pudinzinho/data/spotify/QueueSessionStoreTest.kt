package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.PlaybackSession
import com.kinderman.pudinzinho.core.QueueEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueSessionStoreTest {
    private val uri = "spotify:track:" + "a".repeat(22)
    private val track = MusicTrack(uri, "Long title", "Artist", "Album", 200_000)

    @Test
    fun roundTripPreservesOccurrencesAndPendingEditsButNotAnInFlightRequest() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("queue_store_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = QueueSessionStore(prefs)
        val session = PlaybackSession(
            entries = listOf(QueueEntry("first", uri), QueueEntry("repeat", uri)),
            currentId = "first",
            source = "Curtidas",
            contextUri = "spotify:playlist:" + "b".repeat(22),
        ).checkpoint(12_000, true).beginApply()
        assertTrue(store.save("owner", SavedQueue(session, mapOf(uri to track))))
        val restored = requireNotNull(store.read("owner"))
        assertEquals(session.entries, restored.session.entries)
        assertEquals("Curtidas", restored.session.source)
        assertEquals("spotify:playlist:" + "b".repeat(22), restored.session.contextUri)
        assertEquals(12_000L, restored.session.positionMs)
        assertNull(restored.session.applyingRevision)
        assertNull(restored.session.confirmedRevision)
        assertEquals(track, restored.tracks[uri])
        assertNull(store.read("other"))
    }

    @Test
    fun managedPlaylistIdIsAccountScopedAndValidated() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("queue_managed_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = QueueSessionStore(prefs)
        val playlistId = "p".repeat(22)
        assertNull(store.managedPlaylistId("owner"))
        assertTrue(store.saveManagedPlaylistId("owner", playlistId))
        assertEquals(playlistId, store.managedPlaylistId("owner"))
        assertNull(store.managedPlaylistId("other"))
        assertTrue(runCatching { store.saveManagedPlaylistId("owner", "bad id") }.isFailure)
        assertTrue(store.saveManagedPlaylistId("owner", null))
        assertNull(store.managedPlaylistId("owner"))
    }

    @Test
    fun invalidPayloadIsRejectedWithoutDeletingIt() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("queue_store_bad_test", Context.MODE_PRIVATE)
        prefs.edit().clear().putString("queue_owner", "broken").commit()
        assertTrue(runCatching { QueueSessionStore(prefs).read("owner") }.isFailure)
        assertEquals("broken", prefs.getString("queue_owner", null))
    }
}
