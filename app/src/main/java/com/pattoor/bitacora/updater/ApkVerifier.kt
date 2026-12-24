package com.pattoor.bitacora.updater

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

data class ApkVerification(
    val packageName: String,
    val versionCode: Long,
    val sha256: String,
    val certificateSha256: String,
)

class ApkVerifier(private val context: Context) {
    fun verify(
        apk: File,
        expectedPackageName: String,
        expectedVersionCode: Long,
        expectedCertificateSha256: String,
        expectedSha256: String,
    ): Result<ApkVerification> = runCatching {
        require(apk.isFile && apk.length() > 0) { "APK is missing or empty" }
        val packageInfo = context.packageManager.getPackageArchiveInfo(
            apk.absolutePath,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            },
        ) ?: error("APK package metadata is invalid")
        require(packageInfo.packageName == expectedPackageName) { "APK package mismatch" }
        val actualVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }
        require(actualVersionCode == expectedVersionCode) { "APK versionCode mismatch" }
        require(expectedCertificateSha256.matches(HEX_64)) {
            "Expected release certificate is not configured"
        }
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.signingInfo?.apkContentsSigners.orEmpty()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures.orEmpty()
        }
        require(signatures.isNotEmpty()) { "APK has no signing certificate" }
        val certificateHash = sha256(signatures.first().toByteArray())
        require(certificateHash == expectedCertificateSha256.lowercase()) {
            "APK signing certificate mismatch"
        }
        val fileHash = sha256(apk)
        require(fileHash == expectedSha256.lowercase()) { "APK checksum mismatch" }
        ApkVerification(
            packageName = packageInfo.packageName,
            versionCode = actualVersionCode,
            sha256 = fileHash,
            certificateSha256 = certificateHash,
        )
    }

    fun installerUri(apk: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", apk)

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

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

    private companion object {
        val HEX_64 = Regex("^[0-9a-fA-F]{64}$")
    }
}

