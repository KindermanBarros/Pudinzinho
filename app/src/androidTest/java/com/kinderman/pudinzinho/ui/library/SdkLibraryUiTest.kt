package com.kinderman.pudinzinho.ui.library

import androidx.compose.material3.Surface
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.io.PlatformTestStorageRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.data.spotify.SdkListeningState
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import com.spotify.protocol.types.ListItem
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SdkLibraryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun localHistoryShowsAlbumAndDurationWithoutRequests() {
        val song = ListeningPlay("spotify:track:${"a".repeat(22)}", "Our song",
            listOf("Artist"), 1000, 181_000, album = "Our album")
        var reads = 0
        compose.setContent { PudinzinhoTheme { Surface {
            SdkLibraryScreen(AppUiState(sdkListening = SdkListeningState(history = listOf(song))),
                false, {}, { _, _ -> reads++ }, {}, {}, {})
        } } }
        val recent = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.sdk_local_recent)
        compose.onNodeWithText(recent).performScrollTo().performClick()
        compose.onNodeWithTag("sdk-music-lists").performScrollToNode(hasText("Our song"))
        compose.onNodeWithText("Our album").assertIsDisplayed()
        compose.onNodeWithText("3:01").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, reads) }
        val holdMs = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")
            ?.toLongOrNull()?.coerceIn(0, 30_000) ?: 0
        if (holdMs > 0) Thread.sleep(holdMs)
        PlatformTestStorageRegistry.getInstance()
            .openOutputFile("screenshots/frosted-library-local.png").use { out ->
                compose.onRoot().captureToImage().asAndroidBitmap()
                    .compress(Bitmap.CompressFormat.PNG, 100, out)
            }
    }

    @Test fun queueOpensTheUnifiedEditorWithoutRequiringWebLogin() {
        var opened = false
        var browsedWeb = false
        compose.setContent { PudinzinhoTheme { Surface {
            SdkLibraryScreen(AppUiState(), false, {}, { _, _ -> }, {}, {}, {},
                browseWeb = { source ->
                    if (source == com.kinderman.pudinzinho.data.spotify.MusicCollection.Queue) opened = true
                }, webContent = { browsedWeb = true })
        } } }
        openHubItem(R.string.queue_title)
        compose.runOnIdle { assertTrue(opened); assertFalse(browsedWeb) }
    }

    @Test fun localMusicCanBeFilteredAndPlayedWithoutAnyAccountOrSdkRead() {
        val song = ListeningPlay("spotify:track:${"a".repeat(22)}", "Our song", listOf("Artist"), 1000, 60_000)
        var played: String? = null
        var reads = 0
        compose.setContent { PudinzinhoTheme { Surface {
            SdkLibraryScreen(AppUiState(sdkListening = SdkListeningState(history = listOf(song,
                song.copy(trackUri = "spotify:track:${"b".repeat(22)}", title = "Other", playedAtMs = 2000)))),
                false, { played = it }, { _, _ -> reads++ }, {}, {}, {})
        } } }
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.sdk_filter_history)
        openHubItem(R.string.library_tab_history)
        compose.onNodeWithText(label).performTextInput("Our")
        compose.onNodeWithText("Our song").assertIsDisplayed()
        compose.onNodeWithText("Other").assertDoesNotExist()
        compose.onNodeWithText("Our song").performClick()
        compose.runOnIdle { assertEquals(song.trackUri, played); assertEquals(0, reads) }
        compose.onNodeWithText("Conectar meu Spotify").assertDoesNotExist()
    }

    @Test fun sdkFoldersAndPlayableItemsUseSdkCallbacks() {
        val folder = ListItem("folder", "spotify:playlist:${"a".repeat(22)}", null, "Folder", "", false, true)
        val song = ListItem("song", "spotify:track:${"b".repeat(22)}", null, "Song", "Artist", true, false)
        var parent: ListItem? = null
        var played: ListItem? = null
        var reads = 0
        compose.setContent { PudinzinhoTheme { Surface {
            SdkLibraryScreen(AppUiState(sdkContent = listOf(folder, song)), true, {},
                { item, _ -> parent = item; reads++ }, { played = it }, {}, {})
        } } }
        compose.onNodeWithText("No Spotify").performClick()
        compose.onNodeWithTag("sdk-music-lists").performScrollToNode(hasText("Folder"))
        compose.onNodeWithText("Folder").performClick()
        compose.runOnIdle { assertEquals(folder, parent); assertEquals(1, reads) }
        compose.onNodeWithTag("sdk-music-lists").performScrollToNode(hasText("Song"))
        compose.onNodeWithText("Song").performClick()
        compose.runOnIdle { assertEquals(song, played) }
    }

    @Test fun authenticatedUserCanOpenCurtidasPlaylistsAndDiscover() {
        var webRendered = false
        var playlistsLoaded = false
        compose.setContent { PudinzinhoTheme { Surface {
            SdkLibraryScreen(
                state = AppUiState(partner = com.kinderman.pudinzinho.core.Couple.kinderman),
                connected = false,
                play = {},
                content = { _, _ -> },
                playContent = {},
                connect = {},
                webLibrary = {},
                loadPlaylists = { playlistsLoaded = true },
                webContent = { webRendered = true; androidx.compose.material3.Text("web-curtidas") },
            )
        } } }
        openHubItem(R.string.library_hub_likes)
        compose.onNodeWithText("web-curtidas").assertIsDisplayed()
        compose.runOnIdle { assertTrue(webRendered) }
        backToHub()
        openHubItem(R.string.library_tab_playlists)
        compose.runOnIdle { assertTrue(playlistsLoaded) }
        backToHub()
        openHubItem(R.string.library_tab_discover)
        compose.onNodeWithText("De volta à nossa história").assertIsDisplayed()
    }

    private fun openHubItem(label: Int) {
        val title = InstrumentationRegistry.getInstrumentation().targetContext.getString(label)
        compose.onNodeWithTag("library-hub").performScrollToNode(hasText(title))
        compose.onNodeWithText(title).assertIsEnabled().performClick()
    }

    private fun backToHub() {
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.library_back_hub)
        compose.onNodeWithContentDescription(label).performClick()
    }
}
