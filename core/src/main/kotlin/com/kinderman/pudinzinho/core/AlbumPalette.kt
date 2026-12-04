package com.kinderman.pudinzinho.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Opaque ambient tones constrained for the app's light or dark foreground text. */
data class AlbumPalette(val top: Int, val bottom: Int, val glow: Int) {
    companion object {
        fun fromPixels(pixels: IntArray, dark: Boolean): AlbumPalette {
            // Group shades of the same hue together: black borders and white lettering
            // must not defeat a broad red/blue region split across many RGB buckets.
            val opaquePixels = pixels.filter { it ushr 24 >= 128 }
            val weights = DoubleArray(24)
            val reds = DoubleArray(24)
            val greens = DoubleArray(24)
            val blues = DoubleArray(24)
            opaquePixels.forEach { color ->
                val r = (color shr 16 and 255) / 255.0
                val g = (color shr 8 and 255) / 255.0
                val b = (color and 255) / 255.0
                val high = max(r, max(g, b))
                val low = min(r, min(g, b))
                val chroma = high - low
                if (chroma > .08 && high > .12) {
                    val hue = when (high) {
                        r -> ((g - b) / chroma + 6) % 6
                        g -> (b - r) / chroma + 2
                        else -> (r - g) / chroma + 4
                    }
                    val bin = (hue * 4).toInt().coerceIn(0, 23)
                    val weight = chroma * chroma
                    weights[bin] += weight
                    // Normalize brightness so dark artwork still produces ambient color.
                    reds[bin] += r / high * weight
                    greens[bin] += g / high * weight
                    blues[bin] += b / high * weight
                }
            }
            val winner = weights.indices.maxByOrNull { weights[it] } ?: 0
            val dominant = if (weights[winner] > opaquePixels.size * .002) {
                val weight = weights[winner]
                opaque((reds[winner] / weight * 200).roundToInt(),
                    (greens[winner] / weight * 200).roundToInt(),
                    (blues[winner] / weight * 200).roundToInt())
            } else if (opaquePixels.isNotEmpty()) {
                fun average(shift: Int) = opaquePixels.map { it shr shift and 255 }.average().roundToInt()
                opaque(average(16), average(8), average(0))
            } else 0xFF71364D.toInt()
            // A coherent tint avoids unrelated bright details muddying the background.
            val secondary = dominant
            fun tone(color: Int, strength: Double): Int {
                if (!dark) return mix(color, 0xFFFFFFFF.toInt(), strength)
                var result = mix(0xFF080808.toInt(), color, strength)
                while (luminance(result) > .07) result = mix(0xFF000000.toInt(), result, .9)
                return result
            }
            return if (dark) AlbumPalette(tone(dominant, .36), tone(dominant, .78), tone(secondary, .65))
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
