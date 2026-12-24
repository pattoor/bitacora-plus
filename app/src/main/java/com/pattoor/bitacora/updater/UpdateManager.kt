package com.pattoor.bitacora.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.pattoor.bitacora.BuildConfig
import com.pattoor.bitacora.settings.SettingsStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class UpdateManager(private val context: Context) {
    private val settings = SettingsStore(context)
    private val checker = GitHubReleaseChecker()

    suspend fun check(currentVersionCode: Long = currentVersionCode()): UpdateDecision =
        withContext(Dispatchers.IO) {
            checker.check(currentVersionCode, currentVersionName())
        }

    suspend fun shouldShowAtStartup(decision: UpdateDecision): Boolean {
        val release = (decision as? UpdateDecision.Available)?.release ?: return false
        val skipped = settings.settings.first().skippedVersionCode ?: return true
        return skipped != release.versionCode
    }

    suspend fun skip(versionCode: Long) {
        settings.setSkippedVersionCode(versionCode)
    }

    suspend fun downloadAndVerify(
        release: ReleaseInfo,
        onProgress: (DownloadStatus) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val checksumAsset = release.checksum
                ?: error("La release no publica un checksum SHA-256")
            val updateDirectory = File(context.cacheDir, "updates").apply { mkdirs() }
            val checksumFile = File(updateDirectory, "${release.versionName}.sha256")
            ApkDownloader().download(checksumAsset, checksumFile).getOrThrow()
            val expectedSha256 = CHECKSUM_PATTERN.find(checksumFile.readText())
                ?.groupValues
                ?.get(1)
                ?.lowercase()
                ?: error("Checksum de release inválido")
            val apk = File(updateDirectory, "bitacora-${release.versionName}.apk")
            ApkDownloader().download(release.apk, apk, onProgress).getOrThrow()
            ApkVerifier(context).verify(
                apk = apk,
                expectedPackageName = context.packageName,
                expectedVersionCode = release.versionCode,
                expectedCertificateSha256 = BuildConfig.RELEASE_CERTIFICATE_SHA256,
                expectedSha256 = expectedSha256,
            ).getOrThrow()
            apk
        }
    }

    fun installerIntent(apk: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            apk,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    @Suppress("DEPRECATION")
    private fun currentVersionCode(): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
    }

    private fun currentVersionName(): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    private companion object {
        val CHECKSUM_PATTERN = Regex("(?i)\\b([0-9a-f]{64})\\b")
    }
}

