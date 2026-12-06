package com.kinderman.pudinzinho.ui.floating

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.ScrollView
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import com.kinderman.pudinzinho.core.TimedLyricsText
import com.kinderman.pudinzinho.core.LyricLine
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.platform.io.PlatformTestStorageRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FloatingLyricsViewTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var view: FloatingLyricsView
    private var minimized by mutableStateOf(false)
    private var expanded by mutableStateOf(false)
    private var full = false
    private var moves = 0
    private var resizes = 0
    private var scales = 0
    private var closes = 0

    private fun show(dark: Boolean = true) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("pudinzinho_preferences", 0)
        val prior = prefs.all["dark"] as? Boolean
        prefs.edit().putBoolean("dark", dark).commit()
        try {
            compose.setContent {
                Box(Modifier.size(if (minimized) 64.dp else 340.dp,
                    if (minimized) 64.dp else if (expanded) 560.dp else 380.dp).testTag("floating-window")) {
                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
                        FloatingLyricsView(ctx,
                            onMove = { _, _ -> moves++ },
                            onResize = { _, _, _ -> resizes++ },
                            onScale = { _, _ -> scales++ }, onGestureEnd = {},
                            onMinimize = { minimized = !minimized; update() },
                            onExpand = { expanded = !expanded; update() },
                            onMode = { full = !full; update() }, onClose = { closes++ })
                            .also { view = it; update() }
                    })
                }
            }
            compose.waitForIdle()
        } finally {
            if (prior == null) prefs.edit().remove("dark").commit()
            else prefs.edit().putBoolean("dark", prior).commit()
        }
    }

    private fun update() {
        view.setMode(minimized, expanded, full)
        view.render("Nossa música", "Nós duas", "Um pouquinho de nós,\nem cada verso.", true)
    }

    @Test fun minimizeRestoreExpandAndFullLyricsHaveCompactAccessibleControls() {
        show()
        capture("floating-default")
        compose.runOnIdle {
            val lyrics = descendants(view).filterIsInstance<TextView>()
                .first { it.text.contains("Um pouquinho") }
            val defaultSize = lyrics.textSize
            action("Expandir letra").performClick()
            assertTrue(lyrics.textSize > defaultSize)
            assertTrue(expanded)
            action("Letra completa").performClick()
            assertTrue(full)
        }
        capture("floating-expanded")
        compose.runOnIdle {
            action("Minimizar letra").performClick()
            assertTrue(minimized)
            assertEquals(View.VISIBLE, action("Mostrar letra").visibility)
        }
        capture("floating-bubble")
        compose.runOnIdle {
            action("Mostrar letra").performClick()
            assertTrue(!minimized)
            action("Reduzir letra").performClick()
            assertTrue(!expanded)
        }
    }

    @Test fun headerDragAndEdgeResizeDoNotConfuseBubbleTap() {
        show()
        compose.runOnIdle {
            gesture(50f, 35f, 100f, 80f)
            assertTrue(moves > 0)
            gesture(view.width - 2f, view.height / 2f, view.width + 45f, view.height / 2f)
            assertTrue(resizes > 0)
            action("Minimizar letra").performClick()
            gesture(20f, 20f, 70f, 70f)
            assertTrue(minimized)
            gesture(20f, 20f, 20f, 20f)
            assertTrue(!minimized)
        }
    }

    @Test fun pinchResizesInsteadOfTriggeringTheLyricsMode() {
        show()
        compose.runOnIdle {
            val now = SystemClock.uptimeMillis()
            fun send(action: Int, distance: Float, time: Long) {
                val count = if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP) 1 else 2
                val properties = Array(count) { i -> MotionEvent.PointerProperties().apply {
                    id = i; toolType = MotionEvent.TOOL_TYPE_FINGER
                } }
                val coords = Array(count) { i -> MotionEvent.PointerCoords().apply {
                    x = view.width / 2f + if (i == 0) -distance else distance
                    y = view.height / 2f
                    pressure = 1f; size = 1f
                } }
                val event = MotionEvent.obtain(now, now + time, action, count, properties, coords,
                    0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
            }
            send(MotionEvent.ACTION_DOWN, 35f, 0)
            send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 35f, 20)
            send(MotionEvent.ACTION_MOVE, 100f, 60)
            send(MotionEvent.ACTION_MOVE, 160f, 100)
            send(MotionEvent.ACTION_MOVE, 220f, 140)
            send(MotionEvent.ACTION_MOVE, 280f, 180)
            send(MotionEvent.ACTION_MOVE, 320f, 220)
            send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 320f, 240)
            send(MotionEvent.ACTION_UP, 320f, 260)
            assertTrue(scales > 0)
            assertTrue(!full)
        }
    }

    @Test fun fullLyricsHighlightAndFollowTheActiveVerseIncludingSeekBackwards() {
        show()
        val text = TimedLyricsText.from((0..35).map { LyricLine(it * 1000L, "Verso $it da nossa música") })
        lateinit var verse: TextView
        lateinit var scroll: ScrollView
        val active = requireNotNull(text.ranges[20])
        compose.runOnIdle {
            full = true
            update()
            view.render("Nossa música", "Nós duas", text.text, true, active)
            verse = descendants(view).filterIsInstance<TextView>().first { it.text.toString() == text.text }
            scroll = verse.parent as ScrollView
            val spans = verse.text as Spanned
            val highlight = spans.getSpans(0, spans.length, ForegroundColorSpan::class.java).last()
            assertEquals(active.first, spans.getSpanStart(highlight))
            assertEquals(active.last + 1, spans.getSpanEnd(highlight))
        }
        compose.waitUntil(5_000) {
            val layout = verse.layout
            layout != null && scroll.scrollY > 0 &&
                layout.getLineTop(layout.getLineForOffset(active.first)) - scroll.scrollY < scroll.height / 2
        }
        capture("floating-full-follow")
        compose.runOnIdle {
            view.render("Nossa música", "Nós duas", text.text, false, text.ranges[0])
            val spans = verse.text as Spanned
            val highlight = spans.getSpans(0, spans.length, ForegroundColorSpan::class.java).single()
            assertEquals(0, spans.getSpanStart(highlight))
        }
        compose.waitUntil(5_000) { scroll.scrollY == 0 }
    }

    @Test fun closeButtonIsSeparateFromMinimizeAndDeactivation() {
        show()
        compose.runOnIdle {
            action("Fechar janela").performClick()
            assertEquals(1, closes)
            assertTrue(!minimized)
            assertTrue(descendants(view).none { it.contentDescription == "Desativar letra flutuante" })
        }
    }

    @Test fun lightPaletteScreenshot() {
        show(dark = false)
        capture("floating-light")
    }

    @Test fun wordByWordFillAndIdleOpacityKeepLyricsFullAlpha() {
        show()
        compose.runOnIdle {
            view.render("Nossa música", "Nós duas", "Um pouquinho de nós", true, charProgress = 5f)
            val lyrics = descendants(view).filterIsInstance<TextView>()
                .first { it.text.contains("Um pouquinho") }
            val spanned = lyrics.text as Spanned
            val colorSpans = spanned.getSpans(0, spanned.length, ForegroundColorSpan::class.java)
            assertEquals(1, colorSpans.size)
            assertEquals(0, spanned.getSpanStart(colorSpans.first()))
            assertEquals(5, spanned.getSpanEnd(colorSpans.first()))

            view.setIdleForTest(true)
            assertEquals(0.2f, view.currentChromeAlphaForTest(), 0.01f)
            assertEquals(1f, lyrics.alpha, 0.01f)
            assertEquals(51, view.background?.alpha)

            gesture(40f, 40f, 40f, 40f)
            assertEquals(1f, lyrics.alpha, 0.01f)
        }
    }

    private fun action(description: String) = descendants(view)
        .first { it.contentDescription?.toString() == description }

    private fun descendants(root: View): List<View> = listOf(root) +
        if (root is ViewGroup) (0 until root.childCount).flatMap { descendants(root.getChildAt(it)) }
        else emptyList()

    private fun gesture(x: Float, y: Float, endX: Float, endY: Float) {
        val now = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP).forEachIndexed { i, action ->
            val event = MotionEvent.obtain(now, now + i * 40L, action,
                if (i == 0) x else endX, if (i == 0) y else endY, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        PlatformTestStorageRegistry.getInstance().openOutputFile("screenshots/$name.png").use { output ->
            compose.onNodeWithTag("floating-window").captureToImage().asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }
}
