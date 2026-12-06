package com.kinderman.pudinzinho.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.kinderman.pudinzinho.core.AlbumPalette

/** Album-hued Material roles with independently controlled luminance for readable UI. */
internal fun albumColorScheme(palette: AlbumPalette, dark: Boolean): ColorScheme {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(palette.glow, hsl)
    val accentHsl = FloatArray(3)
    ColorUtils.colorToHSL(palette.accent, accentHsl)
    val saturation = if (hsl[1] < .04f) 0f else hsl[1].coerceAtMost(.65f)
    val accentSat = if (accentHsl[1] < .04f) 0f else (accentHsl[1] * 1.35f).coerceIn(.55f, .90f)
    fun tone(lightness: Float, chroma: Float = 1f) =
        Color(ColorUtils.HSLToColor(floatArrayOf(hsl[0], saturation * chroma, lightness)))
    fun accentTone(lightness: Float, chroma: Float = 1f) =
        Color(ColorUtils.HSLToColor(floatArrayOf(accentHsl[0], accentSat * chroma, lightness)))
    fun on(color: Color): Color = if (
        ColorUtils.calculateContrast(android.graphics.Color.WHITE, color.toArgb()) >= 4.5
    ) Color.White else Color(0xFF101010)
    val primary = accentTone(if (dark) .78f else .32f)
    val secondary = tone(if (dark) .76f else .34f, .45f)
    val container = tone(if (dark) .23f else .88f)
    val surface = tone(if (dark) .085f else .975f, .28f)
    val ink = tone(if (dark) .96f else .10f, .12f)
    val variant = tone(if (dark) .18f else .91f, .28f)
    val muted = tone(if (dark) .76f else .34f, .18f)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary, onPrimary = on(primary),
        primaryContainer = container, onPrimaryContainer = on(container),
        inversePrimary = tone(if (dark) .32f else .78f),
        secondary = secondary, onSecondary = on(secondary),
        secondaryContainer = variant, onSecondaryContainer = ink,
        tertiary = primary, onTertiary = on(primary),
        tertiaryContainer = container, onTertiaryContainer = on(container),
        background = surface, onBackground = ink,
        surface = surface, onSurface = ink,
        surfaceVariant = variant, onSurfaceVariant = muted,
        surfaceTint = primary,
        inverseSurface = tone(if (dark) .94f else .16f, .18f),
        inverseOnSurface = tone(if (dark) .12f else .95f, .12f),
        outline = tone(if (dark) .58f else .44f, .22f),
        outlineVariant = tone(if (dark) .30f else .76f, .22f),
        surfaceBright = tone(if (dark) .24f else .99f, .25f),
        surfaceDim = tone(if (dark) .07f else .86f, .25f),
        surfaceContainerLowest = tone(if (dark) .045f else 1f, .25f),
        surfaceContainerLow = tone(if (dark) .10f else .96f, .25f),
        surfaceContainer = tone(if (dark) .13f else .94f, .25f),
        surfaceContainerHigh = tone(if (dark) .17f else .92f, .25f),
        surfaceContainerHighest = tone(if (dark) .21f else .89f, .25f),
    )
}
