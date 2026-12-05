package com.kinderman.pudinzinho.ui.library

import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.state.userMessage
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import com.kinderman.pudinzinho.ui.settings.SettingsScreen
import org.junit.Rule
import org.junit.Test

class SpotifyQuotaUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun playbackApiFailureIsVisibleInSettings() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val message = HttpFailure(429, "61887", "QUOTA_EXCEEDED").userMessage(resources)!!
        compose.setContent {
            PudinzinhoTheme {
                Surface {
                    SettingsScreen(AppUiState(playbackApiError = message), true, {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText(message).assertIsDisplayed()
        capture("spotify-quota-settings")
    }

    @Test fun quotaAndRateLimitShowRetryAfter() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val failure = mutableStateOf(HttpFailure(429, "61887", "QUOTA_EXCEEDED"))
        compose.setContent {
            PudinzinhoTheme {
                Surface {
                    SearchScreen(AppUiState(partner = Couple.kinderman, restoring = false,
                        catalogError = failure.value.userMessage(resources)),
                        {}, {}, {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText(failure.value.userMessage(resources)!!).assertIsDisplayed()
        capture("spotify-quota")
        compose.runOnIdle { failure.value = HttpFailure(429, "30") }
        compose.onNodeWithText(failure.value.userMessage(resources)!!).assertIsDisplayed()
        capture("spotify-rate-limit")
        compose.runOnIdle { failure.value = HttpFailure(429, "invalid") }
        compose.onNodeWithText(failure.value.userMessage(resources)!!).assertIsDisplayed()
    }

    private fun capture(name: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.executeShellCommand("screencap -p /sdcard/$name.png").use {
            java.io.FileInputStream(it.fileDescriptor).readBytes()
        }
    }
}
