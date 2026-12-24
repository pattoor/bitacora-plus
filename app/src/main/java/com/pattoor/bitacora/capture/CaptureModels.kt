package com.pattoor.bitacora.capture

import com.pattoor.bitacora.domain.AssetType
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.CaptureState
import java.util.UUID

/** Estado puro de cada track de captura dentro de la sesión. */
sealed interface CaptureTrackState {
    val assetType: AssetType

    data class Pending(override val assetType: AssetType) : CaptureTrackState
    data class Active(override val assetType: AssetType, val startedAt: Long) : CaptureTrackState
    data class Captured(override val assetType: AssetType, val finishedAt: Long) : CaptureTrackState
    data class Failed(
        override val assetType: AssetType,
        val finishedAt: Long,
        val errorCode: String
    ) : CaptureTrackState
}

val CaptureTrackState.isTerminal: Boolean
    get() = this is CaptureTrackState.Captured || this is CaptureTrackState.Failed

/** Estados de la máquina de captura; no conoce Android ni recursos reales. */
sealed interface CaptureSessionState {
    data object Idle : CaptureSessionState

    data class Recording(
        val recordId: UUID,
        val mode: CaptureMode,
        val startedAt: Long,
        val tracks: Map<AssetType, CaptureTrackState>
    ) : CaptureSessionState

    data class Stopping(
        val recordId: UUID,
        val mode: CaptureMode,
        val startedAt: Long,
        val stopRequestedAt: Long,
        val tracks: Map<AssetType, CaptureTrackState>
    ) : CaptureSessionState

    data class Finished(
        val recordId: UUID,
        val mode: CaptureMode,
        val startedAt: Long,
        val finishedAt: Long,
        val state: CaptureState,
        val errorCode: String?,
        val tracks: Map<AssetType, CaptureTrackState>,
        val transcriptionQueued: Boolean
    ) : CaptureSessionState
}

/** Efectos que el coordinador Android debe persistir o ejecutar. */
sealed interface CaptureEffect {
    data class PersistRecording(
        val recordId: UUID,
        val mode: CaptureMode,
        val startedAt: Long
    ) : CaptureEffect

    data class StopTracks(val assetTypes: Set<AssetType>) : CaptureEffect

    data class PersistFinalState(
        val recordId: UUID,
        val state: CaptureState,
        val errorCode: String?,
        val finishedAt: Long,
        val queueTranscription: Boolean
    ) : CaptureEffect
}

data class CaptureRejection(
    val code: String,
    val message: String
)

data class CaptureTransition(
    val machine: CaptureMachine,
    val effects: List<CaptureEffect> = emptyList(),
    val rejection: CaptureRejection? = null
) {
    val accepted: Boolean get() = rejection == null
}

object CaptureRejectionCodes {
    const val NO_ACTIVE_SESSION = "NO_ACTIVE_SESSION"
    const val SESSION_ALREADY_STARTED = "SESSION_ALREADY_STARTED"
    const val SESSION_FINISHED = "SESSION_FINISHED"
    const val ALREADY_STOPPING = "ALREADY_STOPPING"
    const val CAPTURE_STOPPING = "CAPTURE_STOPPING"
    const val TRACK_NOT_IN_PLAN = "TRACK_NOT_IN_PLAN"
    const val TRACK_ALREADY_STARTED = "TRACK_ALREADY_STARTED"
    const val TRACK_NOT_ACTIVE = "TRACK_NOT_ACTIVE"
    const val TRACK_ALREADY_FINISHED = "TRACK_ALREADY_FINISHED"
    const val INVALID_TIMESTAMP = "INVALID_TIMESTAMP"
    const val INVALID_ERROR_CODE = "INVALID_ERROR_CODE"
    const val TRACK_NOT_CAPTURED = "TRACK_NOT_CAPTURED"
    const val CAPTURE_FAILED = "CAPTURE_FAILED"
}
