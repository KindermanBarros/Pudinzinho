package com.kinderman.pudinzinho.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.LastPlayedTrack
import com.kinderman.pudinzinho.data.spotify.AlbumArtworkRepository
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.data.spotify.SdkListeningState
import com.kinderman.pudinzinho.ui.home.SdkNowPlaying
import com.kinderman.pudinzinho.ui.library.TrackCard
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import com.kinderman.pudinzinho.ui.theme.AlbumVisuals
import com.kinderman.pudinzinho.ui.theme.rememberAlbumVisuals
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class AlbumCoverUiTest {
    @get:Rule val compose = createComposeRule()
    private val track = MusicTrack("spotify:track:${"a".repeat(22)}", "Our song", "Artist", "Our album", 181_000)

    @Test fun missingLibraryAndNowPlayingCoversShareTheResolvedBitmap() {
        val bitmap = createBitmap(16, 16).apply { eraseColor(android.graphics.Color.MAGENTA) }
        var requests = 0
        val repository = AlbumArtworkRepository({ "https://example.com/cover.png" }, {
            requests++
            bitmap
        })
        val state = AppUiState(googleEmail = "member-a@example.invalid",
            sdkListening = SdkListeningState(lastPlayed = mapOf(Couple.memberB.spotifyId to
                LastPlayedTrack("spotify:track:${"b".repeat(22)}", "Another song", track.artist, track.album, 0,
                    durationMs = track.durationMs))))
        compose.setContent {
            CompositionLocalProvider(LocalAlbumArtworkRepository provides repository) {
                PudinzinhoTheme {
                    Surface {
                        Column {
                            TrackCard(track, false, {}, {}, {}, {})
                            SdkNowPlaying(state, PlaybackState(track = track), 0, {}, {}, {})
                        }
                    }
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Capa de Our album")
                .fetchSemanticsNodes().size == 3
        }
        compose.runOnIdle { assertEquals(1, requests) }
        capture("resolved-album-covers")
    }

    @Test fun changingTheTrackClearsThePreviousBitmapUntilTheNewCoverArrives() {
        val first = createBitmap(16, 16).apply { eraseColor(android.graphics.Color.RED) }
        val second = createBitmap(16, 16).apply { eraseColor(android.graphics.Color.GREEN) }
        val next = track.copy(uri = "spotify:track:${"b".repeat(22)}", album = "Next album")
        val selected = mutableStateOf(track)
        val ready = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val latest = AtomicReference<AlbumVisuals>()
        val repository = AlbumArtworkRepository({ "https://example.com/${it.substringAfterLast(':')}" }, { uri ->
            if (uri.endsWith("a".repeat(22))) first else {
                started.complete(Unit)
                ready.await()
                second
            }
        })
        compose.setContent {
            CompositionLocalProvider(LocalAlbumArtworkRepository provides repository) {
                PudinzinhoTheme {
                    val visuals = rememberAlbumVisuals(PlaybackState(track = selected.value),
                        false, repository)
                    SideEffect { latest.set(visuals) }
                    AlbumCover(selected.value, Modifier.size(72.dp), cover = visuals.artwork)
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Capa de Our album")
                .fetchSemanticsNodes().isNotEmpty() && latest.get()?.artwork != null
        }
        val previousPalette = latest.get().palette
        compose.runOnIdle { selected.value = next }
        compose.waitUntil(10_000) { started.isCompleted }
        compose.onNodeWithContentDescription("Capa de Our album").assertDoesNotExist()
        compose.onNodeWithContentDescription("Capa de Next album").assertDoesNotExist()
        compose.runOnIdle {
            assertNull(latest.get().artwork)
            assertEquals(previousPalette, latest.get().palette)
        }
        ready.complete(Unit)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Capa de Next album")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Capa de Next album").assertIsDisplayed()
        val image = compose.onNodeWithContentDescription("Capa de Next album")
            .captureToImage().asAndroidBitmap()
        assertEquals(android.graphics.Color.GREEN, image.getPixel(image.width / 2, image.height / 2))
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val hold = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")
            ?.toLongOrNull()?.coerceIn(0, 30_000) ?: 0
        if (hold > 0) Thread.sleep(hold)
        PlatformTestStorageRegistry.getInstance().openOutputFile("screenshots/$name.png").use {
            compose.onRoot().captureToImage().asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
