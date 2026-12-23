package com.kinderman.pudinzinho.ui.library

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.Modifier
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

    @Test fun switchingContextAndClearingRequireConfirmation() {
        var applied = false
        var cleared = false
        val session = PlaybackSession(
            entries = listOf(QueueEntry("one", uri), QueueEntry("two", uri)),
            currentId = "one",
        )
        compose.setContent {
            PudinzinhoTheme {
                QueueEditor(AppUiState(queueReady = true, queueSession = session,
                    queueActivation = true, queueTracks = mapOf(uri to track)), track,
                    QueueActions(play = { applied = true }, clear = { cleared = true }))
            }
        }
        compose.onNodeWithText("Usar playlist privada").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(false, applied) }
        compose.onNodeWithText("Ativar playlist").performClick()
        compose.runOnIdle { assertEquals(true, applied) }
        compose.onNodeWithText("Limpar próximas").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(false, cleared) }
        compose.onNodeWithText("Limpar").performClick()
        compose.runOnIdle { assertEquals(true, cleared) }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun privatePlaylistSeparatesObservedTracksFromTheRemainingContext() {
        val songs = listOf("Fica mais um pouco", "Luz de dezembro", "Maré baixa", "Sem pressa", "Perto de casa")
            .mapIndexed { index, title ->
                track.copy(uri = "spotify:track:" + ('a' + index).toString().repeat(22), title = title,
                    artist = if (index % 2 == 0) "Céu de Papel" else "Mar do Sul")
            }
        val session = PlaybackSession(
            entries = songs.mapIndexed { i, song -> QueueEntry("song$i", song.uri) },
            currentId = "song0", source = "Fila - Pudinzinho", confirmedRevision = 0,
        )
        compose.setContent {
            PudinzinhoTheme {
                ModalBottomSheet(onDismissRequest = {},
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                    QueueEditor(AppUiState(queueReady = true, queueSession = session,
                        queueTracks = songs.associateBy { it.uri }, queueObservedCount = 2),
                        songs.first(), QueueActions(), Modifier.fillMaxHeight(0.85f))
                }
            }
        }
        compose.onNodeWithText("Próximas no Spotify").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Continuação da playlist").performScrollTo().assertIsDisplayed()
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("captureQueue") == "true") {
            Thread.sleep(5000)
        }
    }
}
