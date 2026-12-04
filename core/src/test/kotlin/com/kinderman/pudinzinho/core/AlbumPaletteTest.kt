package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumPaletteTest {
    @Test fun darkBordersAndLetteringDoNotHideBroadRedShades() {
        val pixels = IntArray(1000) { index -> when {
            index < 600 -> 0xFF080808.toInt()
            index < 700 -> 0xFFEAEAEA.toInt()
            else -> (0xFF000000.toInt() or ((80 + index % 120) shl 16) or (25 shl 8) or 20)
        } }
        val palette = AlbumPalette.fromPixels(pixels, true)
        assertTrue((palette.bottom shr 16 and 255) > (palette.bottom and 255) * 3)
        assertTrue(AlbumPalette.luminance(palette.bottom) > AlbumPalette.luminance(palette.top))
    }

    @Test fun suppliedRawfearArtworkProducesDeepRedAmbientColor() {
        val pixels = requireNotNull(javaClass.getResource("/rawfear-reference.rgb"))
            .readText().lineSequence().filter { it.isNotBlank() }
            .map { (0xFF000000L or it.toLong(16)).toInt() }.toList().toIntArray()
        val palette = AlbumPalette.fromPixels(pixels, true)
        assertTrue((palette.bottom shr 16 and 255) > (palette.bottom and 255) * 2)
        assertTrue(AlbumPalette.luminance(palette.bottom) <= .071)
    }

    @Test fun warmAndCoolAlbumsProduceDifferentAmbientTones() {
        val warm = AlbumPalette.fromPixels(intArrayOf(0xFFDD2828.toInt()), true)
        val cool = AlbumPalette.fromPixels(intArrayOf(0xFF2838DD.toInt()), true)
        assertNotEquals(warm, cool)
        assertTrue((warm.bottom shr 16 and 255) > (warm.bottom and 255))
        assertTrue((cool.bottom and 255) > (cool.bottom shr 16 and 255))
    }

    @Test fun darkAndLightTonesPreserveTextContrast() {
        val pixels = intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt())
        val dark = AlbumPalette.fromPixels(pixels, true)
        val light = AlbumPalette.fromPixels(pixels, false)
        listOf(dark.top, dark.bottom, dark.glow).forEach {
            assertTrue(AlbumPalette.luminance(it) <= .071)
        }
        listOf(light.top, light.bottom, light.glow).forEach {
            assertTrue(AlbumPalette.luminance(it) > .75)
        }
    }

    @Test fun transparentArtworkFallsBackWithoutTintingFromInvisiblePixels() {
        assertEquals(AlbumPalette.fromPixels(intArrayOf(), true),
            AlbumPalette.fromPixels(intArrayOf(0x00FF0000), true))
    }

    @Test fun monochromeArtworkRemainsNeutral() {
        val palette = AlbumPalette.fromPixels(IntArray(32) { 0xFF303030.toInt() }, true)
        assertEquals(palette.bottom shr 16 and 255, palette.bottom and 255)
    }
}
