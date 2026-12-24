package com.pattoor.bitacora.domain

import java.util.UUID

/**
 * Entidades de dominio. Los textos se conservan exactamente como se
 * escribieron; las rutas de assets son relativas a `filesDir` y las valida
 * el puerto [AssetStore].
 */
data class Record(
    val id: UUID,
    val createdAt: Long,
    val updatedAt: Long,
    val title: String?,
    val description: String?,
    val mode: CaptureMode,
    val state: CaptureState,
    val transcript: String?,
    val transcriptProvider: String?,
    val transcriptStatus: TranscriptStatus,
    val favorite: Boolean,
    val categoryId: UUID?,
    val errorCode: String?
) {
    init {
        require(createdAt >= 0) { "createdAt debe ser no negativo" }
        require(updatedAt >= createdAt) { "updatedAt no puede ser anterior a createdAt" }
    }
}

data class Asset(
    val id: UUID,
    val recordId: UUID,
    val type: AssetType,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String?,
    val durationMs: Long?,
    val state: AssetState
) {
    init {
        require(relativePath.isNotBlank()) { "relativePath vacío" }
        require(mimeType.isNotBlank()) { "mimeType vacío" }
        require(sizeBytes >= 0) { "sizeBytes debe ser no negativo" }
        require(durationMs == null || durationMs >= 0) { "durationMs debe ser no negativo" }
        require(sha256 == null || isLowercaseSha256(sha256)) {
            "sha256 debe ser hexadecimal en minúsculas de 64 caracteres"
        }
    }

    private companion object {
        private val SHA256_PATTERN = Regex("^[0-9a-f]{64}$")

        fun isLowercaseSha256(value: String): Boolean = SHA256_PATTERN.matches(value)
    }
}

data class Category(
    val id: UUID,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    init {
        require(name.isNotBlank()) { "El nombre de la categoría no puede estar vacío" }
        require(createdAt >= 0) { "createdAt debe ser no negativo" }
        require(updatedAt >= createdAt) { "updatedAt no puede ser anterior a createdAt" }
    }
}

/** Resultado de escribir un asset de forma atómica en almacenamiento privado. */
data class StoredAsset(
    val relativePath: String,
    val sizeBytes: Long,
    val sha256: String
) {
    init {
        require(relativePath.isNotBlank()) { "relativePath vacío" }
        require(sizeBytes >= 0) { "sizeBytes debe ser no negativo" }
        require(Regex("^[0-9a-f]{64}$").matches(sha256)) {
            "sha256 debe ser hexadecimal en minúsculas de 64 caracteres"
        }
    }
}
