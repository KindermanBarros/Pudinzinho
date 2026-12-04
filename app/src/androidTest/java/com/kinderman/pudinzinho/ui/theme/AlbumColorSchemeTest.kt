package com.kinderman.pudinzinho.ui.theme

import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.kinderman.pudinzinho.core.AlbumPalette
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumColorSchemeTest {
    @Test fun everyThemeChangesSurfacesAndControlsWhileKeepingReadablePairs() {
        for (dark in listOf(true, false)) {
            val red = albumColorScheme(AlbumPalette.fromPixels(intArrayOf(0xFFFF3020.toInt()), dark), dark)
            val blue = albumColorScheme(AlbumPalette.fromPixels(intArrayOf(0xFF2040FF.toInt()), dark), dark)
            assertNotEquals(red.primary, blue.primary)
            assertNotEquals(red.surface, blue.surface)
            assertNotEquals(red.primaryContainer, blue.primaryContainer)
            for (scheme in listOf(red, blue)) {
                for ((foreground, background) in listOf(
                    scheme.onPrimary to scheme.primary,
                    scheme.onPrimaryContainer to scheme.primaryContainer,
                    scheme.onSurface to scheme.surface,
                    scheme.onSurfaceVariant to scheme.surfaceVariant,
                    scheme.onSecondary to scheme.secondary,
                )) {
                    assertTrue(ColorUtils.calculateContrast(foreground.toArgb(), background.toArgb()) >= 4.5)
                }
            }
        }
    }
}
