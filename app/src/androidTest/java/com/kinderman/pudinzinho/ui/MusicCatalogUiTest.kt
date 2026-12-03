package com.kinderman.pudinzinho.ui

import androidx.compose.material3.Surface
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.data.MusicCollection
import com.kinderman.pudinzinho.data.MusicPlaylist
import com.kinderman.pudinzinho.data.MusicTrack
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MusicCatalogUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun catalogSupportsCollectionsRepeatedTracksPlaybackAndPagination() {
        val track = MusicTrack("spotify:track:abc", "Nossa música", "Artista", "Álbum", 180000)
        var selected: MusicCollection? = null
        var played: String? = null
        var more = false
        compose.setContent {
            PudinzinhoTheme {
                Surface {
                    SearchScreen(AppUiState(partner = Couple.kinderman, restoring = false,
                        collection = MusicCollection.Saved, searchResults = listOf(track, track), nextCursor = "2"),
                        {}, { played = it }, {}, { selected = it }, { more = true }, {})
                }
            }
        }
        compose.onAllNodesWithText("Nossa música").assertCountEquals(2)
        compose.onAllNodesWithText("Nossa música")[0].performClick()
        compose.runOnIdle { assertEquals(track.uri, played) }
        compose.onNodeWithText("Carregar mais músicas").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(more) }
        compose.onNodeWithText("Seu top").performClick()
        compose.runOnIdle { assertEquals(MusicCollection.Top, selected) }
    }

    @Test fun savedLikesDefaultAndSharedToggleAndTrackMenu() {
        val track = MusicTrack("spotify:track:abc", "Faixa", "Artista", "Álbum", 1000)
        var shared = false
        var queued: MusicTrack? = null
        assertEquals(MusicCollection.Saved, AppUiState().collection)
        compose.setContent {
            PudinzinhoTheme {
                Surface {
                    SearchScreen(AppUiState(partner = Couple.kinderman, searchResults = listOf(track)),
                        {}, {}, {}, {}, {}, {}, shared = { shared = it }, addQueue = { queued = it })
                }
            }
        }
        compose.onNodeWithText("Nossas").performClick()
        compose.runOnIdle { assertTrue(shared) }
        compose.onNodeWithContentDescription("Opções de Faixa").performClick()
        compose.onNodeWithText("Adicionar à fila do Spotify").performClick()
        compose.runOnIdle { assertEquals(track, queued) }
    }

    @Test fun playlistHasSeparateBrowseAndPlayActions() {
        val playlist = MusicPlaylist("a".repeat(22), "spotify:playlist:${"a".repeat(22)}", "Nós dois", null, true, "Lyndsay")
        var opened: MusicPlaylist? = null
        compose.setContent {
            PudinzinhoTheme {
                Surface {
                    TogetherScreen(AppUiState(partner = Couple.kinderman, restoring = false, playlists = listOf(playlist)),
                        {}, {}, {}, {}, { opened = it })
                }
            }
        }
        compose.onNodeWithText("Ver músicas").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(playlist, opened) }
        compose.onNodeWithText("Ouvir").assertExists()
    }

    @Test fun playerCollapsesToSongTitleOnScrollDownAndExpandsBackAtTop() {
        val track = MusicTrack("spotify:track:abc", "Nossa música favorita", "Artista", "Álbum", 180_000)
        val lines = (1..30).map { com.kinderman.pudinzinho.core.LyricLine(it * 5_000L, "Verso número $it da nossa canção") }
        val lyrics = com.kinderman.pudinzinho.core.LyricsDocument("LRCLIB", lines.joinToString("\n") { it.text }, lines)
        var clickedPosition: Long? = null
        compose.setContent {
            PudinzinhoTheme {
                Surface {
                    PlayerScreen(
                        state = AppUiState(partner = Couple.kinderman, restoring = false, lyrics = lyrics, lyricOffsetMs = 500L, canControlWebPlayback = true, canWebSeek = true),
                        playback = com.kinderman.pudinzinho.data.PlaybackState(connected = true, canSeek = true, track = track, paused = true),
                        positionMs = 0L,
                        toggle = {}, previous = {}, next = {}, seek = {}, adjustOffset = {}, retryLyrics = {}, reconnect = {},
                        onLyricClick = { clickedPosition = it },
                    )
                }
            }
        }
        compose.onNodeWithText("Nossa música favorita").assertIsDisplayed()
        compose.onNodeWithText("Abrir no Spotify").assertDoesNotExist()
        compose.onNodeWithText("Mostrar controles").performClick()
        compose.onNodeWithText("Abrir no Spotify").assertIsDisplayed()

        compose.onNodeWithText("Verso número 2 da nossa canção").performClick()
        compose.runOnIdle { assertEquals(9_500L, clickedPosition) }

        compose.onNodeWithText("Verso número 3 da nossa canção").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithText("Nossa música favorita").assertIsDisplayed()
        compose.onNodeWithText("Abrir no Spotify").assertDoesNotExist()

        repeat(3) {
            compose.onAllNodes(hasText("Verso número ", substring = true))[0].performTouchInput { swipeDown() }
            compose.waitForIdle()
        }
        compose.onNodeWithText("Abrir no Spotify").assertIsDisplayed()
    }
}
