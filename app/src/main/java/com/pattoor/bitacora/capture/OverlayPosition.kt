package com.pattoor.bitacora.capture

import kotlin.math.max

data class OverlayPosition(
    val x: Int,
    val y: Int,
)

/**
 * Keeps the floating control reachable after rotation, display changes, or a
 * size change. Coordinates are screen pixels and are intentionally clamped
 * before being sent to WindowManager.
 */
object OverlayPositioning {
    fun clamp(
        position: OverlayPosition,
        buttonSizePx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int,
    ): OverlayPosition {
        require(buttonSizePx > 0) { "buttonSizePx debe ser positivo" }
        require(screenWidthPx > 0 && screenHeightPx > 0) {
            "Las dimensiones de pantalla deben ser positivas"
        }
        return OverlayPosition(
            x = position.x.coerceIn(0, max(0, screenWidthPx - buttonSizePx)),
            y = position.y.coerceIn(0, max(0, screenHeightPx - buttonSizePx)),
        )
    }

    fun defaultPosition(
        buttonSizePx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int,
        marginPx: Int,
    ): OverlayPosition {
        require(buttonSizePx > 0) { "buttonSizePx debe ser positivo" }
        require(screenWidthPx > 0 && screenHeightPx > 0) {
            "Las dimensiones de pantalla deben ser positivas"
        }
        require(marginPx >= 0) { "marginPx no puede ser negativo" }
        return clamp(
            OverlayPosition(
                x = marginPx,
                y = (screenHeightPx - buttonSizePx) / 2,
            ),
            buttonSizePx,
            screenWidthPx,
            screenHeightPx,
        )
    }
}
