package com.kinderman.pudinzinho.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AccountSetupUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun setupShowsGoogleBeforeSpotifyAndCallsGoogleLogin() {
        var googleLogins = 0
        compose.setContent {
            PudinzinhoTheme { Surface {
                AccountSetupCard(AppUiState(restoring = false), { googleLogins++ }, {}, {}, {})
            } }
        }
        compose.onNodeWithText("1. Conta Google").assertIsDisplayed()
        compose.onNodeWithText("Conectar meu Spotify").assertIsNotEnabled()
        compose.onNodeWithText("Entrar com Google").performClick()
        compose.runOnIdle { assertEquals(1, googleLogins) }
    }

    @Test fun acceptedGoogleAccountUnlocksSpotifySetup() {
        compose.setContent {
            PudinzinhoTheme { Surface {
                AccountSetupCard(AppUiState(restoring = false, googleEmail = "member-a@example.invalid"),
                    {}, {}, {}, {})
            } }
        }
        compose.onNodeWithText("member-a@example.invalid").assertIsDisplayed()
        compose.onNodeWithText("Conectar meu Spotify").assertIsEnabled()
        holdForScreenshot()
    }

    @Test fun errorStateDisplaysMessageAndKeepsSpotifyLocked() {
        val message = "Esta conta não tem acesso. Use member-b@example.invalid ou member-a@example.invalid."
        compose.setContent {
            PudinzinhoTheme { Surface {
                AccountSetupCard(AppUiState(restoring = false, googleError = message),
                    {}, {}, {}, {})
            } }
        }
        compose.onNodeWithText(message).assertIsDisplayed()
        compose.onNodeWithText("Conectar meu Spotify").assertIsNotEnabled()
        holdForScreenshot()
    }

    private fun holdForScreenshot() {
        val hold = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")
            ?.toLongOrNull()?.coerceIn(0, 45_000) ?: 0
        if (hold > 0) Thread.sleep(hold)
    }
}
