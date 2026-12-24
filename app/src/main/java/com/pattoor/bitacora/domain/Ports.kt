package com.pattoor.bitacora.domain

import java.io.File
import java.io.OutputStream
import java.util.UUID

fun interface TimeProvider {
    fun nowMillis(): Long
}

object SystemTimeProvider : TimeProvider {
    override fun nowMillis(): Long = System.currentTimeMillis()
}

/** Escritor de bytes para un asset; el store se encarga de `fsync` y rename. */
fun interface BinaryWriter {
    fun write(output: OutputStream)
}

/**
 * Almacenamiento privado de assets. Las rutas son relativas a `filesDir`
 * (`records/<recordId>/<assetId>.<ext>`) y nunca salen de ese directorio.
 */
interface AssetStore {
    /** Devuelve el fichero resuelto o `null` si la ruta no es segura/canónica. */
    fun resolve(relativePath: String): File?

    /** Ficheros finalizados del registro, sin temporales ni enlaces simbólicos. */
    fun listRecordFiles(recordId: UUID): List<File>

    /**
     * Escribe en un temporal, hace `flush`/`fsync`, calcula SHA-256 y publica
     * con rename atómico. Nunca sobrescribe un asset existente ni deja el
     * temporal tras un fallo.
     */
    fun writeAsset(
        recordId: UUID,
        assetId: UUID,
        extension: String,
        writer: BinaryWriter
    ): StoredAsset

    /** Comprueba presencia, tamaño y SHA-256 del asset. */
    fun inspect(
        relativePath: String,
        expectedSizeBytes: Long,
        expectedSha256: String?
    ): AssetState

    fun deleteAsset(relativePath: String): Boolean

    fun deleteRecordDirectory(recordId: UUID): Boolean
}
