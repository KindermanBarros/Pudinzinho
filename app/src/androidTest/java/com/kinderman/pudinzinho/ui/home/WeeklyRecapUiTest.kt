package com.kinderman.pudinzinho.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Rule
import org.junit.Test

class WeeklyRecapUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun weeklyComparisonShowsBothAccountsAndHonestCoverage() {
        val now = 10 * 86_400_000L
        val play = ListeningPlay("spotify:track:fixture", "Nossa canção", listOf("Artista"), now, 180_000)
        compose.setContent {
            PudinzinhoTheme {
                Surface {
                    HomeScreen(AppUiState(partner = Couple.kinderman, restoring = false,
                        googleEmail = "kindbarros@gmail.com",
                        weeklyRecaps = mapOf(
                            Couple.kinderman.spotifyId to WeeklyRecap.from(listOf(play), now),
                            Couple.lyndsay.spotifyId to WeeklyRecap.from(listOf(
                                play, play.copy(playedAtMs = now - 1000),
                            ), now),
                        )), {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText("Nossa semana em música ♡").assertIsDisplayed()
        compose.onNodeWithText("1 reprodução").assertIsDisplayed()
        compose.onNodeWithText("2 reproduções").assertIsDisplayed()
        val hold = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")
            ?.toLongOrNull()?.coerceIn(0, 45_000) ?: 0
        if (hold > 0) Thread.sleep(hold)
    }
}
