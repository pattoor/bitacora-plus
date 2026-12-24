package com.pattoor.bitacora.domain

import java.util.UUID

/**
 * Eventos de entrada de la sesión de captura. Viven en dominio para que los
 * coordinadores Android y la máquina de estados pura compartan el contrato sin
 * dependencias de framework.
 */
sealed interface CaptureEvent {
    data class Start(
        val recordId: UUID,
        val mode: CaptureMode,
        val atMillis: Long
    ) : CaptureEvent

    data class TrackStarted(
        val assetType: AssetType,
        val atMillis: Long
    ) : CaptureEvent

    data class TrackCaptured(
        val assetType: AssetType,
        val atMillis: Long
    ) : CaptureEvent

    data class TrackFailed(
        val assetType: AssetType,
        val errorCode: String,
        val atMillis: Long
    ) : CaptureEvent

    data class StopRequested(val atMillis: Long) : CaptureEvent

    /** Interrupción abrupta: revocación de permiso, servicio destruido, etc. */
    data class Interrupt(
        val errorCode: String,
        val atMillis: Long
    ) : CaptureEvent
}
