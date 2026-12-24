package com.pattoor.bitacora.updater

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DownloadStatus(val downloadedBytes: Long, val totalBytes: Long?)

class ApkDownloader {
    suspend fun download(
        asset: ReleaseAsset,
        destination: File,
        onProgress: (DownloadStatus) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(asset.downloadUrl.startsWith("https://")) { "Release URL must use HTTPS" }
            destination.parentFile?.mkdirs()
            val connection = URL(asset.downloadUrl).openConnection() as HttpURLConnection
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.instanceFollowRedirects = true
            connection.requestMethod = "GET"
            try {
                require(connection.responseCode in 200..299) {
                    "Download returned HTTP ${connection.responseCode}"
                }
                connection.inputStream.use { input ->
                    destination.outputStream().buffered().use { output ->
                        val total = connection.contentLengthLong.takeIf { it > 0 }
                            ?: asset.sizeBytes.takeIf { it > 0 }
                        var downloaded = 0L
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            downloaded += read
                            require(downloaded <= 500L * 1024L * 1024L) { "APK is too large" }
                            output.write(buffer, 0, read)
                            onProgress(DownloadStatus(downloaded, total))
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
            destination
        }.onFailure { destination.delete() }
    }
}

