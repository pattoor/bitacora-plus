package com.pattoor.bitacora.storage

import com.pattoor.bitacora.domain.Uuids
import java.util.Locale
import java.util.UUID

/**
 * Convenciones de rutas privadas: `records/<recordId>/<assetId>.<ext>`.
 * Todas las rutas usan UUID canónicos en minúsculas y extensión corta.
 */
object AssetPaths {
    const val RECORDS_ROOT: String = "records"

    private const val UUID_PATTERN =
        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
    private val RELATIVE_PATH_PATTERN =
        Regex("^$RECORDS_ROOT/$UUID_PATTERN/$UUID_PATTERN\\.[a-z0-9]{1,10}$")
    private val EXTENSION_PATTERN = Regex("^[a-z0-9]{1,10}$")

    fun normalizeExtension(extension: String): String {
        val normalized = extension.trim().removePrefix(".").lowercase(Locale.ROOT)
        require(EXTENSION_PATTERN.matches(normalized)) {
            "Extensión de asset inválida: $extension"
        }
        return normalized
    }

    fun recordRelativeDir(recordId: UUID): String =
        "$RECORDS_ROOT/${Uuids.canonical(recordId)}"

    fun relativePath(recordId: UUID, assetId: UUID, extension: String): String {
        val ext = normalizeExtension(extension)
        return "${recordRelativeDir(recordId)}/${Uuids.canonical(assetId)}.$ext"
    }

    fun isValidRelativePath(relativePath: String): Boolean =
        RELATIVE_PATH_PATTERN.matches(relativePath)

    fun belongsToRecord(relativePath: String, recordId: UUID): Boolean =
        isValidRelativePath(relativePath) &&
            relativePath.startsWith(recordRelativeDir(recordId) + "/")
}
