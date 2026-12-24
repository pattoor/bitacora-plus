package com.pattoor.bitacora.capture

import com.pattoor.bitacora.domain.AssetType
import com.pattoor.bitacora.domain.CaptureEvent
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.CaptureState
import java.util.UUID

/**
 * Máquina de estados pura e inmutable para una sesión de captura.
 *
 * Reglas clave:
 * - Cada modo declara sus tracks esperados ([CaptureMode.expectedAssets]).
 * - Un fallo de un track no aborta los demás: al finalizar, todos capturados
 *   es `COMPLETED`, algunos `PARTIAL` y ninguno `FAILED`.
 * - `StopRequested` pasa por `Stopping` mientras los tracks en curso se
 *   resuelven; con todos resueltos finaliza.
 * - `Interrupt` finaliza como `PARTIAL` si hay algún original capturado y
 *   `FAILED` si no hay ninguno.
 * - La transcripción sólo se encola si hay audio capturado; la captura nunca
 *   espera al STT.
 * - Un evento inválido no modifica el estado y devuelve un [CaptureRejection].
 */
class CaptureMachine private constructor(val state: CaptureSessionState) {

    fun handle(event: CaptureEvent): CaptureTransition = when (val current = state) {
        is CaptureSessionState.Idle -> handleIdle(event)
        is CaptureSessionState.Recording -> handleRecording(current, event)
        is CaptureSessionState.Stopping -> handleStopping(current, event)
        is CaptureSessionState.Finished ->
            reject(CaptureRejectionCodes.SESSION_FINISHED, "La sesión ya terminó")
    }

    private fun handleIdle(event: CaptureEvent): CaptureTransition {
        return when (event) {
            is CaptureEvent.Start -> {
                if (event.atMillis < 0) {
                    return reject(
                        CaptureRejectionCodes.INVALID_TIMESTAMP,
                        "El timestamp de inicio no puede ser negativo"
                    )
                }
                val tracks = LinkedHashMap<AssetType, CaptureTrackState>()
                for (assetType in event.mode.expectedAssets) {
                    tracks[assetType] = CaptureTrackState.Pending(assetType)
                }
                accept(
                    nextState = CaptureSessionState.Recording(
                        recordId = event.recordId,
                        mode = event.mode,
                        startedAt = event.atMillis,
                        tracks = tracks
                    ),
                    effects = listOf(
                        CaptureEffect.PersistRecording(
                            recordId = event.recordId,
                            mode = event.mode,
                            startedAt = event.atMillis
                        )
                    )
                )
            }

            else -> reject(
                CaptureRejectionCodes.NO_ACTIVE_SESSION,
                "No hay una sesión de captura activa"
            )
        }
    }

    private fun handleRecording(
        session: CaptureSessionState.Recording,
        event: CaptureEvent
    ): CaptureTransition {
        return when (event) {
            is CaptureEvent.Start -> reject(
                CaptureRejectionCodes.SESSION_ALREADY_STARTED,
                "Ya existe una sesión de captura activa"
            )

            is CaptureEvent.TrackStarted -> {
                if (event.atMillis < session.startedAt) {
                    return reject(
                        CaptureRejectionCodes.INVALID_TIMESTAMP,
                        "TrackStarted anterior al inicio de la sesión"
                    )
                }
                when (val track = session.tracks[event.assetType]) {
                    null -> reject(
                        CaptureRejectionCodes.TRACK_NOT_IN_PLAN,
                        "El track ${event.assetType} no pertenece al plan de ${session.mode}"
                    )

                    is CaptureTrackState.Pending -> accept(
                        session.copy(
                            tracks = session.tracks + (
                                event.assetType to CaptureTrackState.Active(
                                    assetType = event.assetType,
                                    startedAt = event.atMillis
                                )
                            )
                        )
                    )

                    is CaptureTrackState.Active -> reject(
                        CaptureRejectionCodes.TRACK_ALREADY_STARTED,
                        "El track ${event.assetType} ya está activo"
                    )

                    is CaptureTrackState.Captured,
                    is CaptureTrackState.Failed -> reject(
                        CaptureRejectionCodes.TRACK_ALREADY_FINISHED,
                        "El track ${event.assetType} ya terminó"
                    )
                }
            }

            is CaptureEvent.TrackCaptured -> {
                if (event.atMillis < session.startedAt) {
                    return reject(
                        CaptureRejectionCodes.INVALID_TIMESTAMP,
                        "TrackCaptured anterior al inicio de la sesión"
                    )
                }
                when (val track = session.tracks[event.assetType]) {
                    null -> reject(
                        CaptureRejectionCodes.TRACK_NOT_IN_PLAN,
                        "El track ${event.assetType} no pertenece al plan de ${session.mode}"
                    )

                    is CaptureTrackState.Pending -> reject(
                        CaptureRejectionCodes.TRACK_NOT_ACTIVE,
                        "El track ${event.assetType} no se inició"
                    )

                    is CaptureTrackState.Active -> {
                        if (event.atMillis < track.startedAt) {
                            return reject(
                                CaptureRejectionCodes.INVALID_TIMESTAMP,
                                "TrackCaptured anterior al inicio del track"
                            )
                        }
                        accept(
                            session.copy(
                                tracks = session.tracks + (
                                    event.assetType to CaptureTrackState.Captured(
                                        assetType = event.assetType,
                                        finishedAt = event.atMillis
                                    )
                                )
                            )
                        )
                    }

                    is CaptureTrackState.Captured,
                    is CaptureTrackState.Failed -> reject(
                        CaptureRejectionCodes.TRACK_ALREADY_FINISHED,
                        "El track ${event.assetType} ya terminó"
                    )
                }
            }

            is CaptureEvent.TrackFailed -> {
                if (event.errorCode.isBlank()) {
                    return reject(
                        CaptureRejectionCodes.INVALID_ERROR_CODE,
                        "El código de error del track no puede estar vacío"
                    )
                }
                if (event.atMillis < session.startedAt) {
                    return reject(
                        CaptureRejectionCodes.INVALID_TIMESTAMP,
                        "TrackFailed anterior al inicio de la sesión"
                    )
                }
                when (val track = session.tracks[event.assetType]) {
                    null -> reject(
                        CaptureRejectionCodes.TRACK_NOT_IN_PLAN,
                        "El track ${event.assetType} no pertenece al plan de ${session.mode}"
                    )

                    is CaptureTrackState.Pending,
                    is CaptureTrackState.Active -> {
                        if (track is CaptureTrackState.Active && event.atMillis < track.startedAt) {
                            return reject(
                                CaptureRejectionCodes.INVALID_TIMESTAMP,
                                "TrackFailed anterior al inicio del track"
                            )
                        }
                        accept(
                            session.copy(
                                tracks = session.tracks + (
                                    event.assetType to CaptureTrackState.Failed(
                                        assetType = event.assetType,
                                        finishedAt = event.atMillis,
                                        errorCode = event.errorCode.trim()
                                    )
                                )
                            )
                        )
                    }

                    is CaptureTrackState.Captured,
                    is CaptureTrackState.Failed -> reject(
                        CaptureRejectionCodes.TRACK_ALREADY_FINISHED,
                        "El track ${event.assetType} ya terminó"
                    )
                }
            }

            is CaptureEvent.StopRequested -> {
                if (event.atMillis < session.startedAt) {
                    return reject(
                        CaptureRejectionCodes.INVALID_TIMESTAMP,
                        "StopRequested anterior al inicio de la sesión"
                    )
                }
                val unresolved = unresolvedTracks(session.tracks)
                if (unresolved.isEmpty()) {
                    return finalize(
                        recordId = session.recordId,
                        mode = session.mode,
                        startedAt = session.startedAt,
                        finishedAt = event.atMillis,
                        tracks = session.tracks,
                        interruptionCode = null
                    )
                }
                accept(
                    nextState = CaptureSessionState.Stopping(
                        recordId = session.recordId,
                        mode = session.mode,
                        startedAt = session.startedAt,
                        stopRequestedAt = event.atMillis,
                        tracks = session.tracks
                    ),
                    effects = listOf(CaptureEffect.StopTracks(unresolved))
                )
            }

            is CaptureEvent.Interrupt -> {
                if (event.errorCode.isBlank()) {
                    return reject(
                        CaptureRejectionCodes.INVALID_ERROR_CODE,
                        "El código de interrupción no puede estar vacío"
                    )
                }
                if (event.atMillis < session.startedAt) {
                    return reject(
                        CaptureRejectionCodes.INVALID_TIMESTAMP,
                        "Interrupt anterior al inicio de la sesión"
                    )
                }
                finalize(
                    recordId = session.recordId,
                    mode = session.mode,
                    startedAt = session.startedAt,
                    finishedAt = event.atMillis,
                    tracks = session.tracks,
                    interruptionCode = event.errorCode.trim()
                )
            }
        }
    }

    private fun handleStopping(
        session: CaptureSessionState.Stopping,
        event: CaptureEvent
    ): CaptureTransition {
        return when (event) {
            is CaptureEvent.Start -> reject(
                CaptureRejectionCodes.SESSION_ALREADY_STARTED,
                "La sesión ya está deteniéndose"
            )

            is CaptureEvent.TrackStarted -> reject(
                CaptureRejectionCodes.CAPTURE_STOPPING,
                "No se pueden iniciar tracks después de solicitar la parada"
            )

            is CaptureEvent.TrackCaptured -> {
                if (event.atMillis < session.startedAt) {
                    return reject(
                        CaptureRejectionCodes.INVALID_TIMESTAMP,
                        "TrackCaptured anterior al inicio de la sesión"
                    )
                }
                when (val track = session.tracks[event.assetType]) {
                    null -> reject(
                        CaptureRejectionCodes.TRACK_NOT_IN_PLAN,
                        "El track ${event.assetType} no pertenece al plan de ${session.mode}"
                    )

                    is CaptureTrackState.Pending -> reject(
                        CaptureRejectionCodes.TRACK_NOT_ACTIVE,
                        "El track ${event.assetType} no se inició"
                    )

                    is CaptureTrackState.Active -> {
                        if (event.atMillis < track.startedAt) {
                            return reject(
                                CaptureRejectionCodes.INVALID_TIMESTAMP,
                                "TrackCaptured anterior al inicio del track"
                            )
                        }
                        resolveStopping(
                            session = session,
                            updatedTracks = session.tracks + (
                                event.assetType to CaptureTrackState.Captured(
                                    assetType = event.assetType,
                                    finishedAt = event.atMillis
                                )
                            ),
                            atMillis = event.atMillis
                        )
                    }

                    is CaptureTrackState.Captured,
                    is CaptureTrackState.Failed -> reject(
                        CaptureRejectionCodes.TRACK_ALREADY_FINISHED,
                        "El track ${event.assetType} ya terminó"
                    )
                }
            }

            is CaptureEvent.TrackFailed -> {
                if (event.errorCode.isBlank()) {
                    return reject(
                        CaptureRejectionCodes.INVALID_ERROR_CODE,
                        "El código de error del track no puede estar vacío"
                    )
                }
                if (event.atMillis < session.startedAt) {
                    return reject(
                        CaptureRejectionCodes.INVALID_TIMESTAMP,
                        "TrackFailed anterior al inicio de la sesión"
                    )
                }
                when (val track = session.tracks[event.assetType]) {
                    null -> reject(
                        CaptureRejectionCodes.TRACK_NOT_IN_PLAN,
                        "El track ${event.assetType} no pertenece al plan de ${session.mode}"
                    )

                    is CaptureTrackState.Pending,
                    is CaptureTrackState.Active -> {
                        if (track is CaptureTrackState.Active && event.atMillis < track.startedAt) {
                            return reject(
                                CaptureRejectionCodes.INVALID_TIMESTAMP,
                                "TrackFailed anterior al inicio del track"
                            )
                        }
                        resolveStopping(
                            session = session,
                            updatedTracks = session.tracks + (
                                event.assetType to CaptureTrackState.Failed(
                                    assetType = event.assetType,
                                    finishedAt = event.atMillis,
                                    errorCode = event.errorCode.trim()
                                )
                            ),
                            atMillis = event.atMillis
                        )
                    }

                    is CaptureTrackState.Captured,
                    is CaptureTrackState.Failed -> reject(
                        CaptureRejectionCodes.TRACK_ALREADY_FINISHED,
                        "El track ${event.assetType} ya terminó"
                    )
                }
            }

            is CaptureEvent.StopRequested -> reject(
                CaptureRejectionCodes.ALREADY_STOPPING,
                "La sesión ya está deteniéndose"
            )

            is CaptureEvent.Interrupt -> {
                if (event.errorCode.isBlank()) {
                    return reject(
                        CaptureRejectionCodes.INVALID_ERROR_CODE,
                        "El código de interrupción no puede estar vacío"
                    )
                }
                if (event.atMillis < session.startedAt) {
                    return reject(
                        CaptureRejectionCodes.INVALID_TIMESTAMP,
                        "Interrupt anterior al inicio de la sesión"
                    )
                }
                finalize(
                    recordId = session.recordId,
                    mode = session.mode,
                    startedAt = session.startedAt,
                    finishedAt = maxOf(session.stopRequestedAt, event.atMillis),
                    tracks = session.tracks,
                    interruptionCode = event.errorCode.trim()
                )
            }
        }
    }

    private fun resolveStopping(
        session: CaptureSessionState.Stopping,
        updatedTracks: Map<AssetType, CaptureTrackState>,
        atMillis: Long
    ): CaptureTransition {
        if (updatedTracks.values.any { !it.isTerminal }) {
            return accept(session.copy(tracks = updatedTracks))
        }
        return finalize(
            recordId = session.recordId,
            mode = session.mode,
            startedAt = session.startedAt,
            finishedAt = maxOf(session.stopRequestedAt, atMillis),
            tracks = updatedTracks,
            interruptionCode = null
        )
    }

    private fun finalize(
        recordId: UUID,
        mode: CaptureMode,
        startedAt: Long,
        finishedAt: Long,
        tracks: Map<AssetType, CaptureTrackState>,
        interruptionCode: String?
    ): CaptureTransition {
        val expectedCount = tracks.size
        val capturedTypes = tracks.values
            .filterIsInstance<CaptureTrackState.Captured>()
            .map { it.assetType }
            .toSet()
        val firstFailure = tracks.values
            .filterIsInstance<CaptureTrackState.Failed>()
            .firstOrNull()

        val state: CaptureState
        val errorCode: String?
        if (interruptionCode != null) {
            errorCode = interruptionCode
            state = if (capturedTypes.isEmpty()) CaptureState.FAILED else CaptureState.PARTIAL
        } else if (expectedCount == 0) {
            state = CaptureState.COMPLETED
            errorCode = null
        } else if (capturedTypes.size == expectedCount) {
            state = CaptureState.COMPLETED
            errorCode = null
        } else if (capturedTypes.isNotEmpty()) {
            state = CaptureState.PARTIAL
            errorCode = firstFailure?.errorCode ?: CaptureRejectionCodes.TRACK_NOT_CAPTURED
        } else {
            state = CaptureState.FAILED
            errorCode = firstFailure?.errorCode ?: CaptureRejectionCodes.CAPTURE_FAILED
        }

        val queueTranscription = capturedTypes.any {
            it == AssetType.AUDIO || it == AssetType.VOICE_NOTE
        }
        val effectiveFinishedAt = maxOf(finishedAt, startedAt)
        val finished = CaptureSessionState.Finished(
            recordId = recordId,
            mode = mode,
            startedAt = startedAt,
            finishedAt = effectiveFinishedAt,
            state = state,
            errorCode = errorCode,
            tracks = tracks,
            transcriptionQueued = queueTranscription
        )
        return accept(
            nextState = finished,
            effects = listOf(
                CaptureEffect.PersistFinalState(
                    recordId = recordId,
                    state = state,
                    errorCode = errorCode,
                    finishedAt = effectiveFinishedAt,
                    queueTranscription = queueTranscription
                )
            )
        )
    }

    private fun unresolvedTracks(
        tracks: Map<AssetType, CaptureTrackState>
    ): Set<AssetType> {
        val unresolved = LinkedHashSet<AssetType>()
        for (track in tracks.values) {
            if (!track.isTerminal) unresolved.add(track.assetType)
        }
        return unresolved
    }

    private fun accept(
        nextState: CaptureSessionState,
        effects: List<CaptureEffect> = emptyList()
    ): CaptureTransition {
        return CaptureTransition(
            machine = CaptureMachine(nextState),
            effects = effects,
            rejection = null
        )
    }

    private fun reject(code: String, message: String): CaptureTransition {
        return CaptureTransition(
            machine = this,
            effects = emptyList(),
            rejection = CaptureRejection(code = code, message = message)
        )
    }

    companion object {
        fun idle(): CaptureMachine = CaptureMachine(CaptureSessionState.Idle)
    }
}
