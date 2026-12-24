package com.pattoor.bitacora.updater

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

class GitHubReleaseChecker(
    private val owner: String = "pattoor",
    private val repository: String = "bitacora-plus",
    private val connectionFactory: (String) -> HttpURLConnection = { url ->
        URL(url).openConnection() as HttpURLConnection
    },
) {
    fun check(currentVersionCode: Long, currentVersionName: String): UpdateDecision {
        return runCatching {
            val endpoint = "https://api.github.com/repos/$owner/$repository/releases/latest"
            val connection = connectionFactory(endpoint).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "BitacoraMultimedia/$currentVersionName")
            }
            try {
                if (connection.responseCode !in 200..299) {
                    return UpdateDecision.Invalid("GitHub returned HTTP ${connection.responseCode}")
                }
                parseRelease(
                    JSONObject(
                        connection.inputStream.bufferedReader().use { reader -> reader.readText() },
                    ),
                )
            } finally {
                connection.disconnect()
            }
        }.getOrElse { error ->
            UpdateDecision.Invalid(error.message ?: error::class.java.simpleName)
        }.let { decision ->
            if (decision is UpdateDecision.Available &&
                decision.release.versionCode <= currentVersionCode
            ) {
                UpdateDecision.UpToDate
            } else {
                decision
            }
        }
    }

    private fun parseRelease(json: JSONObject): UpdateDecision {
        val tag = json.optString("tag_name")
        val versionName = tag.removePrefix("v")
        val versionCode = parseVersionCode(versionName)
            ?: return UpdateDecision.Invalid("Release version is not semver: $versionName")
        val apk = json.optJSONArray("assets")?.asSequence()
            ?.map { it as JSONObject }
            ?.firstOrNull { it.optString("name").endsWith(".apk") }
            ?: return UpdateDecision.Invalid("Release has no APK asset")
        val checksum = json.optJSONArray("assets")?.asSequence()
            ?.map { it as JSONObject }
            ?.firstOrNull {
                val name = it.optString("name").lowercase()
                name.endsWith(".sha256") || name.contains("checksum")
            }
        val minimumSdk = json.optInt("minimum_sdk", 29)
        if (minimumSdk > android.os.Build.VERSION.SDK_INT) {
            return UpdateDecision.Invalid("Release requires Android API $minimumSdk")
        }
        return UpdateDecision.Available(
            ReleaseInfo(
                tagName = tag,
                versionName = versionName,
                versionCode = versionCode,
                minimumSdk = minimumSdk,
                apk = apk.toReleaseAsset(),
                checksum = checksum?.toReleaseAsset(),
                releaseUrl = json.optString("html_url"),
            ),
        )
    }

    private fun parseVersionCode(version: String): Long? {
        val parts = version.split('.')
        if (parts.size < 2 || parts.any { !it.all(Char::isDigit) }) return null
        val major = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val minor = parts.getOrNull(1)?.toLongOrNull() ?: return null
        val patch = parts.getOrNull(2)?.toLongOrNull() ?: 0L
        if (major < 0 || minor < 0 || patch < 0) return null
        return major * 1_000_000L + minor * 1_000L + patch
    }

    private fun JSONObject.toReleaseAsset(): ReleaseAsset = ReleaseAsset(
        name = getString("name"),
        downloadUrl = getString("browser_download_url"),
        sizeBytes = optLong("size", -1L),
    )
}

private fun JSONArray.asSequence(): Sequence<Any> = sequence {
    for (index in 0 until length()) yield(get(index))
}

