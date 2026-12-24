package com.pattoor.bitacora.updater

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Long,
    val minimumSdk: Int,
    val apk: ReleaseAsset,
    val checksum: ReleaseAsset?,
    val releaseUrl: String,
)

sealed interface UpdateDecision {
    data object UpToDate : UpdateDecision
    data class Available(val release: ReleaseInfo) : UpdateDecision
    data class Invalid(val reason: String) : UpdateDecision
}

