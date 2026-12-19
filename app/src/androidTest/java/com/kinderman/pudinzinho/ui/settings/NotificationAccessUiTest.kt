package com.kinderman.pudinzinho.ui.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NotificationAccessUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun settingsLetsTheUserEnableAccessAndShowsTheUpdatedStatus() {
        val enabled = mutableStateOf(false)
        var opened = false
        compose.setContent {
            PudinzinhoTheme {
                SettingsScreen(
                    AppUiState(), true, {}, {}, {}, {},
                    notificationAccessEnabled = enabled.value,
                    onNotificationAccessSettings = { opened = true },
                )
            }
        }
        compose.onNodeWithText("Ativar acesso às notificações").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(opened)
            enabled.value = true
        }
        compose.onNodeWithText("Acesso às notificações ativado").performScrollTo().assertIsDisplayed()
    }
}
