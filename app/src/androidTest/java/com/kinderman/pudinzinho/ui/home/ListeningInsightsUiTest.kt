package com.kinderman.pudinzinho.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.spotify.ListeningInsightsState
import com.kinderman.pudinzinho.data.spotify.SdkListeningState
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ListeningInsightsUiTest {
    @get:Rule val compose = createComposeRule()

    private fun state(): AppUiState {
        val now = System.currentTimeMillis()
        val shared = ListeningPlay("spotify:track:${"a".repeat(22)}", "Nossa faixa",
            listOf("Artista favorito"), now - 120_000, 180_000, "Nosso álbum", 90_000, now - 30_000)
        val mine = listOf(shared, shared.copy(playedAtMs = now - 600_000, listenedMs = 120_000))
        val theirs = listOf(shared.copy(playedAtMs = now - 900_000, listenedMs = 60_000))
        val histories = mapOf(Couple.kinderman.spotifyId to mine, Couple.lyndsay.spotifyId to theirs)
        val recaps = histories.mapValues { WeeklyRecap.from(it.value, now) }
        return AppUiState(restoring = false, googleEmail = "kindbarros@gmail.com",
            sdkListening = SdkListeningState(history = mine, ownerId = Couple.kinderman.spotifyId,
                histories = histories, localRecap = recaps.getValue(Couple.kinderman.spotifyId), recaps = recaps),
            insights = ListeningInsightsState(ownerId = Couple.kinderman.spotifyId, histories = histories,
                recaps = recaps, localCounts = mapOf(Couple.kinderman.spotifyId to 1),
                spotifyCounts = mapOf(Couple.kinderman.spotifyId to 2), spotifySyncedAtMs = now - 3_600_000,
                artwork = mapOf(shared.trackUri to "file:///android_asset/memories/art/1.jpg")))
    }

    @Test fun homeShowsBothSourcesAndPairedComparisonsFromCachedData() {
        var refreshes = 0
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
            HomeScreen(state(), {}, {}, {}, {}, refreshRecap = { refreshes++ })
        } } }
        compose.onNodeWithTag("insights-summary").performScrollTo().assertIsDisplayed()
        capture("frosted-insights-home")
        compose.onNodeWithText("1 no aparelho · 2 do Spotify").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("insights-comparison").performScrollTo().assertIsDisplayed()
        capture("frosted-insights-couple")
        compose.onNodeWithTag("insights-common").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Faixas em comum").assertIsDisplayed()
        capture("frosted-insights-common")
        val hold = androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("screenshotHoldMs")?.toLongOrNull() ?: 0L
        if (hold > 0) Thread.sleep(hold.coerceAtMost(30_000))
        compose.onNodeWithText("Atualizar em segundo plano").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(2, refreshes) }
    }

    @Test fun anonymousDeviceHistoryRemainsVisibleBesideVerifiedAccountHistory() {
        val initial = state()
        val anonymous = initial.insights.histories.getValue(Couple.kinderman.spotifyId)
        val view = initial.copy(googleEmail = null, partner = Couple.kinderman,
            insights = initial.insights.copy(histories = initial.insights.histories + ("device" to anonymous),
                recaps = initial.insights.recaps + ("device" to WeeklyRecap.from(anonymous, System.currentTimeMillis()))))
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
            HomeScreen(view, {}, {}, {}, {})
        } } }
        compose.onNodeWithTag("insights-device-summary").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Neste aparelho").assertIsDisplayed()
    }

    @Test fun largeTextKeepsMetricsAndManualRefreshUsable() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
                    HomeScreen(state(), {}, {}, {}, {})
                } }
            }
        }
        compose.onNodeWithTag("insights-minutes").performScrollTo().assertIsDisplayed()
        capture("frosted-insights-large-text")
        compose.onNodeWithText("Atualizar em segundo plano").performScrollTo().assertIsDisplayed()
    }

    @Test fun songAndAlbumRankingsReuseTheResolvedAlbumCover() {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        var fetches = 0
        val repository = com.kinderman.pudinzinho.data.spotify.AlbumArtworkRepository(
            { null }, { fetches++; bitmap })
        compose.setContent {
            CompositionLocalProvider(com.kinderman.pudinzinho.ui.components.LocalAlbumArtworkRepository provides repository) {
                PudinzinhoTheme { Surface(Modifier.fillMaxSize()) { HomeScreen(state(), {}, {}, {}, {}) } }
            }
        }
        compose.onNodeWithTag("insights-song-ranking").performScrollTo().assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Capa de Nosso álbum") and
            androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("insights-song-ranking")))
            .assertIsDisplayed()
        compose.onNodeWithTag("insights-album-ranking").performScrollTo().assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Capa de Nosso álbum") and
            androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("insights-album-ranking")))
            .assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, fetches) }
        capture("album-ranking-covers")
    }

    @Test fun identicalSongRankLabelsDoNotGuessWhichAlbumCoverToShow() {
        val initial = state()
        val own = Couple.kinderman.spotifyId
        val original = initial.insights.histories.getValue(own)
        val other = original.map { it.copy(trackUri = "spotify:track:${"c".repeat(22)}",
            album = "Other album", artists = listOf("Other artist")) }
        val histories = initial.insights.histories + (own to original + other)
        val view = initial.copy(insights = initial.insights.copy(histories = histories,
            recaps = histories.mapValues { WeeklyRecap.from(it.value, System.currentTimeMillis()) }))
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) {
            HomeScreen(view, {}, {}, {}, {})
        } } }
        compose.onNodeWithTag("insights-song-ranking").performScrollTo().assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Capa de Nosso álbum") and
            androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("insights-song-ranking")))
            .assertDoesNotExist()
    }

    private fun capture(name: String) {
        PlatformTestStorageRegistry.getInstance().openOutputFile("screenshots/$name.png").use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
