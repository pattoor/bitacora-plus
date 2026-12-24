package com.pattoor.bitacora.transcription

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class VoskModelDescriptor(
    val id: String,
    val version: String,
    val sourceUrl: String,
    val sha256: String,
    val compressedSizeBytes: Long,
)

data class DownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long?,
)

class VoskModelManager(private val context: Context) {
    companion object {
        val SPANISH_SMALL = VoskModelDescriptor(
            id = "vosk-model-small-es",
            version = "0.42",
            sourceUrl = "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip",
            sha256 = "09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f",
            compressedSizeBytes = 39_817_833L,
        )
    }

    private val root: File
        get() = File(context.noBackupFilesDir, "vosk/models")

    fun modelDirectory(descriptor: VoskModelDescriptor = SPANISH_SMALL): File =
        File(root, "${descriptor.id}-${descriptor.version}")

    fun isInstalled(descriptor: VoskModelDescriptor = SPANISH_SMALL): Boolean {
        val directory = modelDirectory(descriptor)
        return File(directory, ".installed").isFile &&
            directory.listFiles()?.any { it.isDirectory || it.isFile && it.name != ".installed" } == true
    }

    suspend fun installFromUrl(
        descriptor: VoskModelDescriptor = SPANISH_SMALL,
        onProgress: (DownloadProgress) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val temporaryZip = File(context.cacheDir, "${descriptor.id}-${descriptor.version}.zip.part")
            temporaryZip.parentFile?.mkdirs()
            URL(descriptor.sourceUrl).openConnection().let { connection ->
                (connection as? HttpURLConnection)?.apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                }
                try {
                    if (connection is HttpURLConnection) {
                        require(connection.responseCode in 200..299) {
                            "Model download returned HTTP ${connection.responseCode}"
                        }
                    }
                    connection.getInputStream().use { input ->
                        val expected = connection.contentLengthLong.takeIf { it > 0 }
                        copyAndHash(input, temporaryZip, expected, onProgress)
                    }
                } finally {
                    (connection as? HttpURLConnection)?.disconnect()
                }
            }
            require(sha256(temporaryZip) == descriptor.sha256) {
                "Vosk model checksum mismatch"
            }
            installZip(temporaryZip.inputStream(), descriptor)
            temporaryZip.delete()
            Unit
        }
    }.onFailure {
        File(context.cacheDir, "${descriptor.id}-${descriptor.version}.zip.part").delete()
    }

    suspend fun installFromUri(
        uri: Uri,
        descriptor: VoskModelDescriptor = SPANISH_SMALL,
        onProgress: (DownloadProgress) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val temporaryZip = File(context.cacheDir, "${descriptor.id}-${descriptor.version}.local.part")
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Could not open model package" }
                copyAndHash(input, temporaryZip, null, onProgress)
            }
            require(sha256(temporaryZip) == descriptor.sha256) {
                "Vosk model checksum mismatch"
            }
            installZip(temporaryZip.inputStream(), descriptor)
            temporaryZip.delete()
            Unit
        }
    }.onFailure {
        File(context.cacheDir, "${descriptor.id}-${descriptor.version}.local.part").delete()
    }

    fun remove(descriptor: VoskModelDescriptor = SPANISH_SMALL): Boolean =
        modelDirectory(descriptor).deleteRecursively()

    private fun installZip(input: InputStream, descriptor: VoskModelDescriptor) {
        val temporaryDirectory = File(root, ".${descriptor.id}-${descriptor.version}.extracting")
        temporaryDirectory.deleteRecursively()
        require(temporaryDirectory.mkdirs()) { "Could not create model staging directory" }
        try {
            input.use { SafeZipExtractor.extract(it, temporaryDirectory) }
            val topLevel = temporaryDirectory.listFiles().orEmpty()
                .filterNot { it.name == ".installed" }
            require(topLevel.size == 1 && topLevel.single().isDirectory) {
                "Unexpected Vosk model archive layout"
            }
            val target = modelDirectory(descriptor)
            target.deleteRecursively()
            require(target.mkdirs()) { "Could not create model directory" }
            topLevel.single().listFiles().orEmpty().forEach { child ->
                child.copyRecursively(File(target, child.name), overwrite = false)
            }
            File(target, ".installed").writeText(
                "id=${descriptor.id}\nversion=${descriptor.version}\nsha256=${descriptor.sha256}\n",
            )
        } finally {
            temporaryDirectory.deleteRecursively()
        }
    }

    private fun copyAndHash(
        input: InputStream,
        destination: File,
        totalBytes: Long?,
        onProgress: (DownloadProgress) -> Unit,
    ) {
        var copied = 0L
        destination.outputStream().buffered().use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                copied += read
                require(copied <= 512L * 1024L * 1024L) { "Model package is too large" }
                output.write(buffer, 0, read)
                onProgress(DownloadProgress(copied, totalBytes))
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

