package com.kinderman.pudinzinho.ui.theme

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** API 26 fallback: moving copies -> radial twists -> separable Gaussian, on a small CPU buffer. */
internal suspend fun artworkFrostTexture(
    artwork: Bitmap,
    seconds: Float = 0f,
    width: Int = 96,
    height: Int = 96,
): Bitmap = withContext(Dispatchers.Default) {
    require(width in 1..256 && height in 1..256)
    val side = 96
    val software = if (artwork.config == Bitmap.Config.HARDWARE) {
        requireNotNull(artwork.copy(Bitmap.Config.ARGB_8888, false))
    } else artwork
    val sample = software.scale(side, side)
    val source = IntArray(side * side)
    try {
        sample.getPixels(source, 0, side, 0, 0, side, side)
    } finally {
        if (sample !== software) sample.recycle()
        if (software !== artwork) software.recycle()
    }
    fun mirror(v: Float): Float {
        val wrapped = ((v % 2f) + 2f) % 2f
        return if (wrapped <= 1f) wrapped else 2f - wrapped
    }
    fun cover(x: Float, y: Float, cx: Float, cy: Float, angle: Float, scale: Float): Int {
        val dx = x - cx
        val dy = y - cy
        val u = mirror((dx * cos(angle) - dy * sin(angle)) / scale + .5f) * (side - 1)
        val v = mirror((dx * sin(angle) + dy * cos(angle)) / scale + .5f) * (side - 1)
        return source[v.roundToInt() * side + u.roundToInt()]
    }
    fun mix(a: Int, b: Int, amount: Float): Int {
        fun channel(shift: Int) = ((a shr shift and 255) * (1 - amount) +
            (b shr shift and 255) * amount).roundToInt()
        return Color.rgb(channel(16), channel(8), channel(0))
    }
    fun weight(distance: Float, edge: Float, opacity: Float): Float {
        val q = ((distance - .2f) / (edge - .2f)).coerceIn(0f, 1f)
        return (1 - q * q * (3 - 2 * q)) * opacity
    }
    val t = seconds * .10f
    var pixels = IntArray(width * height)
    val short = minOf(width, height).toFloat()
    for (y in 0 until height) {
        ensureActive()
        for (x in 0 until width) {
            var u = (x - width * .5f) / short
            var v = (y - height * .5f) / short
            repeat(5) { index ->
                val phase = index * 2.39996f
                val cx = cos(phase + t * .31f) * .48f
                val cy = sin(phase - t * .27f) * .48f
                val radius = .65f + .10f * sin(phase + t * .23f)
                val dx = u - cx
                val dy = v - cy
                val distance = hypot(dx, dy)
                if (distance < radius) {
                    val ratio = distance / radius
                    val angle = 1.5f * sin(t * .47f + phase) * ratio * ratio
                    u = cx + dx * cos(angle) - dy * sin(angle)
                    v = cy + dx * sin(angle) + dy * cos(angle)
                }
            }
            var color = cover(u, v, sin(t * .33f) * .18f, cos(t * .29f) * .18f, t * .12f, 1.8f)
            val ax = cos(t * .41f) * .42f
            val ay = sin(t * .37f) * .42f
            val bx = sin(t * .31f + 2f) * .48f
            val by = cos(t * .43f + 2f) * .48f
            color = mix(color, cover(u, v, ax, ay, -t * .19f + 1.5f, 1.25f),
                weight(hypot(u - ax, v - ay), 1.15f, .72f))
            pixels[y * width + x] = mix(color, cover(u, v, bx, by, t * .16f + 3f, 1.4f),
                weight(hypot(u - bx, v - by), 1.05f, .65f))
        }
    }
    val sigma = short * .065f
    val radius = (sigma * 3).roundToInt().coerceAtLeast(1)
    val kernel = FloatArray(radius * 2 + 1) {
        val distance = (it - radius).toFloat()
        exp(-distance * distance / (2 * sigma * sigma))
    }
    val total = kernel.sum()
    for (i in kernel.indices) kernel[i] /= total
    for (horizontal in listOf(true, false)) {
        val output = IntArray(pixels.size)
        for (y in 0 until height) {
            ensureActive()
            for (x in 0 until width) {
                var red = 0f
                var green = 0f
                var blue = 0f
                for (offset in -radius..radius) {
                    val sx = if (horizontal) (x + offset).coerceIn(0, width - 1) else x
                    val sy = if (horizontal) y else (y + offset).coerceIn(0, height - 1)
                    val color = pixels[sy * width + sx]
                    val weight = kernel[offset + radius]
                    red += Color.red(color) * weight
                    green += Color.green(color) * weight
                    blue += Color.blue(color) * weight
                }
                output[y * width + x] = Color.rgb(red.roundToInt(), green.roundToInt(), blue.roundToInt())
            }
        }
        pixels = output
    }
    createBitmap(width, height).apply { setPixels(pixels, 0, width, 0, 0, width, height) }
}
