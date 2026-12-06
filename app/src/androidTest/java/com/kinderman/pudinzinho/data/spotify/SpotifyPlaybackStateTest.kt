package com.kinderman.pudinzinho.data.spotify

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpotifyPlaybackStateTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val track = MusicTrack("spotify:track:abc", "Nossa música", "Nós duas", "Álbum", 180_000)

    @Test fun delayedApiResponsesCannotEraseAnAcceptedSnapshot() {
        val player = SpotifyPlayer(context)
        val revision = player.revision
        player.applyWebPlayback(WebPlayback(track, true, 12_000, null, SystemClock.elapsedRealtime()), revision)
        player.applyWebPlayback(null, revision)
        assertEquals(track, player.state.value.track)
        assertEquals(false, player.state.value.paused)
    }

    @Test fun inFlightSnapshotCannotUndoUserSeek() {
        val player = SpotifyPlayer(context)
        player.applyWebPlayback(WebPlayback(track, false, 12_000, null, SystemClock.elapsedRealtime()), player.revision)
        val revision = player.revision
        player.previewWebSeek(40_000, playing = false)
        player.applyWebPlayback(WebPlayback(track, false, 12_000, null, SystemClock.elapsedRealtime()), revision)
        assertEquals(40_000L, player.state.value.anchor.positionAt(SystemClock.elapsedRealtime()))
    }

    @Test fun metadataArtworkCanRefreshWithoutUndoingTheCurrentPlaybackPosition() {
        val player = SpotifyPlayer(context)
        player.applyWebPlayback(WebPlayback(track, false, 12_000, null, SystemClock.elapsedRealtime()), player.revision)
        val revision = player.revision
        player.previewWebSeek(40_000, playing = false)
        player.applyWebPlayback(WebPlayback(track.copy(imageUrl = "https://example.com/cover.png"), false,
            12_000, null, SystemClock.elapsedRealtime()), revision)
        assertEquals("https://example.com/cover.png", player.state.value.track?.imageUrl)
        assertEquals(40_000L, player.state.value.anchor.positionAt(SystemClock.elapsedRealtime()))
    }

    @Test fun logoutInvalidatesPendingApiResponses() {
        val player = SpotifyPlayer(context)
        val revision = player.revision
        player.clear()
        player.applyWebPlayback(WebPlayback(track, true, 12_000, null, SystemClock.elapsedRealtime()), revision)
        assertNull(player.state.value.track)
    }

    @Test fun confirmedPauseFreezesTheLyricsAnchorAndNewIdleSnapshotClearsTrack() {
        val player = SpotifyPlayer(context)
        player.applyWebPlayback(WebPlayback(track, false, 12_000, null, SystemClock.elapsedRealtime()), player.revision)
        assertEquals(12_000L, player.state.value.anchor.positionAt(SystemClock.elapsedRealtime() + 10_000))
        player.applyWebPlayback(null, player.revision)
        assertNull(player.state.value.track)
    }
}
