package com.pattoor.bitacora.storage

import com.pattoor.bitacora.domain.AssetState
import com.pattoor.bitacora.domain.AssetStore
import com.pattoor.bitacora.domain.BinaryWriter
import com.pattoor.bitacora.domain.StoredAsset
import com.pattoor.bitacora.domain.Uuids
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Almacén privado bajo `filesDir/records/<recordId>/`. No usa almacenamiento
 * externo ni rutas públicas. Las escrituras se publican con rename atómico
 * después de `fsync`; un fallo deja el asset existente intacto.
 */
class PrivateAssetStore(filesDir: File) : AssetStore {
    private val baseDir: File = filesDir
    private val baseCanonical: File = filesDir.canonicalFile

    override fun resolve(relativePath: String): File? {
        if (!AssetPaths.isValidRelativePath(relativePath)) return null
        val candidate = File(baseDir, relativePath)
        val canonical = try {
            candidate.canonicalFile
        } catch (_: IOException) {
            return null
        }
        if (!isInsideBase(canonical)) return null
        return canonical
    }

    override fun listRecordFiles(recordId: UUID): List<File> {
        val directory = try {
            recordDir(recordId)
        } catch (_: IOException) {
            return emptyList()
        }
        if (!isInsideBase(directory) || !directory.isDirectory) return emptyList()
        val relativeDir = AssetPaths.recordRelativeDir(recordId)
        val children = directory.listFiles() ?: return emptyList()
        return children.asSequence()
            .filter { !it.name.startsWith(".") }
            .filter { AssetPaths.isValidRelativePath("$relativeDir/${it.name}") }
            .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
            .sortedBy { it.name }
            .toList()
    }

    override fun writeAsset(
        recordId: UUID,
        assetId: UUID,
        extension: String,
        writer: BinaryWriter
    ): StoredAsset {
        val relativePath = AssetPaths.relativePath(recordId, assetId, extension)
        val target = resolve(relativePath)
            ?: throw IOException("Ruta de asset privada inválida: $relativePath")
        val directory = target.parentFile
            ?: throw IOException("El asset no tiene directorio privado")
        if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("No se pudo crear el directorio privado del registro")
        }
        if (!directory.isDirectory) {
            throw IOException("La ruta del registro no es un directorio")
        }
        if (target.exists()) {
            throw IOException("El asset ya existe y no se sobrescribe: $relativePath")
        }

        val prefix = ".${Uuids.canonical(assetId)}."
        val temp = try {
            File.createTempFile(prefix, ".part", directory)
        } catch (error: IOException) {
            throw IOException("No se pudo crear el temporal del asset", error)
        }

        var published = false
        try {
            val digest = MessageDigest.getInstance(Checksums.SHA256_ALGORITHM)
            FileOutputStream(temp).use { fileOutput ->
                val buffered = BufferedOutputStream(fileOutput)
                val digestOutput = DigestOutputStream(buffered, digest)
                writer.write(digestOutput)
                digestOutput.flush()
                // Sincroniza los bytes antes de publicar con rename atómico.
                fileOutput.fd.sync()
            }
            val sizeBytes = temp.length()
            val sha256 = Checksums.toHex(digest.digest())
            if (target.exists()) {
                throw IOException("El asset apareció durante la escritura: $relativePath")
            }
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (error: AtomicMoveNotSupportedException) {
                throw IOException("El sistema de archivos no permite rename atómico", error)
            }
            published = true
            return StoredAsset(
                relativePath = relativePath,
                sizeBytes = sizeBytes,
                sha256 = sha256
            )
        } finally {
            if (!published && temp.exists()) {
                temp.delete()
            }
        }
    }

    override fun inspect(
        relativePath: String,
        expectedSizeBytes: Long,
        expectedSha256: String?
    ): AssetState {
        require(expectedSizeBytes >= 0) { "expectedSizeBytes debe ser no negativo" }
        require(expectedSha256 == null || Checksums.isValidSha256Hex(expectedSha256)) {
            "expectedSha256 debe ser hexadecimal en minúsculas de 64 caracteres"
        }
        val file = resolve(relativePath) ?: return AssetState.CORRUPT
        if (!file.exists()) return AssetState.MISSING
        if (Files.isSymbolicLink(file.toPath()) || !file.isFile) return AssetState.CORRUPT
        if (file.length() != expectedSizeBytes) return AssetState.CORRUPT
        if (expectedSha256 != null) {
            val actual = try {
                Checksums.sha256Hex(file)
            } catch (_: IOException) {
                return AssetState.CORRUPT
            }
            if (!Checksums.constantTimeEquals(actual, expectedSha256)) {
                return AssetState.CORRUPT
            }
        }
        return AssetState.PRESENT
    }

    override fun deleteAsset(relativePath: String): Boolean {
        val file = resolve(relativePath) ?: return false
        if (!file.exists()) return false
        if (Files.isSymbolicLink(file.toPath()) || !file.isFile) return false
        return file.delete()
    }

    override fun deleteRecordDirectory(recordId: UUID): Boolean {
        val directory = try {
            recordDir(recordId)
        } catch (_: IOException) {
            return false
        }
        val recordsBase = File(baseCanonical, AssetPaths.RECORDS_ROOT).canonicalFile
        if (directory.parentFile?.canonicalFile != recordsBase) return false
        if (!directory.exists()) return false
        if (Files.isSymbolicLink(directory.toPath())) return false
        return directory.deleteRecursively()
    }

    private fun recordDir(recordId: UUID): File =
        File(baseDir, AssetPaths.recordRelativeDir(recordId)).canonicalFile

    private fun isInsideBase(file: File): Boolean {
        val basePath = baseCanonical.path
        val path = file.path
        return path == basePath || path.startsWith(basePath + File.separator)
    }
}
