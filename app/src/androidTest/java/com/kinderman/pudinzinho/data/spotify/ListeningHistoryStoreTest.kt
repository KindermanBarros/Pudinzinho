package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.WeeklyRecap
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningHistoryStoreTest {
    @Test fun cachedArtworkAndAlbumSurviveWithoutAnotherMetadataRequest() {
        val play = ListeningPlay("spotify:track:a", "Song", listOf("Artist"), 1_000, 60_000,
            album = "Album", imageUrl = "https://i.scdn.co/image/cached")
        assertEquals(listOf(play), ListeningHistoryStore.decode(ListeningHistoryStore.encode(listOf(play))))
    }

    @Test fun retainsThePreviousWeekLocallyAndArchivesItsObservedTimeOnce() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("monthly-listening-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        try {
            val playedAt = Instant.parse("2026-01-10T18:00:00Z").toEpochMilli()
            val now = playedAt + 60_000
            val outsideSyncWindow = now + WeeklyRecap.WINDOW_MS
            val expired = now + 2 * WeeklyRecap.WINDOW_MS
            val date = LocalDate.of(2026, 1, 10)
            val play = ListeningPlay("spotify:track:a", "Song", listOf("Artist"), playedAt, 60_000,
                listenedMs = 30_000)
            val store = ListeningHistoryStore(prefs, keepDailyTotals = true)
            store.merge("self", listOf(play), now)
            store.merge("self", listOf(play.copy(listenedMs = 45_000), play), now)

            assertTrue(store.merge("self", listOf(play), outsideSyncWindow).isEmpty())
            val retained = store.snapshot("self", outsideSyncWindow)
            assertTrue(retained.plays.isEmpty())
            assertEquals(45_000L, retained.comparisonPlays.single().listenedMs)
            assertEquals(mapOf(date to 45_000L), retained.observedMsByDay)
            store.merge("self", listOf(play), expired)
            val reopened = ListeningHistoryStore(prefs, keepDailyTotals = true)
            reopened.merge("self", listOf(play), expired + 1_000)

            assertTrue(reopened.read("self", expired).isEmpty())
            assertTrue(reopened.snapshot("self", expired).comparisonPlays.isEmpty())
            assertEquals(mapOf(date to 45_000L), reopened.snapshot("self", expired).observedMsByDay)
            assertTrue(reopened.snapshot("peer", expired).observedMsByDay.isEmpty())
        } finally { prefs.edit().clear().commit() }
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
