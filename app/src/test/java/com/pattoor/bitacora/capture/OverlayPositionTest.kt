package com.pattoor.bitacora.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayPositionTest {
    @Test
    fun clampKeepsButtonInsideTheCurrentDisplay() {
        val result = OverlayPositioning.clamp(
            position = OverlayPosition(1_000, -20),
            buttonSizePx = 100,
            screenWidthPx = 800,
            screenHeightPx = 600,
        )

        assertEquals(700, result.x)
        assertEquals(0, result.y)
    }

    @Test
    fun defaultPositionIsCenteredVerticallyAndHonorsMargin() {
        val result = OverlayPositioning.defaultPosition(
            buttonSizePx = 80,
            screenWidthPx = 1_080,
            screenHeightPx = 2_000,
            marginPx = 24,
        )

        assertEquals(24, result.x)
        assertEquals(960, result.y)
    }
}
