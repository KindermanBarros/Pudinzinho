package com.kinderman.pudinzinho.ui.player

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.ui.theme.Pixelify

@Composable
internal fun lyricLineStyle() = MaterialTheme.typography.headlineSmall.copy(
    fontFamily = Pixelify,
    fontWeight = FontWeight.Bold,
)

/** Fills glyphs in reading order, continuing across wraps without restarting each visual row. */
@Composable
internal fun FillingLyricText(
    text: String,
    charProgress: Float,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    isPastLine: Boolean = false,
) {
    val base = MaterialTheme.colorScheme.onSurfaceVariant
    val fill = accent
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        color = base,
        onTextLayout = { layout = it },
        modifier = modifier.drawWithContent {
            drawContent()
            val measured = layout ?: return@drawWithContent
            val widths = (0 until measured.lineCount).map {
                (measured.getLineRight(it) - measured.getLineLeft(it)).coerceAtLeast(0f)
            }
            val characters = if (isPastLine) text.length.toFloat()
                else charProgress.coerceIn(0f, text.length.toFloat())
            widths.forEachIndexed { row, width ->
                val left = measured.getLineLeft(row)
                val start = measured.getLineStart(row)
                val end = measured.getLineEnd(row, visibleEnd = true)
                val index = characters.toInt().coerceIn(start, end)
                val filled = when {
                    characters <= start -> 0f
                    characters >= end -> width
                    else -> {
                        val glyph = measured.getBoundingBox(index.coerceAtMost(text.lastIndex))
                        (glyph.left - left + glyph.width * (characters - index))
                            .coerceIn(0f, width)
                    }
                }
                val edge = left + filled
                val top = measured.getLineTop(row)
                val bottom = measured.getLineBottom(row)
                if (filled > 0f) clipRect(left, top, edge, bottom) {
                    drawText(measured, color = fill)
                }
                if (filled > 0f && filled < width) {
                    val shine = 5.dp.toPx()
                    clipRect((edge - shine).coerceAtLeast(left), top,
                        (edge + shine).coerceAtMost(left + width), bottom) {
                        drawText(measured, brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White, Color.Transparent),
                            startX = edge - shine, endX = edge + shine,
                        ))
                    }
                }
            }
        },
        style = lyricLineStyle(),
    )
}
