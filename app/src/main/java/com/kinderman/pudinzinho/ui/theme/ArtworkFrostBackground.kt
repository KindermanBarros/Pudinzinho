package com.kinderman.pudinzinho.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Moving artwork, live radial twists, then Gaussian blur; foreground UI is never blurred. */
@Composable
internal fun ArtworkFrostBackground(
    artwork: Bitmap?,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val still = remember { mutableStateOf(0f) }
    val seconds = if (resumed && artwork != null) {
        rememberInfiniteTransition(label = "fluid-artwork").animateFloat(
            0f, 3600f,
            infiniteRepeatable(tween(3_600_000, easing = LinearEasing), RepeatMode.Reverse),
            label = "fluid-time",
        )
    } else still
    Box(modifier.fillMaxSize().clipToBounds()
        .background(MaterialTheme.colorScheme.background).testTag("album-background")) {
        Crossfade(artwork?.takeUnless { it.isRecycled }, animationSpec = tween(1200), label = "album-crossfade") { bitmap ->
            if (bitmap != null && !bitmap.isRecycled) {
                if (Build.VERSION.SDK_INT >= 33) ShaderArtwork(bitmap, seconds, resumed)
                else SoftwareArtwork(bitmap, seconds, resumed)
            }
        }
        // Scrim is separate from the blur so controls and lyrics retain their full sharpness.
        Canvas(Modifier.fillMaxSize()) {
            drawRect((if (dark) Color.Black else Color.White).copy(alpha = if (dark) .48f else .76f))
        }
    }
}

@RequiresApi(33)
@Composable
private fun ShaderArtwork(bitmap: Bitmap, seconds: State<Float>, moving: Boolean) {
    val shader = remember(bitmap) {
        try {
            RuntimeShader(ARTWORK_FLUID_SHADER).apply {
                setInputShader("artwork", BitmapShader(bitmap, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
                    .apply { setFilterMode(BitmapShader.FILTER_MODE_LINEAR) })
                setFloatUniform("artworkSize", bitmap.width.toFloat(), bitmap.height.toFloat())
            }
        } catch (_: RuntimeException) {
            null
        }
    }
    if (shader == null) {
        SoftwareArtwork(bitmap, seconds, moving)
        return
    }
    val paint = remember(shader) { Paint().apply { this.shader = shader } }
    Canvas(Modifier.fillMaxSize().graphicsLayer {
        val radius = size.minDimension * .065f
        if (radius > 0f) {
            renderEffect = runCatching {
                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                    .asComposeRenderEffect()
            }.getOrNull()
        }
    }) {
        if (size.width <= 0f || size.height <= 0f || bitmap.isRecycled) return@Canvas
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("seconds", seconds.value)
        drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
    }
}

@Composable
private fun SoftwareArtwork(bitmap: Bitmap, seconds: State<Float>, moving: Boolean) {
    var frame by remember(bitmap) { mutableStateOf<Bitmap?>(null) }
    var dimensions by remember { mutableStateOf(IntSize(96, 96)) }
    LaunchedEffect(bitmap, dimensions, moving) {
        // Reading state inside the loop keeps expensive pixel work out of composition.
        var previousTime = Float.NaN
        while (true) {
            val time = seconds.value
            if (time != previousTime) {
                frame = artworkFrostTexture(bitmap, time, dimensions.width, dimensions.height)
                previousTime = time
            }
            if (!moving) break
            kotlinx.coroutines.delay(100)
        }
    }
    Canvas(Modifier.fillMaxSize().onSizeChanged {
        val scale = 192f / maxOf(it.width, it.height).coerceAtLeast(1)
        dimensions = IntSize((it.width * scale).toInt().coerceAtLeast(1),
            (it.height * scale).toInt().coerceAtLeast(1))
    }) {
        frame?.let {
            drawImage(it.asImageBitmap(), dstSize = IntSize(size.width.toInt(), size.height.toInt()))
        }
    }
}
