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
}
