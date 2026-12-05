package com.kinderman.pudinzinho.core

import kotlin.math.roundToInt

/** Pixel geometry within the usable display. Edge bits: left=1, right=2, top=4, bottom=8. */
data class OverlayBounds(val x: Int, val y: Int, val width: Int, val height: Int) {
    fun fit(screenWidth: Int, screenHeight: Int, minWidth: Int, minHeight: Int): OverlayBounds {
        val sw = screenWidth.coerceAtLeast(1)
        val sh = screenHeight.coerceAtLeast(1)
        val w = width.coerceIn(minWidth.coerceIn(1, sw), sw)
        val h = height.coerceIn(minHeight.coerceIn(1, sh), sh)
        return OverlayBounds(x.coerceIn(0, sw - w), y.coerceIn(0, sh - h), w, h)
    }

    fun move(dx: Int, dy: Int, screenWidth: Int, screenHeight: Int) =
        copy(x = x + dx, y = y + dy).fit(screenWidth, screenHeight, 1, 1)

    fun scale(factor: Float, screenWidth: Int, screenHeight: Int, minWidth: Int, minHeight: Int): OverlayBounds =
        scale(factor, factor, screenWidth, screenHeight, minWidth, minHeight)

    fun scale(
        factorX: Float,
        factorY: Float,
        screenWidth: Int,
        screenHeight: Int,
        minWidth: Int,
        minHeight: Int,
    ): OverlayBounds {
        if (!factorX.isFinite() || factorX <= 0f || !factorY.isFinite() || factorY <= 0f) return this
        val w = (width * factorX).roundToInt().coerceIn(minWidth.coerceAtMost(screenWidth), screenWidth)
        val h = (height * factorY).roundToInt().coerceIn(minHeight.coerceAtMost(screenHeight), screenHeight)
        return OverlayBounds(x + (width - w) / 2, y + (height - h) / 2, w, h)
            .fit(screenWidth, screenHeight, minWidth, minHeight)
    }

    fun resize(edges: Int, dx: Int, dy: Int, screenWidth: Int, screenHeight: Int,
        minWidth: Int, minHeight: Int): OverlayBounds {
        val current = fit(screenWidth, screenHeight, minWidth, minHeight)
        val minimumWidth = minWidth.coerceIn(1, screenWidth)
        val minimumHeight = minHeight.coerceIn(1, screenHeight)
        var left = current.x
        var top = current.y
        var right = left + current.width
        var bottom = top + current.height
        if (edges and 1 != 0) left = (left + dx).coerceIn(0, right - minimumWidth)
        if (edges and 2 != 0) right = (right + dx).coerceIn(left + minimumWidth, screenWidth)
        if (edges and 4 != 0) top = (top + dy).coerceIn(0, bottom - minimumHeight)
        if (edges and 8 != 0) bottom = (bottom + dy).coerceIn(top + minimumHeight, screenHeight)
        return OverlayBounds(left, top, right - left, bottom - top)
    }
}
