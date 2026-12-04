package com.kinderman.pudinzinho.ui.theme

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkFrostTest {
    @Test fun fluidDistortionChangesWithTime() = runBlocking {
        val source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        for (y in 0 until 96) for (x in 0 until 96) {
            source.setPixel(x, y, Color.rgb(x * 2, y * 2, if (x < 48) 220 else 30))
        }
        val first = artworkFrostTexture(source, seconds = 0f)
        val later = artworkFrostTexture(source, seconds = 12f)
        assertTrue(!first.sameAs(later))
        first.recycle()
        later.recycle()
        source.recycle()
    }

    @Test fun broadColorRegionsSurviveInsteadOfCollapsingToOnePaletteColor() = runBlocking {
        val source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        for (y in 0 until 96) for (x in 0 until 96) {
            source.setPixel(x, y, if (x < 48) Color.RED else Color.BLUE)
        }
        val result = artworkFrostTexture(source)
        val colors = IntArray(96 * 96)
        result.getPixels(colors, 0, 96, 0, 0, 96, 96)
        assertTrue(colors.any { Color.red(it) > Color.blue(it) + 80 })
        assertTrue(colors.any { Color.blue(it) > Color.red(it) + 80 })
        assertTrue(colors.any { Color.red(it) in 60..190 && Color.blue(it) in 60..190 })
        source.recycle()
        result.recycle()
    }

    @Test fun solidArtworkKeepsItsHueAndInputRemainsUsable() = runBlocking {
        val source = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.rgb(20, 150, 170))
        val result = artworkFrostTexture(source)
        assertEquals(Color.rgb(20, 150, 170), result.getPixel(48, 48))
        assertTrue(!source.isRecycled)
        source.recycle()
        result.recycle()
    }

    @Test fun fineArtworkDetailsAreSoftenedAndRenderingIsDeterministic() = runBlocking {
        val source = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        for (y in 0 until 96) for (x in 0 until 96) {
            source.setPixel(x, y, if ((x + y) % 2 == 0) Color.WHITE else Color.BLACK)
        }
        val first = artworkFrostTexture(source)
        val second = artworkFrostTexture(source)
        assertTrue(first.sameAs(second))
        for (y in 8 until 88) for (x in 8 until 88) {
            assertTrue(Color.red(first.getPixel(x, y)) in 50..205)
        }
        source.recycle()
        first.recycle()
        second.recycle()
    }
}
