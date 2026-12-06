package com.kinderman.pudinzinho.ui.player

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.ui.state.LyricsContributionState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LyricsContributionUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun editingAndReviewDoNotSubmitUntilTheExplicitSubmitAction() {
        var submissions = 0
        compose.setContent {
            var state by remember { mutableStateOf(LyricsContributionState(
                MusicTrack("spotify:track:fixture", "Song", "Artist", "Album", 10_000),
            )) }
            PudinzinhoTheme {
                LyricsContributionDialog(state,
                    edit = { state = state.copy(draft = it, reviewing = false) },
                    review = { state = state.copy(reviewing = true) },
                    submit = { submissions++; state = state.copy(published = true) }, close = {})
            }
        }
        compose.onNode(hasSetTextAction() and hasText("Letra")).performTextInput("Our words")
        compose.onNodeWithText("Revisar letra").performClick()
        compose.runOnIdle { assertEquals(0, submissions) }
        compose.onNodeWithText("Our words").assertIsDisplayed()
        compose.onNodeWithText("Editar").performClick()
        compose.onNodeWithText("Revisar letra").performClick()
        compose.onNodeWithText("Enviar e sincronizar").performClick()
        compose.runOnIdle { assertEquals(1, submissions) }
        compose.onNodeWithText("Letra enviada ao LRCLIB").assertIsDisplayed()
    }
}
