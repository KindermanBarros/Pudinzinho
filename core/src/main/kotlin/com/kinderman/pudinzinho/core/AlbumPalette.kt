package com.kinderman.pudinzinho.core

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Opaque ambient tones and accent constrained for the app's light or dark foreground text. */
data class AlbumPalette(
    val top: Int,
    val bottom: Int,
    val glow: Int,
    val accent: Int = glow,
) {
    companion object {
        private const val FALLBACK_PINK = 0xFF71364D.toInt()
        private const val NEUTRAL_CHROMA_THRESHOLD = 0.035

        fun fromPixels(pixels: IntArray, dark: Boolean): AlbumPalette {
            val opaque = pixels.filter { it ushr 24 >= 128 }
            if (opaque.isEmpty()) {
                return buildPalette(rgbToOklab(FALLBACK_PINK), rgbToOklab(FALLBACK_PINK), dark)
            }

            // Cluster pixels in perceptual OKLab space to suppress compression noise and preserve
            // both neutral regions and meaningful secondary colors.
            val clusters = HashMap<Int, LabCluster>()
            for (color in opaque) {
                val lab = rgbToOklab(color)
                val key = if (lab.chroma < NEUTRAL_CHROMA_THRESHOLD) {
                    (lab.l * 3.0).toInt().coerceIn(0, 2)
                } else {
                    val hue = (atan2(lab.b, lab.a) + kotlin.math.PI) / (2.0 * kotlin.math.PI)
                    3 + (hue * 12.0).toInt().coerceIn(0, 11)
                }
                val cluster = clusters.getOrPut(key) { LabCluster() }
                cluster.add(lab)
            }

            val minCount = max(1, (opaque.size * 0.03).toInt())
            val significant = clusters.values.filter { it.count >= minCount }
                .ifEmpty { listOf(clusters.values.maxBy { it.count }) }

            val centroids = significant.map { it.centroid() }
            val dominant = centroids.maxBy { c ->
                val area = c.count.toDouble() / opaque.size
                val chromaBoost = if (c.chroma >= NEUTRAL_CHROMA_THRESHOLD) 1.0 + c.chroma * 8.0 else 1.0
                area * chromaBoost
            }

            val secondary = centroids
                .filter { it.chroma >= NEUTRAL_CHROMA_THRESHOLD }
                .maxByOrNull { c ->
                    val area = c.count.toDouble() / opaque.size
                    val dist = oklabDistance(dominant, c)
                    c.chroma * sqrt(area) * (1.0 + dist * 2.0)
                } ?: dominant

            val domClean = if (dominant.chroma < NEUTRAL_CHROMA_THRESHOLD) {
                dominant.copy(a = 0.0, b = 0.0)
            } else dominant
            val secClean = if (secondary.chroma < NEUTRAL_CHROMA_THRESHOLD) {
                secondary.copy(a = 0.0, b = 0.0)
            } else secondary

            return buildPalette(domClean, secClean, dark)
        }

        private fun buildPalette(dominant: Oklab, secondary: Oklab, dark: Boolean): AlbumPalette {
            fun tone(lab: Oklab, targetL: Double, chromaScale: Double, darkMaxLum: Double?): Int {
                val l = targetL.coerceIn(0.0, 1.0)
                val c = (lab.chroma * chromaScale).coerceAtMost(0.18)
                val h = atan2(lab.b, lab.a)
                var color = oklabToRgb(Oklab(l, c * cos(h), c * sin(h), lab.count))
                if (darkMaxLum != null) {
                    var currentL = l
                    while (luminance(color) > darkMaxLum && currentL > 0.02) {
                        currentL -= 0.03
                        color = oklabToRgb(Oklab(currentL, c * cos(h), c * sin(h), lab.count))
                    }
                }
                return color
            }

            return if (dark) {
                AlbumPalette(
                    top = tone(dominant, 0.16, 0.70, 0.07),
                    bottom = tone(dominant, 0.25, 1.0, 0.07),
                    glow = tone(secondary, 0.28, 1.0, 0.07),
                    accent = tone(secondary, 0.74, 0.90, null),
                )
            } else {
                AlbumPalette(
                    top = tone(dominant, 0.97, 0.20, null),
                    bottom = tone(dominant, 0.94, 0.25, null),
                    glow = tone(secondary, 0.93, 0.30, null),
                    accent = tone(secondary, 0.45, 0.85, null),
                )
            }
        }

        fun luminance(color: Int): Double {
            fun linear(shift: Int): Double {
                val value = (color shr shift and 255) / 255.0
                return if (value <= .04045) value / 12.92 else ((value + .055) / 1.055).pow(2.4)
            }
            return linear(16) * .2126 + linear(8) * .7152 + linear(0) * .0722
        }

        private data class Oklab(val l: Double, val a: Double, val b: Double, val count: Int = 1) {
            val chroma: Double get() = sqrt(a * a + b * b)
        }

        private class LabCluster {
            var sumL = 0.0
            var sumA = 0.0
            var sumB = 0.0
            var count = 0

            fun add(lab: Oklab) {
                sumL += lab.l
                sumA += lab.a
                sumB += lab.b
                count++
            }

            fun centroid() = Oklab(sumL / count, sumA / count, sumB / count, count)
        }

        private fun oklabDistance(x: Oklab, y: Oklab): Double {
            val dl = x.l - y.l
            val da = x.a - y.a
            val db = x.b - y.b
            return sqrt(dl * dl + da * da + db * db)
        }

        private fun srgbToLinear(c: Double): Double =
            if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

        private fun linearToSrgb(c: Double): Int {
            val clamped = c.coerceIn(0.0, 1.0)
            val srgb = if (clamped <= 0.0031308) 12.92 * clamped else 1.055 * clamped.pow(1.0 / 2.4) - 0.055
            return (srgb * 255.0).roundToInt().coerceIn(0, 255)
        }

        private fun rgbToOklab(color: Int): Oklab {
            val r = srgbToLinear((color shr 16 and 255) / 255.0)
            val g = srgbToLinear((color shr 8 and 255) / 255.0)
            val b = srgbToLinear((color and 255) / 255.0)

            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)

            return Oklab(
                l = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                b = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
            )
        }

        private fun oklabToRgb(lab: Oklab): Int {
            val l_ = lab.l + 0.3963377774 * lab.a + 0.2158037573 * lab.b
            val m_ = lab.l - 0.1055613458 * lab.a - 0.0638541728 * lab.b
            val s_ = lab.l - 0.0894841775 * lab.a - 1.2914855480 * lab.b

            val l = l_ * l_ * l_
            val m = m_ * m_ * m_
            val s = s_ * s_ * s_

            val r = linearToSrgb(+4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s)
            val g = linearToSrgb(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s)
            val b = linearToSrgb(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s)

            return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
        }
    }
}
