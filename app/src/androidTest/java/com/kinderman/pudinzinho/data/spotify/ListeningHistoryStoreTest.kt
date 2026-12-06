package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.WeeklyRecap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningHistoryStoreTest {
    @Test fun cachedArtworkAndAlbumSurviveWithoutAnotherMetadataRequest() {
        val play = ListeningPlay("spotify:track:a", "Song", listOf("Artist"), 1_000, 60_000,
            album = "Album", imageUrl = "https://i.scdn.co/image/cached")
        assertEquals(listOf(play), ListeningHistoryStore.decode(ListeningHistoryStore.encode(listOf(play))))
    }

    @Test fun preservesSeparateAccountsAndDeduplicatesAndPrunesOldPlays() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("listening-history-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        try {
            val store = ListeningHistoryStore(prefs)
            val now = System.currentTimeMillis()
            val play = ListeningPlay("spotify:track:a", "Song", listOf("Artist"), now - 1000, 60_000)
            store.merge("first", listOf(play, play), now)
            store.merge("second", listOf(play.copy(title = "Other", trackUri = "spotify:track:b")), now)
            assertEquals(listOf(play), store.read("first", now))
            assertEquals("Other", store.read("second", now).single().title)
            assertTrue(store.read("first", now + WeeklyRecap.WINDOW_MS).isEmpty())
            assertEquals(now, store.lastSync("first"))
            assertEquals(listOf(play), ListeningHistoryStore.decode(ListeningHistoryStore.encode(listOf(play))))
            assertTrue(ListeningHistoryStore.decode("broken").isEmpty())
        } finally { prefs.edit().clear().commit() }
    }
}
