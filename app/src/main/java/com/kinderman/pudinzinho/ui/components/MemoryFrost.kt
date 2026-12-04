package com.kinderman.pudinzinho.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** Memory-card frost: white veil, directional sheen, diffuse accent and a lit edge. */
@Composable
internal fun Modifier.memoryFrost(shape: Shape, accent: Color = MaterialTheme.colorScheme.primary): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    return clip(shape)
        .background(Color.White.copy(alpha = if (dark) .08f else .60f))
        .background(Brush.linearGradient(listOf(
            Color.White.copy(alpha = if (dark) .08f else .22f),
            accent.copy(alpha = if (dark) .12f else .10f), Color.Transparent,
        )))
        .drawBehind {
            // A broad continuous falloff keeps the glow soft even on pre-blur Android versions.
            drawRect(Brush.radialGradient(
                listOf(accent.copy(alpha = if (dark) .36f else .22f), Color.Transparent),
                center = Offset(size.width * .15f, size.height * .2f),
                radius = size.maxDimension * .9f,
            ))
        }
        .border(1.dp, Brush.linearGradient(listOf(
            Color.White.copy(alpha = .36f), accent.copy(alpha = .30f),
            Color.White.copy(alpha = .06f),
        )), shape)
}
