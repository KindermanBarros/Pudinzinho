package com.kinderman.pudinzinho.ui.games

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.GuessPlayWeek
import com.kinderman.pudinzinho.core.GuessQuestion
import com.kinderman.pudinzinho.core.GuessTrack
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.MomentSelection
import com.kinderman.pudinzinho.core.TwoSidesRound
import com.kinderman.pudinzinho.data.games.GamesState
import com.kinderman.pudinzinho.data.spotify.AlbumArtworkRepository
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GamesScreenTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(ExperimentalCoilApi::class)
    @Test
    fun guessPlayShowsAllThreeCachedCoversWithArtworkServicesOffline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = createTempDirectory(context.cacheDir.toPath(), "guess-covers").toFile()
        val cache = DiskCache.Builder().directory(directory).maxSizeBytes(4_000_000L).build()
        val options = listOf("Entre as luzes", "No teu tempo", "Janela aberta").mapIndexed { index, title ->
            GuessTrack(
                "spotify:track:${index.toString().repeat(22)}",
                title,
                "Clara Vale",
                imageUrl = if (index == 1) "https://i.scdn.co/image/old-cover" else null,
            )
        }
        try {
            val online = AlbumArtworkRepository(
                trackArtwork = { null },
                fetch = { null },
                sdkArtwork = { uri ->
                    val index = options.indexOfFirst { it.uri == uri }
                    context.assets.open("memories/art/${index + 1}.jpg").use {
                        BitmapFactory.decodeStream(it)
                    }
                },
                gameDiskCache = cache,
            )
            runBlocking { options.forEach { checkNotNull(online.loadGameCover(it.uri, it.imageUrl)) } }
            val offline = AlbumArtworkRepository(
                trackArtwork = { throw AssertionError("Unexpected metadata request") },
                fetch = { throw AssertionError("Unexpected image download") },
                gameDiskCache = cache,
            )
            val partnerId = Couple.kinderman.spotifyId
            val week = GuessPlayWeek(
                "2026-W50",
                listOf(GuessQuestion(
                    "test", partnerId, "Qual música tocou nesta semana?", options, options.first().uri,
                )),
            )
            compose.setContent {
                PudinzinhoTheme {
                    Surface(
                        Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        GamesScreen(
                            state = AppUiState(
                                partner = Couple.kinderman,
                                games = GamesState(guessWeeks = listOf(week)),
                            ),
                            nowPlaying = null,
                            actions = GamesActions(loadArtwork = offline::loadGameCover),
                            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                        )
                    }
                }
            }
            compose.onNodeWithText("Quem Deu Play").performClick()
            val covers = compose.onAllNodesWithTag("game-track-artwork", useUnmergedTree = true)
            compose.waitUntil(5_000) { covers.fetchSemanticsNodes().size == 3 }
            options.forEach { compose.onNodeWithText(it.title).assertIsDisplayed() }
            capture("guess-play-cached-covers")
        } finally {
            cache.clear()
        }
    }

    @Test
    fun twoSidesPickerSearchesAndMarksVersesAsSelected() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val artwork = instrumentation.targetContext.assets.open("memories/art/1.jpg").use {
            BitmapFactory.decodeStream(it)
        }
        val nextArtwork = instrumentation.targetContext.assets.open("memories/art/2.jpg").use {
            BitmapFactory.decodeStream(it)
        }
        val track = MusicTrack(
            "spotify:track:${"a".repeat(22)}",
            "Entre as luzes",
            "Clara Vale",
            "Noite acesa",
            180_000L,
        )
        val nextTrack = track.copy(uri = "spotify:track:${"b".repeat(22)}", title = "No teu tempo")
        var search = ""
        var lyricsTrack: MusicTrack? = null
        compose.setContent {
            PudinzinhoTheme {
                Surface(
                    Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    GamesScreen(
                        state = AppUiState(
                            searchResults = listOf(nextTrack),
                            gamePickerResults = listOf(track),
                            twoSidesLyricsTrackUri = track.uri,
                            twoSidesLyrics = LyricsDocument(
                                "Demo",
                                "",
                                listOf(
                                    LyricLine(4_000L, "A janela guarda a luz"),
                                    LyricLine(8_000L, "E a noite passa devagar"),
                                    LyricLine(12_000L, "A rua começa a despertar"),
                                ),
                            ),
                        ),
                        nowPlaying = track,
                        actions = GamesActions(
                            searchTracks = { search = it },
                            loadTwoSidesLyrics = { lyricsTrack = it },
                            loadArtwork = { uri, _ -> if (uri == track.uri) artwork else nextArtwork },
                        ),
                        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                    )
                }
            }
        }
        compose.onNodeWithText("Dois Lados").performClick()
        val choose = compose.onNodeWithText("Escolher música")
        choose.performClick()
        compose.onNodeWithContentDescription("Fechar seletor de músicas").performClick()
        compose.onNodeWithText("Tocando agora").assertDoesNotExist()

        choose.performClick()
        val artworkNodes = compose.onAllNodesWithTag("game-track-artwork", useUnmergedTree = true)
        compose.waitUntil(5_000) { artworkNodes.fetchSemanticsNodes().size >= 2 }
        capture("dois-lados-track-picker")
        compose.onNodeWithText("Buscar música ou artista…").performTextInput("Clara")
        compose.runOnIdle { assertEquals("Clara", search) }
        compose.onNodeWithText("Entre as luzes").performClick()
        compose.runOnIdle {
            assertEquals("", search)
            assertEquals(track, lyricsTrack)
        }
        val verse = compose.onNodeWithText("A janela guarda a luz")
        verse.performScrollTo().assertIsNotSelected().performClick().assertIsSelected()
        compose.onNodeWithText("E a noite passa devagar").assertIsNotSelected()
        capture("dois-lados-verse-picker")
    }

    private fun capture(name: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /sdcard/$name.png")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    }

    @Test fun resolvesArtworkForAVisibleRoundWithoutASavedCover() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val artwork = instrumentation.targetContext.assets.open("memories/art/1.jpg").use {
            BitmapFactory.decodeStream(it)
        }
        val uri = "spotify:track:${"a".repeat(22)}"
        compose.setContent {
            PudinzinhoTheme {
                GamesScreen(
                    state = AppUiState(
                        partner = Couple.kinderman,
                        games = GamesState(twoSidesRounds = listOf(
                            TwoSidesRound("round", uri, "Nossa música", "Nosso artista"),
                        )),
                    ),
                    nowPlaying = null,
                    actions = GamesActions(loadArtwork = { key, _ -> if (key == uri) artwork else null }),
                )
            }
        }
        val artworkNodes = compose.onAllNodesWithTag("game-track-artwork", useUnmergedTree = true)
        val cover = compose.onNodeWithTag("game-track-artwork", useUnmergedTree = true)
        compose.waitUntil(5_000) { artworkNodes.fetchSemanticsNodes().isNotEmpty() }
        cover.assertIsDisplayed()
        instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/games-hub-covers.png")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
        compose.onNodeWithText("Dois Lados").performClick()
        compose.onNodeWithText("Nossa música").assertIsDisplayed()
        compose.waitUntil(5_000) { artworkNodes.fetchSemanticsNodes().isNotEmpty() }
        cover.assertIsDisplayed()
    }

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
