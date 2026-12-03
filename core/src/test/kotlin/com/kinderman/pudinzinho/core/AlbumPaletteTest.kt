package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumPaletteTest {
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
