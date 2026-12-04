package com.kinderman.pudinzinho.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.ColorSpace
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A deterministic zero-time frame of the player's frost, including its dark scrim. */
internal suspend fun artworkFrostSnapshot(artwork: Bitmap?, width: Int, height: Int): Bitmap =
    withContext(Dispatchers.Default) {
        require(width > 0 && height > 0)
        val source = artwork ?: createBitmap(32, 32).apply {
            Canvas(this).drawRect(0f, 0f, 32f, 32f, Paint().apply {
                shader = LinearGradient(0f, 0f, 32f, 32f,
                    intArrayOf(0xFF71364D.toInt(), 0xFF21191F.toInt(), 0xFF79555F.toInt()),
                    null, Shader.TileMode.CLAMP)
            })
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) shaderSnapshot(source, width, height)
            else {
                val scale = 192f / maxOf(width, height)
                val texture = artworkFrostTexture(source, width = (width * scale).toInt().coerceIn(1, 256),
                    height = (height * scale).toInt().coerceIn(1, 256))
                try {
                    createBitmap(width, height).apply {
                        Canvas(this).apply {
                            drawBitmap(texture, null, RectF(0f, 0f, width.toFloat(), height.toFloat()),
                                Paint(Paint.FILTER_BITMAP_FLAG))
                            drawColor(0x7A000000)
                        }
                    }
                } finally { texture.recycle() }
            }
        } finally { if (source !== artwork) source.recycle() }
    }

@RequiresApi(33)
private fun shaderSnapshot(artwork: Bitmap, width: Int, height: Int): Bitmap {
    val shader = RuntimeShader(ARTWORK_FLUID_SHADER).apply {
        setInputShader("artwork", BitmapShader(artwork, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
            .apply { setFilterMode(BitmapShader.FILTER_MODE_LINEAR) })
        setFloatUniform("artworkSize", artwork.width.toFloat(), artwork.height.toFloat())
        setFloatUniform("resolution", width.toFloat(), height.toFloat())
        setFloatUniform("seconds", 0f)
    }
    val blur = minOf(width, height) * .065f
    val artworkNode = RenderNode("share-artwork").apply {
        setPosition(0, 0, width, height)
        setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))
        beginRecording().drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply {
            this.shader = shader
        })
        endRecording()
    }
    val root = RenderNode("share-frost").apply {
        setPosition(0, 0, width, height)
        beginRecording().apply { drawRenderNode(artworkNode); drawColor(0x7A000000) }
        endRecording()
    }
    val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1,
        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
    val renderer = HardwareRenderer()
    try {
        renderer.setSurface(reader.surface)
        renderer.setContentRoot(root)
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        val image = checkNotNull(reader.acquireNextImage()) { "Frost rendering produced no image" }
        image.use {
            val buffer = checkNotNull(it.hardwareBuffer)
            buffer.use {
                val hardware = checkNotNull(Bitmap.wrapHardwareBuffer(it,
                    ColorSpace.get(ColorSpace.Named.SRGB)))
                return try { requireNotNull(hardware.copy(Bitmap.Config.ARGB_8888, false)) }
                finally { hardware.recycle() }
            }
        }
    } finally {
        renderer.destroy(); reader.close()
        root.discardDisplayList(); artworkNode.discardDisplayList()
    }
}
