package com.kinderman.pudinzinho.ui.player

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.platform.io.PlatformTestStorageRegistry
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LyricsTranslationUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun swipingRequestsTranslationAndTranslatedLinesKeepSeekTiming() {
        compose.mainClock.autoAdvance = false
        val track = MusicTrack("spotify:track:translation", "Our song", "Artist", "Album", 60_000)
        val original = LyricsDocument("LRCLIB", "Hello world", listOf(
            LyricLine(1_000, "Hello world", endMs = 5_000),
        ))
        val translated = original.copy(plainText = "Olá, mundo", lines = listOf(
            LyricLine(1_000, "Olá, mundo", endMs = 5_000),
        ))
        val requests = mutableListOf<Boolean>()
        var sought = -1L
        compose.setContent {
            PudinzinhoTheme { Surface {
                PlayerScreen(
                    AppUiState(lyrics = original, lyricsTrackUri = track.uri,
                        translatedLyrics = translated, lyricOffsetMs = 100),
                    PlaybackState(track = track, connected = true, paused = true, canSeek = true),
                    1_500, {}, {}, {}, { sought = it }, {}, {}, {},
                    translateLyrics = { requests += it },
                )
            } }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Hello world").assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<Boolean>(), requests) }
        compose.onNodeWithTag("lyrics-pager").performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Tradução (PT-BR)", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Olá, mundo").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(listOf(false), requests)
            assertEquals(900L, sought)
        }
        PlatformTestStorageRegistry.getInstance()
            .openOutputFile("screenshots/lyrics-translation.png").use { output ->
                compose.onRoot().captureToImage().asAndroidBitmap()
                    .compress(Bitmap.CompressFormat.PNG, 100, output)
            }
        val holdMs = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")
            ?.toLongOrNull()?.coerceIn(0, 45_000) ?: 0
        if (holdMs > 0) Thread.sleep(holdMs)
    }
}
