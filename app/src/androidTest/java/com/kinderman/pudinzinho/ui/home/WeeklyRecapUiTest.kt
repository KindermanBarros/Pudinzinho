package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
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

    @Test fun bothCurrentSongsAppearAboveStatisticsOnInitialHome() {
        val now = System.currentTimeMillis()
        val peer = com.kinderman.pudinzinho.core.LastPlayedTrack(
            "spotify:track:${"b".repeat(22)}", "Musica dela", "Artista dela", "Album dela",
            now, 180_000, 30_000, true, now)
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
            HomeScreen(AppUiState(restoring = false, googleEmail = "member-a@example.invalid",
                sdkListening = SdkListeningState(lastPlayed = mapOf(Couple.memberB.spotifyId to peer))),
                {}, {}, {}, {}, playback = PlaybackState(connected = true,
                    track = MusicTrack("spotify:track:${"a".repeat(22)}", "Minha musica", "Meu artista", "Meu album", 180_000),
                    paused = false), positionMs = 45_000)
        } } }
        compose.onNodeWithText("Minha musica").assertIsDisplayed()
        compose.onNodeWithText("Musica dela").assertIsDisplayed()
        val own = compose.onNodeWithTag("sdk-home-now-playing").fetchSemanticsNode().positionInRoot.y
        val other = compose.onNodeWithTag("sdk-peer-now-playing").fetchSemanticsNode().positionInRoot.y
        val stats = compose.onNodeWithTag("sdk-local-statistics").fetchSemanticsNode().positionInRoot.y
        org.junit.Assert.assertTrue(own < other && other < stats)
        capture("home-paired-now-playing")
        androidx.test.platform.io.PlatformTestStorageRegistry.getInstance()
            .openOutputFile("screenshots/home-paired-now-playing.png").use {
                compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        val hold = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")?.toLongOrNull() ?: 0
        if (hold > 0) Thread.sleep(hold.coerceAtMost(30_000))
    }

    @Test fun trackChangesReplaceBothCardsAndStalePeerIsNotShownAsLive() {
        val now = System.currentTimeMillis()
        val peer = com.kinderman.pudinzinho.core.LastPlayedTrack(
            "spotify:track:${"b".repeat(22)}", "Antes dela", "Artista", "Album", now,
            180_000, 0, true, now)
        val own = MusicTrack("spotify:track:${"a".repeat(22)}", "Antes minha", "Artista", "Album", 180_000)
        val view = androidx.compose.runtime.mutableStateOf(AppUiState(restoring = false,
            googleEmail = "member-a@example.invalid", sdkListening = SdkListeningState(
                lastPlayed = mapOf(Couple.memberB.spotifyId to peer))))
        val playback = androidx.compose.runtime.mutableStateOf(PlaybackState(connected = true, track = own, paused = false))
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
            HomeScreen(view.value, {}, {}, {}, {}, playback = playback.value)
        } } }
        compose.onNodeWithText("Antes minha").assertIsDisplayed()
        compose.onNodeWithText("Antes dela").assertIsDisplayed()
        compose.runOnIdle {
            playback.value = playback.value.copy(track = own.copy(title = "Agora minha"))
            view.value = view.value.copy(sdkListening = view.value.sdkListening.copy(lastPlayed = mapOf(
                Couple.memberB.spotifyId to peer.copy(title = "Agora dela", updatedAtMs = now - 120_000))))
        }
        compose.onNodeWithText("Agora minha").assertIsDisplayed()
        compose.onNodeWithText("Agora dela").assertIsDisplayed()
        compose.onNodeWithText("Antes minha").assertDoesNotExist()
        compose.onNodeWithText("Antes dela").assertDoesNotExist()
        compose.onNode(hasText("Última observação") and hasAnyAncestor(hasTestTag("sdk-peer-now-playing")))
            .assertIsDisplayed()
    }

    @Test fun peerLiveStatusExpiresWithoutAnotherPlaybackEvent() {
        val now = System.currentTimeMillis()
        val peer = com.kinderman.pudinzinho.core.LastPlayedTrack(
            "spotify:track:${"b".repeat(22)}", "Musica dela", "Artista", "Album", now - 87_000,
            180_000, 0, true, now - 87_000)
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
            SdkNowPlaying(AppUiState(googleEmail = "member-a@example.invalid", sdkListening = SdkListeningState(
                lastPlayed = mapOf(Couple.memberB.spotifyId to peer))), PlaybackState(), 0, {}, {}, {})
        } } }
        compose.onNodeWithText("Em reprodução").assertIsDisplayed()
        compose.waitUntil(6000) {
            compose.onAllNodesWithText("Última observação").fetchSemanticsNodes().isNotEmpty()
        }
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
