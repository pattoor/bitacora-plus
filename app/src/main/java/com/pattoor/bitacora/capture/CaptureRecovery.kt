package com.pattoor.bitacora.capture

import com.pattoor.bitacora.domain.CaptureState
import com.pattoor.bitacora.domain.Record

/**
 * Recuperación pura de registros que quedaron en `RECORDING` tras muerte del
 * proceso, reinicio o pérdida definitiva de la sesión.
 *
 * Nunca borra bytes ni assets: sólo decide el nuevo estado del registro. El
 * repositorio aplica el cambio de forma condicional (`WHERE state = 'RECORDING'`)
 * para no pisar una finalización tardía.
 */
object CaptureRecovery {
    const val ERROR_ABANDONED: String = "CAPTURE_ABANDONED"

    fun recoverAbandoned(
        record: Record,
        nowMillis: Long,
        reasonCode: String = ERROR_ABANDONED
    ): Record? {
        if (record.state != CaptureState.RECORDING) return null
        require(nowMillis >= 0) { "nowMillis debe ser no negativo" }
        require(reasonCode.isNotBlank()) { "reasonCode no puede estar vacío" }
        return record.copy(
            state = CaptureState.PARTIAL,
            updatedAt = maxOf(record.updatedAt, nowMillis),
            errorCode = reasonCode.trim()
        )
    }
}
