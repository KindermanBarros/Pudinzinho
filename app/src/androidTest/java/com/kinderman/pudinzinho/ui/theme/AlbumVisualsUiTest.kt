package com.kinderman.pudinzinho.ui.theme

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.AlbumPalette
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.home.HomeScreen
import com.kinderman.pudinzinho.ui.state.AppUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AlbumVisualsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun albumColorsSurviveMissingPlaybackAndSavedStateRestoration() {
        val blue = 0xFF2040FF.toInt()
        val bitmap = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888).apply { eraseColor(blue) }
        val playback = mutableStateOf(PlaybackState(
            track = MusicTrack("spotify:track:test-album-visuals", "Blue", "Artist", "Album", 120_000),
            cover = bitmap,
        ))
        val expected = albumColorScheme(AlbumPalette.fromPixels(intArrayOf(blue), true), true).primary
        var primary = Color.Unspecified
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            val visuals = rememberAlbumVisuals(playback.value, dark = true, artworkRepository = null)
            PudinzinhoTheme(palette = visuals.palette) {
                val color = MaterialTheme.colorScheme.primary
                SideEffect { primary = color }
                Surface(Modifier.fillMaxSize()) {
                    HomeScreen(AppUiState(restoring = false), {}, {}, {}, {})
                }
            }
        }
        compose.waitUntil(5_000) { compose.runOnIdle { primary == expected } }
        compose.runOnIdle { playback.value = PlaybackState(connecting = true) }
        compose.runOnIdle { assertEquals(expected, primary) }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle { assertEquals(expected, primary) }
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /sdcard/album-theme-restored.png")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    }
}
