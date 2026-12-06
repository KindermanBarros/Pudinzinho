package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.data.spotify.SdkListeningState
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Rule
import org.junit.Test

class WeeklyRecapUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sdkStatisticsAndNowPlayingDoNotRequireWebOrGoogleLogin() {
        val now = System.currentTimeMillis()
        val play = ListeningPlay("spotify:track:${"a".repeat(22)}", "Nossa musica", listOf("Artista"),
            now - 90_000, 180_000, "Album", 90_000, now)
        val recap = WeeklyRecap.from(listOf(play), now)
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
            HomeScreen(AppUiState(restoring = false, sdkListening = SdkListeningState(
                history = listOf(play), localRecap = recap)), {}, {}, {}, {},
                playback = PlaybackState(connected = true, track = MusicTrack(play.trackUri, play.title,
                    "Artista", "Album", 180_000), paused = false), positionMs = 90_000)
        } } }
        compose.onNodeWithTag("sdk-home-now-playing").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Nossa musica") and hasAnyAncestor(hasTestTag("sdk-home-now-playing"))).assertIsDisplayed()
        compose.onNodeWithText("Conectar meu Spotify").assertDoesNotExist()
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        compose.onNodeWithText(resources.getString(R.string.sdk_stats_counts, 1, 1))
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("insights-minutes").performScrollTo().assertTextEquals("1")
        capture("sdk-statistics-local")
    }

    @Test fun googleOnlySharingShowsPeerObservationsAndHonestCoverage() {
        val now = System.currentTimeMillis()
        val play = ListeningPlay("spotify:track:${"a".repeat(22)}", "Nossa musica", listOf("Artista"),
            now - 90_000, 180_000, "Album", 90_000, now)
        val recap = WeeklyRecap.from(listOf(play), now)
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
            HomeScreen(AppUiState(restoring = false, googleEmail = "member-a@example.invalid",
                sdkListening = SdkListeningState(history = listOf(play), localRecap = recap,
                    recaps = mapOf(Couple.memberB.spotifyId to recap))), {}, {}, {}, {})
        } } }
        compose.onAllNodesWithText("Pessoa B").onFirst().performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Conectar meu Spotify").assertDoesNotExist()
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        compose.onNodeWithText(resources.getString(R.string.sdk_google_attribution, Couple.memberA.name))
            .performScrollTo().assertIsDisplayed()
        capture("sdk-statistics-google")
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        android.os.SystemClock.sleep(700)
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /sdcard/$name.png").use {
                java.io.FileInputStream(it.fileDescriptor).readBytes()
            }
    }
}
