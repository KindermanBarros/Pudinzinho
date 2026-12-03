package com.kinderman.pudinzinho.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Opaque ambient tones constrained for the app's light or dark foreground text. */
data class AlbumPalette(val top: Int, val bottom: Int, val glow: Int) {
    companion object {
        fun fromPixels(pixels: IntArray, dark: Boolean): AlbumPalette {
            val buckets = mutableMapOf<Int, Double>()
            pixels.filter { it ushr 24 >= 128 }.forEach { color ->
                val r = color shr 16 and 255
                val g = color shr 8 and 255
                val b = color and 255
                val saturation = (max(r, max(g, b)) - min(r, min(g, b))) / 255.0
                val key = (r shr 4 shl 8) or (g shr 4 shl 4) or (b shr 4)
                buckets[key] = (buckets[key] ?: 0.0) + 1 + saturation * 2
            }
            fun rgb(key: Int) = opaque((key shr 8 and 15) * 16 + 8,
                (key shr 4 and 15) * 16 + 8, (key and 15) * 16 + 8)
            val ordered = buckets.entries.sortedByDescending { it.value }
            val dominant = ordered.firstOrNull()?.key?.let(::rgb) ?: 0xFF71364D.toInt()
            val secondary = ordered.drop(1).maxByOrNull { entry ->
                val color = rgb(entry.key)
                val distance = listOf(16, 8, 0).sumOf { shift ->
                    val delta = (dominant shr shift and 255) - (color shr shift and 255)
                    delta * delta
                }
                distance * entry.value
            }?.key?.let(::rgb) ?: dominant
            fun tone(color: Int, strength: Double): Int {
                if (!dark) return mix(color, 0xFFFFFFFF.toInt(), strength)
                var result = mix(0xFF090709.toInt(), color, strength)
                while (luminance(result) > .07) result = mix(0xFF000000.toInt(), result, .9)
                return result
            }
            return if (dark) AlbumPalette(tone(dominant, .5), tone(dominant, .85), tone(secondary, .75))
            else AlbumPalette(tone(dominant, .94), tone(dominant, .92), tone(secondary, .92))
        }

        private fun opaque(r: Int, g: Int, b: Int) =
            0xFF000000.toInt() or (r shl 16) or (g shl 8) or b

        private fun mix(a: Int, b: Int, amount: Double): Int {
            fun channel(shift: Int) = ((a shr shift and 255) * (1 - amount) +
                (b shr shift and 255) * amount).roundToInt().coerceIn(0, 255)
            return opaque(channel(16), channel(8), channel(0))
        }

        fun luminance(color: Int): Double {
            fun linear(shift: Int): Double {
                val value = (color shr shift and 255) / 255.0
                return if (value <= .04045) value / 12.92 else ((value + .055) / 1.055).pow(2.4)
            }
            return linear(16) * .2126 + linear(8) * .7152 + linear(0) * .0722
        }
    }
}
