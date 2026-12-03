package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayBoundsTest {
    @Test fun movingCannotLoseWindowOutsideScreen() {
        val bounds = OverlayBounds(20, 40, 300, 350).move(1000, -1000, 400, 800)
        assertEquals(100, bounds.x)
        assertEquals(0, bounds.y)
    }

    @Test fun leftEdgeResizeKeepsOppositeEdgeFixedAtMinimumSize() {
        val bounds = OverlayBounds(40, 60, 320, 400).resize(1, 1000, 0, 500, 900, 280, 240)
        assertEquals(360, bounds.x + bounds.width)
        assertEquals(280, bounds.width)
    }

    @Test fun pinchClampsToScreenAndMinimumReadableSize() {
        val original = OverlayBounds(20, 40, 300, 350)
        val large = original.scale(8f, 400, 700, 280, 240)
        assertEquals(400, large.width)
        assertEquals(700, large.height)
        assertEquals(0, large.x)
        assertEquals(0, large.y)
        val small = original.scale(.1f, 400, 700, 280, 240)
        assertEquals(280, small.width)
        assertEquals(240, small.height)
    }

    @Test fun rotationAndSmallScreensKeepTheEntireWindowReachable() {
        val bounds = OverlayBounds(900, 600, 440, 600).fit(250, 200, 280, 240)
        assertEquals(OverlayBounds(0, 0, 250, 200), bounds)
    }

    @Test fun bottomRightEdgesResizeTogetherWithoutMovingOrigin() {
        val bounds = OverlayBounds(20, 40, 300, 350).resize(2 or 8, 30, 40, 500, 900, 280, 240)
        assertEquals(OverlayBounds(20, 40, 330, 390), bounds)
        assertTrue(bounds.width > 300)
    }
}
