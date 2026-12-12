package com.kinderman.pudinzinho.ui.games

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.MomentSelection
import com.kinderman.pudinzinho.core.TwoSidesRound
import com.kinderman.pudinzinho.data.games.GamesState
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GamesScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun twoSidesHidesPartnerSubmissionBeforeRevealAndShowsOverlapAfterReveal() {
        val k = Couple.kinderman.spotifyId
        val l = Couple.lyndsay.spotifyId
        val waiting = TwoSidesRound("r1", "track:1", "No One Noticed", "The Marías")
            .submit(MomentSelection(l, 20_000L, 40_000L, "Segredo da Lyndsay"))
        val revealed = TwoSidesRound("r2", "track:2", "Ainda Bem", "Marisa Monte")
            .submit(MomentSelection(k, 30_000L, 60_000L, "Meu trecho"))
            .submit(MomentSelection(l, 45_000L, 80_000L, "Nosso trecho"))
        var startedShowMe = false
        compose.setContent {
            PudinzinhoTheme {
                GamesScreen(
                    state = AppUiState(
                        partner = Couple.kinderman,
                        games = GamesState(twoSidesRounds = listOf(waiting, revealed)),
                    ),
                    nowPlaying = null,
                    actions = GamesActions(startShowMe = { startedShowMe = true }),
                )
            }
        }
        compose.onNodeWithText("Dois Lados").performClick()
        compose.onNodeWithText("No One Noticed").assertIsDisplayed()
        compose.onNodeWithText("Segredo da Lyndsay", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Em Sintonia ♡").assertIsDisplayed()
        compose.onNodeWithContentDescription("Todos os jogos").performClick()
        compose.onNodeWithText("Me Mostra Uma").performClick()
        compose.onNodeWithText("Nova rodada (5 perguntas)").performClick()
        compose.runOnIdle { assertTrue(startedShowMe) }
    }
}
