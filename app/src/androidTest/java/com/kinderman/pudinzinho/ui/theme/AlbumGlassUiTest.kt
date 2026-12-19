package com.kinderman.pudinzinho.ui.theme

import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.WebPlayback

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.kinderman.pudinzinho.MainActivity
import com.kinderman.pudinzinho.PudinzinhoApplication
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs

class AlbumGlassUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val files = mutableListOf<File>()

    @Before fun dismissOptionalMediaPrompt() {
        val dismiss = compose.onAllNodesWithText("Agora não")
        if (dismiss.fetchSemanticsNodes().isNotEmpty()) dismiss[0].performClick()
    }

    @Test fun artworkFrostUsesRealCoverBehindPlayer() {
        val container = (compose.activity.application as PudinzinhoApplication).container
        val cover = File(compose.activity.cacheDir, "frost-reference.jpg")
        compose.activity.assets.open("memories/art/1.jpg").use { input ->
            cover.outputStream().use { input.copyTo(it) }
        }
        files += cover
        val track = MusicTrack("spotify:track:${"c".repeat(22)}", "Frost reference", "Album artwork",
            "Frost album", 180_000, android.net.Uri.fromFile(cover).toString())
        compose.runOnIdle {
            container.player.applyWebPlayback(WebPlayback(track, false, 1000, null,
                SystemClock.elapsedRealtime()), container.player.revision)
        }
        compose.onNodeWithTag("mini-player").performClick()
        compose.onNodeWithContentDescription("Capa de Frost album").assertIsDisplayed()
        compose.waitUntil(10_000) {
            val image = compose.onNodeWithTag("album-background").captureToImage().asAndroidBitmap()
            val colors = (1..8).map { image.getPixel(image.width / 2, image.height * it / 10) }
            colors.distinct().size > 4
        }
        capture("player-artwork-frost")
    }

    @After fun cleanup() {
        compose.runOnIdle {
            (compose.activity.application as PudinzinhoApplication).container.player.clear()
        }
        files.forEach { it.delete() }
    }

    @Test fun miniPlayerKeepsTheSongAfterTheActivityLeavesAndRegainsFocus() {
        val container = (compose.activity.application as PudinzinhoApplication).container
        val track = MusicTrack("spotify:track:${"d".repeat(22)}", "Focus test song", "Artist", "Album", 90_000)
        compose.runOnIdle {
            container.player.applyWebPlayback(WebPlayback(track, false, 12_000, null,
                SystemClock.elapsedRealtime()), container.player.revision)
        }
        compose.onNodeWithTag("mini-player").assertIsDisplayed()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.runOnIdle { container.player.applyWebPlayback(null, container.player.revision) }
        compose.onNodeWithTag("mini-player").assertIsDisplayed()
        compose.onNode(hasTestTag("mini-player") and hasText(track.title)).assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /sdcard/mini-player-focus-restored.png")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    }

    @Test fun albumColorsContinueBehindCompactNavigationAndFixedHeaderKeepsAllActions() {
        val context = compose.activity
        val container = (context.application as PudinzinhoApplication).container
        fun artwork(name: String, color: Int): String {
            val file = File(context.cacheDir, "$name.png")
            val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            files += file
            return android.net.Uri.fromFile(file).toString()
        }
        val warm = MusicTrack("spotify:track:${"a".repeat(22)}", "Nossa música", "Nós duas",
            "Álbum quente", 180_000, artwork("warm-cover", Color.rgb(215, 35, 35)))
        compose.runOnIdle {
            container.player.applyWebPlayback(WebPlayback(warm, false, 1000, null,
                SystemClock.elapsedRealtime()), container.player.revision)
        }
        waitForTone(warm = true)
        capture("mini-player-glass")
        compose.onNodeWithTag("mini-player").performClick()
        compose.onNodeWithText("pudinzinho").assertDoesNotExist()
        compose.onNodeWithContentDescription("Capa de Álbum quente").assertIsDisplayed()
        compose.onNode(hasContentDescription("Configurações") and hasAnyAncestor(hasTestTag("player-header")))
            .assertIsDisplayed()
        compose.onNode(hasContentDescription("Compartilhar música e imagem") and hasAnyAncestor(hasTestTag("player-header")))
            .assertIsDisplayed()
        val navigation = compose.onNodeWithTag("main-navigation").fetchSemanticsNode().boundsInRoot
        assertTrue(abs(navigation.height / context.resources.displayMetrics.density - 56f) < 1f)
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val before = image.getPixel(2, navigation.top.toInt() + 4)
        val after = image.getPixel(2, navigation.bottom.toInt() - 4)
        assertTrue(abs(Color.red(before) - Color.red(after)) + abs(Color.green(before) - Color.green(after)) +
            abs(Color.blue(before) - Color.blue(after)) < 24)
        if (navigation.bottom.toInt() + 4 < image.height) {
            val aboveSystem = image.getPixel(2, navigation.bottom.toInt() - 4)
            val belowSystem = image.getPixel(2, navigation.bottom.toInt() + 4)
            assertTrue(abs(Color.red(aboveSystem) - Color.red(belowSystem)) +
                abs(Color.green(aboveSystem) - Color.green(belowSystem)) +
                abs(Color.blue(aboveSystem) - Color.blue(belowSystem)) < 24)
        }
        capture("player-album-warm")
        val cool = warm.copy(uri = "spotify:track:${"b".repeat(22)}", album = "Álbum frio",
            imageUrl = artwork("cool-cover", Color.rgb(35, 55, 215)))
        compose.runOnIdle {
            container.player.applyWebPlayback(WebPlayback(cool, false, 1000, null,
                SystemClock.elapsedRealtime()), container.player.revision)
        }
        waitForTone(warm = false)
        compose.onNodeWithContentDescription("Capa de Álbum frio").assertIsDisplayed()
        capture("player-album-cool")
    }

    private fun waitForTone(warm: Boolean) {
        compose.waitUntil(10_000) {
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val color = image.getPixel(2, image.height / 2)
            // Material surfaces retain the hue at low saturation for foreground contrast.
            if (warm) Color.red(color) > Color.blue(color) + 3
            else Color.blue(color) > Color.red(color) + 3
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        PlatformTestStorageRegistry.getInstance().openOutputFile("screenshots/$name.png").use { output ->
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }
}
