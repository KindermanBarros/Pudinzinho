package com.kinderman.pudinzinho.ui.player

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricsCredit
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.TtmlParser
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LyricsSourceUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val playback = PlaybackState(paused = true, connected = true, track = MusicTrack(
        "spotify:track:${"a".repeat(22)}", "Source timing", "Artist", "Album", 60_000))

    @Test fun richTimingShowsLinkedSourceAndCuratorCredits() {
        compose.mainClock.autoAdvance = false
        val opened = mutableListOf<String>()
        val credit = LyricsCredit("Unison", "https://unison.betterlyrics.org/song/abcDEF123_-",
            "Curator", "https://unison.betterlyrics.org/curator/key-123")
        val lines = TtmlParser.parse("""<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="0:10" end="0:15"><span begin="0:10" end="0:12">Our </span><span begin="0:13" end="0:15">song</span></p></div></body></tt>""")
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                override fun openUri(uri: String) { opened += uri }
            }) {
                PudinzinhoTheme { Surface {
                    PlayerScreen(AppUiState(lyrics = LyricsDocument("Unison", "Our song", lines, credit = credit)),
                        playback, 11_000, {}, {}, {}, {}, {}, {}, {})
                } }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("Por palavra", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Letras de Unison").assertIsDisplayed().performClick()
        compose.onNodeWithText("Enviadas por Curator").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(credit.providerUrl, credit.contributorUrl), opened) }
        hold()
    }

    @Test fun lineFallbackDisplaysLineModeWithoutPretendingToKnowWords() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PudinzinhoTheme { Surface {
                PlayerScreen(AppUiState(lyrics = LyricsDocument("LRCLIB", "Our song", listOf(
                    LyricLine(10_000, "Our song"), LyricLine(20_000, "Next verse")))),
                    playback, 11_000, {}, {}, {}, {}, {}, {}, {})
            } }
        }
        compose.onNodeWithText("Por verso", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Por palavra", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Letras de Unison").assertDoesNotExist()
        hold()
    }

    private fun hold() {
        val ms = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")?.toLongOrNull() ?: 0
        if (ms > 0) Thread.sleep(ms.coerceAtMost(45_000))
    }
}
