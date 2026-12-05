package com.kinderman.pudinzinho.ui.player

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LrcParser
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.components.MiniPlayer
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue
import androidx.test.platform.app.InstrumentationRegistry

class PlayerBehaviorTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val playback = PlaybackState(track = MusicTrack(
        "spotify:track:test", "Fixed song", "Artist", "Album", 180_000,
    ))

    @Test fun playbackCanConnectBeforeWebApiLogin() {
        var connections = 0
        compose.setContent {
            PudinzinhoTheme {
                PlayerScreen(AppUiState(partner = null), PlaybackState(), 0,
                    {}, {}, {}, {}, {}, {}, { connections++ })
            }
        }
        compose.onNodeWithText("Conectar reprodução").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, connections) }
        val hold = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")
            ?.toLongOrNull()?.coerceIn(0, 45_000) ?: 0
        if (hold > 0) Thread.sleep(hold)
    }

    @Test fun offsetButtonsAdjustByOneHundredMilliseconds() {
        var offset = 0L
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PudinzinhoTheme {
                PlayerScreen(AppUiState(), playback, 0, {}, {}, {}, {},
                    { offset += it }, {}, {})
            }
        }
        compose.onNodeWithContentDescription("Adiantar letra em 100 milissegundos").performClick()
        compose.runOnIdle { assertEquals(100L, offset) }
        compose.onNodeWithContentDescription("Atrasar letra em 100 milissegundos").performClick()
        compose.runOnIdle { assertEquals(0L, offset) }
    }

    @Test fun terminalVocalMarkerShowsInstrumentalOutroAndSeeksToItsActualStart() {
        compose.mainClock.autoAdvance = false
        var target = -1L
        compose.setContent {
            PudinzinhoTheme {
                Surface {
                    PlayerScreen(
                        AppUiState(lyrics = LyricsDocument("LRCLIB", "", LrcParser.parse(
                            "[00:10.00]<00:10.00>Stay with me<00:14.00>",
                        ))),
                        playback.copy(connected = true, paused = true, canSeek = true),
                        30_000, {}, {}, {}, { target = it }, {}, {}, {},
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("Stay with me").assertIsDisplayed()
        compose.onNodeWithText("...").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(14_000L, target) }
        val hold = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")
            ?.toLongOrNull()?.coerceIn(0, 45_000) ?: 0
        if (hold > 0) Thread.sleep(hold)
    }

    @Test fun completedLyricsKeepAccentAndUnfilledLyricsDoNot() {
        compose.setContent {
            PudinzinhoTheme {
                androidx.compose.foundation.layout.Column {
                    FillingLyricText("Our song", 0f, Modifier.testTag("unfilled"), Color.Magenta)
                    FillingLyricText("Our song", 8f, Modifier.testTag("filled"), Color.Magenta)
                    FillingLyricText("Our song", 0f, Modifier.testTag("past"), Color.Magenta, true)
                }
            }
        }
        fun accentPixels(tag: String): Int {
            val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            return (0 until pixels.height).sumOf { y ->
                (0 until pixels.width).count { x ->
                    val c = pixels[x, y]
                    c.red > .9f && c.blue > .9f && c.green < .1f && c.alpha > .9f
                }
            }
        }
        assertEquals(0, accentPixels("unfilled"))
        assertTrue(accentPixels("filled") > 0)
        assertTrue(accentPixels("past") > 0)
    }

    @Test fun blankIntervalsRemainVisibleAndControlsStayAtBottom() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PudinzinhoTheme {
                Surface {
                PlayerScreen(
                    AppUiState(lyrics = LyricsDocument("LRCLIB", "", listOf(
                        LyricLine(0, "Our song, filling with light"), LyricLine(10_000, ""),
                        LyricLine(15_000, "Every little moment with you"),
                    ))), playback.copy(connected = true, paused = true,
                        canSeek = true, canSkipNext = true, canSkipPrevious = true), 5000,
                    {}, {}, {}, {}, {}, {}, {},
                )
                }
            }
        }
        compose.onNodeWithText("Fixed song").assertIsDisplayed()
        compose.onNodeWithText("Artist").assertIsDisplayed()
        compose.onNodeWithText("Album").assertIsDisplayed()
        compose.onNodeWithText("Letra · LRCLIB").assertDoesNotExist()
        compose.onNodeWithText("...").assertIsDisplayed()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val controls = compose.onNodeWithTag("player-controls").fetchSemanticsNode().boundsInRoot
        assertTrue(controls.top > root.height / 2)
        val hold = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")
            ?.toLongOrNull()?.coerceIn(0, 45_000) ?: 0
        if (hold > 0) Thread.sleep(hold)
    }

    @Test fun controlsTimeoutAndOnlyUpwardScrollRestoresThem() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PudinzinhoTheme {
                PlayerScreen(
                    AppUiState(lyrics = LyricsDocument("LRCLIB", "", (0..30).map {
                        LyricLine(it * 5000L, "Line $it")
                    })), playback, 0, {}, {}, {}, {}, {}, {}, {},
                )
            }
        }
        compose.onNodeWithTag("player-controls").assertIsDisplayed()
        val header = compose.onNodeWithTag("player-header").fetchSemanticsNode().boundsInRoot
        compose.mainClock.advanceTimeBy(5500)
        compose.onNodeWithTag("player-controls").assertDoesNotExist()
        compose.onNodeWithTag("lyrics-list").performTouchInput { swipeUp() }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("player-controls").assertDoesNotExist()
        compose.onNodeWithTag("lyrics-list").performTouchInput { swipeDown() }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("player-controls").assertIsDisplayed()
        assertEquals(header, compose.onNodeWithTag("player-header").fetchSemanticsNode().boundsInRoot)
    }

    @Test fun miniPlayerSwipesLeftNextAndRightPrevious() {
        var next = 0
        var previous = 0
        compose.setContent {
            PudinzinhoTheme {
                MiniPlayer(playback, {}, canControl = true, next = { next++ },
                    previous = { previous++ }, open = {})
            }
        }
        compose.onNodeWithTag("mini-player").performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(1, next); assertEquals(0, previous) }
        compose.onNodeWithTag("mini-player").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(1, next); assertEquals(1, previous) }
    }
}
