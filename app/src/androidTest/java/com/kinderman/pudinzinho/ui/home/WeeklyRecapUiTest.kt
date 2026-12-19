package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.GuessPlayWeek
import com.kinderman.pudinzinho.core.GuessQuestion
import com.kinderman.pudinzinho.core.GuessTrack
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.ListeningRank
import com.kinderman.pudinzinho.core.MonthlyListeningTrend
import com.kinderman.pudinzinho.core.RecapMetricDelta
import com.kinderman.pudinzinho.core.WeeklyListeningTrend
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.games.GamesState
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.data.spotify.SdkListeningState
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun recapActionsShowFullLabelsAtCompactWidth() {
        var opened = false
        compose.setContent {
            PudinzinhoTheme(dark = false) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.width(300.dp)) {
                            HomeScreen(AppUiState(restoring = false), {}, {}, { opened = true }, {})
                        }
                    }
                }
            }
        }

        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val label = resources.getString(R.string.sdk_open_history)
        compose.onNodeWithText(resources.getString(R.string.sdk_stats_coverage)).performScrollTo()
        capture("home-history-compact")
        for (action in listOf(label, resources.getString(R.string.sdk_refresh))) {
            compose.onNodeWithText(action).assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(action, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(action, 1, layout.lineCount)
            assertFalse("Action label is ellipsized: $action", layout.isLineEllipsized(0))
            assertEquals(action, action.length, layout.getLineEnd(0, visibleEnd = true))
        }
        compose.onNodeWithText(label).performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun googleOnlySharingShowsComparisonAndOpensPeerSubScreen() {
        val selfRecap = WeeklyRecap(
            playCount = 42,
            uniqueTracks = 24,
            estimatedMinutes = 148,
            tracks = listOf(
                ListeningRank("Chihiro", 9),
                ListeningRank("Birds of a Feather", 7),
                ListeningRank("Lunch", 5),
            ),
            artists = listOf(
                ListeningRank("Billie Eilish", 21),
                ListeningRank("Lana Del Rey", 11),
            ),
            earliestPlayMs = null,
            uniqueArtists = 12,
            uniqueAlbums = 9,
            albums = listOf(ListeningRank("HIT ME HARD AND SOFT", 19)),
            observedListeningMs = 148 * 60_000L,
            dailyPlays = listOf(3, 5, 2, 8, 6, 7, 11),
            hourlyPlays = List(24) { if (it == 21) 14 else 1 },
        )
        val peerRecap = WeeklyRecap(
            playCount = 28,
            uniqueTracks = 19,
            estimatedMinutes = 102,
            tracks = listOf(
                ListeningRank("Pink + White", 8),
                ListeningRank("Nights", 6),
            ),
            artists = listOf(ListeningRank("Frank Ocean", 14)),
            earliestPlayMs = null,
            uniqueArtists = 10,
            uniqueAlbums = 7,
            albums = listOf(ListeningRank("Blonde", 12)),
            observedListeningMs = 102 * 60_000L,
            dailyPlays = listOf(2, 4, 3, 5, 4, 4, 6),
            hourlyPlays = List(24) { if (it == 20) 9 else 1 },
        )
        val tracks = List(3) { GuessTrack("spotify:track:$it", "Track $it", "Artist") }
        val question = GuessQuestion("q1", Couple.memberB.spotifyId, "Qual música?", tracks, tracks[0].uri)
        val quiz = GuessPlayWeek("fixture", listOf(question))
            .submitAnswer(Couple.memberA.spotifyId, question.id, tracks[0].uri)
            .submitAnswer(Couple.memberB.spotifyId, question.id, tracks[1].uri)
        val today = LocalDate.of(2026, 12, 13)
        val selfTrend = MonthlyListeningTrend.from(
            mapOf(today.minusMonths(2) to 900_000L, today.minusMonths(1) to 600_000L, today to 900_000L),
            today,
        )
        val peerTrend = MonthlyListeningTrend.from(
            mapOf(today.minusMonths(1) to 1_200_000L, today to 900_000L),
            today,
        )
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
            HomeScreen(
                AppUiState(
                    restoring = false,
                    googleEmail = "member-a@example.invalid",
                    partner = Couple.memberA,
                    games = GamesState(guessWeeks = listOf(quiz)),
                    sdkListening = SdkListeningState(
                        localRecap = selfRecap,
                        recaps = mapOf(Couple.memberB.spotifyId to peerRecap),
                        monthlyTrends = mapOf(
                            Couple.memberA.spotifyId to selfTrend,
                            Couple.memberB.spotifyId to peerTrend,
                        ),
                        weeklyTrends = mapOf(
                            Couple.memberA.spotifyId to WeeklyListeningTrend(
                                RecapMetricDelta.of(42, 28), RecapMetricDelta.of(24, 19),
                                RecapMetricDelta.of(12, 10), RecapMetricDelta.of(9, 7),
                            ),
                            Couple.memberB.spotifyId to WeeklyListeningTrend(
                                RecapMetricDelta.of(28, 35), RecapMetricDelta.of(19, 18),
                                RecapMetricDelta.of(10, 10), RecapMetricDelta.of(7, 8),
                            ),
                        ),
                    ),
                ),
                {}, {}, {}, {},
            )
        } } }
        compose.onNodeWithText("Conectar meu Spotify").assertDoesNotExist()
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        compose.onNodeWithText(resources.getString(R.string.home_guess_leaderboard_title))
            .assertIsDisplayed()
        compose.onNodeWithText(resources.getString(R.string.home_guess_leaderboard_points, 100))
            .assertIsDisplayed()
        capture("home-guess-leaderboard")
        // Partner's full track list is not dumped onto the main Home screen
        compose.onNodeWithText("Pink + White").assertDoesNotExist()
        compose.onNodeWithTag("home-hero-minutes").performScrollTo().assertIsDisplayed()
        capture("home-hero-comparison")
        val weeklyChart = compose.onNodeWithTag("home-weekly-comparison")
        val monthlyChart = compose.onNodeWithTag("home-monthly-trend")
        assertTrue(weeklyChart.fetchSemanticsNode().positionInRoot.y <
            monthlyChart.fetchSemanticsNode().positionInRoot.y)
        weeklyChart.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("42 reproduções").assertIsDisplayed()
        compose.onNodeWithText("24 músicas diferentes").assertIsDisplayed()
        compose.onNodeWithText("12 artistas diferentes").assertIsDisplayed()
        compose.onNodeWithText("9 álbuns diferentes").assertIsDisplayed()
        capture("home-weekly-comparison")
        monthlyChart.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Pessoa A em números").assertIsDisplayed()
        compose.onNodeWithText(resources.getString(R.string.home_delta_up, "50")).assertIsDisplayed()
        capture("home-monthly-trend")
        compose.onNodeWithTag("home-peer-comparison-card").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(resources.getString(R.string.sdk_google_attribution, Couple.memberA.name))
            .performScrollTo().assertIsDisplayed()
        capture("sdk-statistics-google")
        // Tapping the peer comparison card opens the dedicated partner sub-screen
        compose.onNodeWithTag("home-peer-comparison-card").performScrollTo().performClick()
        compose.onNodeWithTag("home-peer-detail-screen").assertIsDisplayed()
        compose.onNodeWithText("28 reproduções").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Marina em números").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(resources.getString(R.string.home_delta_down, "25"))
            .performScrollTo().assertIsDisplayed()
        capture("home-peer-detail")
        compose.onNodeWithText("Pink + White").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(resources.getString(R.string.home_peer_detail_back))
            .performScrollTo().performClick()
        compose.onNodeWithTag("home-peer-detail-screen").assertDoesNotExist()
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
