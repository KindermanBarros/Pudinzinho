package com.kinderman.pudinzinho.core

import org.junit.Assert.*
import org.junit.Test

class SdkListeningTrackerTest {
    private val track = ListeningPlay("spotify:track:${"a".repeat(22)}", "Song", listOf("Artist"), 0, 60_000,
        album = "Album")
    private fun event(at: Long, position: Long, playing: Boolean = true, connected: Boolean = true) =
        ListeningObservation(track, position, playing, connected, at, 1_000_000 + at)

    @Test fun onlyObservedPlaybackAdvancementCountsAndDuplicateCallbacksDoNotAddTime() {
        val tracker = SdkListeningTracker()
        assertNull(tracker.observe(event(0, 0, false)))
        val start = tracker.observe(event(1000, 0))!!
        assertEquals(0L, start.listenedMs)
        assertEquals(5000L, tracker.observe(event(6000, 5000))!!.listenedMs)
        assertEquals(5000L, tracker.observe(event(6000, 5000))!!.listenedMs)
        assertEquals(start.playedAtMs, tracker.observe(event(7000, 6000, false))!!.playedAtMs)
        assertEquals(6000L, tracker.observe(event(17_000, 6000, false))!!.listenedMs)
        assertEquals(6000L, tracker.observe(event(18_000, 6000))!!.listenedMs)
        assertEquals(7000L, tracker.observe(event(19_000, 7000))!!.listenedMs)
    }

    @Test fun seeksLongObservationGapsAndDisconnectsNeverInventListeningTime() {
        val tracker = SdkListeningTracker()
        tracker.observe(event(0, 0))
        assertEquals(0L, tracker.observe(event(1000, 50_000))!!.listenedMs)
        assertEquals(0L, tracker.observe(event(2000, 10_000))!!.listenedMs)
        assertEquals(1000L, tracker.observe(event(3000, 11_000))!!.listenedMs)
        assertEquals(1000L, tracker.observe(event(100_000, 59_000))!!.listenedMs)
        val beforeDisconnect = tracker.observe(event(101_000, 59_000, connected = false))!!
        val reconnected = tracker.observe(event(110_000, 1000))!!
        assertEquals(1000L, reconnected.listenedMs)
        assertEquals(beforeDisconnect.playedAtMs, reconnected.playedAtMs)
    }

    @Test fun naturalRepeatStartsNewObservationButOrdinarySeekDoesNot() {
        val tracker = SdkListeningTracker()
        val first = tracker.observe(event(0, 58_000))!!
        val repeat = tracker.observe(event(3000, 1000))!!
        assertNotEquals(first.playedAtMs, repeat.playedAtMs)
        val seek = tracker.observe(event(4000, 0))!!
        assertEquals(repeat.playedAtMs, seek.playedAtMs)
    }

    @Test fun recapSeparatesObservedTimeFromTrackDurationAndIncludesAlbumsAndActivity() {
        val history = listOf(track.copy(playedAtMs = 1_000_000, listenedMs = 30_000),
            track.copy(playedAtMs = 1_060_000, listenedMs = 45_000),
            track.copy(trackUri = "spotify:track:${"b".repeat(22)}", title = "Other", album = "Other album",
                playedAtMs = 1_120_000, listenedMs = 5000))
        val recap = WeeklyRecap.from(history, 2_000_000)
        assertEquals(3, recap.playCount)
        assertEquals(2, recap.uniqueTracks)
        assertEquals(1, recap.uniqueArtists)
        assertEquals(2, recap.uniqueAlbums)
        assertEquals(80_000L, recap.observedListeningMs)
        assertEquals(2, recap.albums.first().plays)
        assertEquals(3, recap.dailyPlays.sum())
        assertEquals(3, recap.hourlyPlays.sum())
    }

    @Test fun restoringRecentObservationDoesNotCreateAnotherPlayOrCreditTheOfflineGap() {
        val saved = track.copy(playedAtMs = 1_000_000, listenedMs = 5000, observedUntilMs = 1_005_000)
        val tracker = SdkListeningTracker()
        tracker.restore(saved)
        val resumed = tracker.observe(event(10_000, 15_000))!!
        assertEquals(saved.playedAtMs, resumed.playedAtMs)
        assertEquals(saved.listenedMs, resumed.listenedMs)
        tracker.observe(event(11_000, 16_000))
        assertEquals(6000L, tracker.observe(event(11_000, 16_000))!!.listenedMs)
    }
}
