package com.kinderman.pudinzinho.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.kinderman.pudinzinho.core.AlbumPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val artworkAccentCache = LruCache<String, Int>(256)

private fun neutralCardAccent(dark: Boolean) =
    Color(if (dark) 0xFFD8BEC9.toInt() else 0xFF8C6D79.toInt())

/** Derives a per-card luminous accent from its own artwork, independent of the active player track. */
@Composable
internal fun rememberArtworkAccent(imageUrl: String?, drawable: Drawable?, dark: Boolean): Color {
    val key = imageUrl?.takeIf { it.isNotBlank() }?.let { "$it:$dark" }
    val cached = remember(key) { key?.let { artworkAccentCache.get(it) }?.let(::Color) }
    var resolved by remember(key, dark) { mutableStateOf(cached ?: neutralCardAccent(dark)) }
    LaunchedEffect(key, drawable, dark) {
        if (key == null || drawable == null) return@LaunchedEffect
        artworkAccentCache.get(key)?.let { resolved = Color(it); return@LaunchedEffect }
        val extracted = extractArtworkAccent(drawable, dark)
        artworkAccentCache.put(key, extracted)
        resolved = Color(extracted)
    }
    return animateColorAsState(resolved, tween(350), label = "card-accent").value
}

private suspend fun extractArtworkAccent(drawable: Drawable, dark: Boolean): Int =
    withContext(Dispatchers.Default) {
        val sample = drawableToSampleBitmap(drawable)
        try {
            val pixels = IntArray(32 * 32)
            sample.getPixels(pixels, 0, 32, 0, 0, 32, 32)
            val palette = AlbumPalette.fromPixels(pixels, dark)
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(palette.glow, hsl)
            if (hsl[1] < .06f) return@withContext if (dark) 0xFFD0C6CC.toInt() else 0xFF7A6E74.toInt()
            ColorUtils.HSLToColor(floatArrayOf(hsl[0], hsl[1].coerceIn(.35f, .78f), if (dark) .68f else .44f))
        } finally {
            sample.recycle()
        }
    }

private fun drawableToSampleBitmap(drawable: Drawable): Bitmap {
    val raw = (drawable as? BitmapDrawable)?.bitmap
    if (raw != null && !raw.isRecycled) {
        val software = if (raw.config == Bitmap.Config.HARDWARE) {
            requireNotNull(raw.copy(Bitmap.Config.ARGB_8888, false))
        } else raw
        return try { software.scale(32, 32) } finally { if (software !== raw) software.recycle() }
    }
    return createBitmap(32, 32).apply {
        val canvas = Canvas(this)
        drawable.setBounds(0, 0, 32, 32)
        drawable.draw(canvas)
    }
}
