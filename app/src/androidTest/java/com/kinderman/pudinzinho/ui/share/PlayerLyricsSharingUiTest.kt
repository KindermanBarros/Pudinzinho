package com.kinderman.pudinzinho.ui.share

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.kinderman.pudinzinho.core.LyricLine
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.data.spotify.AlbumArtworkRepository
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.player.PlayerScreen
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayerLyricsSharingUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun originalPageSharesFourOriginalLines() = assertSharedCard(translatedPage = false)

    @Test fun translatedPageSharesFourTranslatedLines() = assertSharedCard(translatedPage = true)

    private fun assertSharedCard(translatedPage: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val sent = AtomicReference<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                sent.set(intent.getParcelableExtra(Intent.EXTRA_INTENT))
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        val originalText = listOf("First verse", "Second verse", "Third verse",
            "Fourth verse", "Fifth verse", "Sixth verse")
        val translatedText = listOf("Primeiro verso", "Segundo verso", "Terceiro verso",
            "Quarto verso", "Quinto verso", "Sexto verso")
        fun document(text: List<String>) = LyricsDocument("LRCLIB", text.joinToString("\n"),
            text.mapIndexed { index, line -> LyricLine(1_000L + index * 1_000, line) })
        val track = MusicTrack("spotify:track:sharing", "Nossa música", "Artista", "Álbum", 60_000)
        val cover = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        instrumentation.addMonitor(monitor)
        try {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                PudinzinhoTheme { Surface {
                    PlayerScreen(
                        AppUiState(lyrics = document(originalText), lyricsTrackUri = track.uri,
                            translatedLyrics = document(translatedText)),
                        PlaybackState(track = track, cover = cover, connected = true, paused = true),
                        1_500, {}, {}, {}, {}, {}, {}, {},
                    )
                } }
            }
            compose.mainClock.advanceTimeBy(1_000)
            if (translatedPage) {
                compose.onNodeWithTag("lyrics-pager").performTouchInput { swipeLeft() }
                compose.mainClock.advanceTimeBy(1_000)
                compose.onNodeWithText("Primeiro verso").assertIsDisplayed()
            }
            compose.onNodeWithContentDescription("Compartilhar música e imagem").performClick()
            compose.waitUntil(10_000) { sent.get() != null }
            val intent = requireNotNull(sent.get())
            assertEquals(Intent.ACTION_SEND, intent.action)
            assertEquals("image/png", intent.type)
            val uri = requireNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            val actual = requireNotNull(context.contentResolver.openInputStream(uri).use {
                BitmapFactory.decodeStream(it)
            })
            val excerpt = if (translatedPage) {
                "Primeiro verso\nSegundo verso\nTerceiro verso\nQuarto verso"
            } else {
                "First verse\nSecond verse\nThird verse\nFourth verse"
            }
            val expectedUri = runBlocking {
                LyricCardSharing.export(context, track, cover, excerpt,
                    AlbumArtworkRepository({ null }, { null }))
            }
            val expected = requireNotNull(context.contentResolver.openInputStream(expectedUri).use {
                BitmapFactory.decodeStream(it)
            })
            try {
                assertTrue("Shared PNG must contain four lines from the active lyrics page",
                    actual.sameAs(expected))
                PlatformTestStorageRegistry.getInstance().openOutputFile(
                    "screenshots/shared-${if (translatedPage) "translation" else "original"}-four-lines.png"
                ).use { actual.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                actual.recycle()
                expected.recycle()
            }
            val holdMs = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")
                ?.toLongOrNull()?.coerceIn(0, 45_000) ?: 0
            if (holdMs > 0) Thread.sleep(holdMs)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }
}
