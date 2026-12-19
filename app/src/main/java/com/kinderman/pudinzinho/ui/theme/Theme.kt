package com.kinderman.pudinzinho.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.AlbumPalette

val Pixelify = FontFamily(Font(R.font.pixelify_regular), Font(R.font.pixelify_bold, FontWeight.Bold))

private val LightColors = lightColorScheme(
    primary = Color(0xFFA43D63),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFADCE5),
    onPrimaryContainer = Color(0xFF542037),
    secondary = Color(0xFF79555F),
    secondaryContainer = Color(0xFFF4E0E4),
    background = Color(0xFFFFF8F6),
    onBackground = Color(0xFF34242C),
    surface = Color(0xFFFFF8F6),
    onSurface = Color(0xFF34242C),
    surfaceVariant = Color(0xFFF3E5E8),
    onSurfaceVariant = Color(0xFF78616B),
    outlineVariant = Color(0xFFE8CFD6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF2ADC6),
    onPrimary = Color(0xFF59223A),
    primaryContainer = Color(0xFF71364D),
    onPrimaryContainer = Color(0xFFFFDAE6),
    secondary = Color(0xFFDFBBC8),
    secondaryContainer = Color(0xFF49303B),
    background = Color(0xFF21191F),
    onBackground = Color(0xFFF7E7ED),
    surface = Color(0xFF21191F),
    onSurface = Color(0xFFF7E7ED),
    surfaceVariant = Color(0xFF3C2C35),
    onSurfaceVariant = Color(0xFFD8BEC9),
    outlineVariant = Color(0xFF5B424E),
)

@Composable
fun PudinzinhoTheme(
    dark: Boolean = true,
    palette: AlbumPalette? = null,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
    }
    val base = Typography()
    val seed by animateColorAsState(Color(palette?.glow ?: 0xFF71364D.toInt()),
        tween(1200), label = "album-theme")
    val accent by animateColorAsState(Color(palette?.accent ?: 0xFF71364D.toInt()),
        tween(1200), label = "album-theme-accent")
    val scheme = remember(seed, accent, dark, palette != null) {
        if (palette == null) { if (dark) DarkColors else LightColors }
        else albumColorScheme(palette.copy(glow = seed.toArgb(), accent = accent.toArgb()), dark)
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = base.copy(
            displaySmall = base.displaySmall.copy(fontFamily = Pixelify),
            headlineLarge = base.headlineLarge.copy(fontFamily = Pixelify),
            headlineMedium = base.headlineMedium.copy(fontFamily = Pixelify),
            headlineSmall = base.headlineSmall.copy(fontFamily = Pixelify),
        ),
        content = content,
    )
}
