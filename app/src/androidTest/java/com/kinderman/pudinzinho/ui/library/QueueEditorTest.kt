package com.kinderman.pudinzinho.ui.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kinderman.pudinzinho.core.PlaybackSession
import com.kinderman.pudinzinho.core.QueueEntry
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class QueueEditorTest {
    @get:Rule val compose = createComposeRule()
    private val uri = "spotify:track:" + "a".repeat(22)
    private val track = MusicTrack(uri, "Mesma música", "Artista", "Álbum", 180_000)

    @Test
    fun duplicateOccurrencesHaveIndependentRemoveActions() {
        var removed = emptySet<String>()
        val session = PlaybackSession(entries = listOf(QueueEntry("one", uri), QueueEntry("two", uri)))
        compose.setContent {
            PudinzinhoTheme {
                QueueEditor(AppUiState(queueReady = true, queueSession = session,
                    queueTracks = mapOf(uri to track)), null,
                    QueueActions(remove = { removed = it }))
            }
        }
        compose.onNodeWithTag("queue-entry-one").assertIsDisplayed()
        compose.onNodeWithTag("queue-entry-two").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remover ocorrência 2: Mesma música").performClick()
        compose.runOnIdle { assertEquals(setOf("two"), removed) }
    }

    @Test
    fun emptyQueueOffersTheCurrentSongAndFailureOffersRetry() {
        var added = false
        compose.setContent {
            PudinzinhoTheme {
                QueueEditor(AppUiState(queueReady = true), track,
                    QueueActions(addCurrent = { added = true }))
            }
        }
        compose.onNodeWithText("Sua fila está vazia").assertIsDisplayed()
        compose.onNodeWithText("Adicionar música atual").performClick()
        compose.runOnIdle { assertEquals(true, added) }
    }

    @Test
    fun failedSynchronizationRetainsEditableEntriesAndRetry() {
        var retry = false
        compose.setContent {
            PudinzinhoTheme {
                QueueEditor(AppUiState(queueReady = true,
                    queueSession = PlaybackSession(entries = listOf(QueueEntry("one", uri)),
                        error = "Sem conexão"), queueTracks = mapOf(uri to track)), null,
                    QueueActions(retry = { retry = true }))
            }
        }
        compose.onNodeWithText("Sem conexão").assertIsDisplayed()
        compose.onNodeWithText("Tentar novamente").performClick()
        compose.runOnIdle { assertEquals(true, retry) }
        compose.onNodeWithTag("queue-entry-one").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sourceLabelAndSavePlaylistActionAreExposed() {
        var saved = false
        val session = PlaybackSession(
            entries = listOf(QueueEntry("one", uri)),
            currentId = "one",
            source = "Curtidas",
        )
        compose.setContent {
            PudinzinhoTheme {
                QueueEditor(
                    AppUiState(queueReady = true, queueSession = session, queueTracks = mapOf(uri to track)),
                    track,
                    QueueActions(savePlaylist = { saved = true }),
                )
            }
        }
        compose.onNodeWithText("Origem: Curtidas").assertIsDisplayed()
        compose.onNodeWithText("Salvar playlist").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, saved) }
    }
}
