package com.pattoor.bitacora.storage

import java.util.Locale

/** MIME types soportados por el almacenamiento privado, sin dependencias Android. */
object AssetMimeTypes {
    private val MIME_TO_EXTENSION: Map<String, String> = linkedMapOf(
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/webp" to "webp",
        "audio/mp4" to "m4a",
        "audio/mpeg" to "mp3",
        "audio/wav" to "wav",
        "audio/x-wav" to "wav",
        "audio/ogg" to "ogg",
        "audio/webm" to "webm",
        "video/mp4" to "mp4",
        "video/webm" to "webm",
        "text/plain" to "txt"
    )

    private val EXTENSION_TO_MIME: Map<String, String> = linkedMapOf(
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "webp" to "image/webp",
        "m4a" to "audio/mp4",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "webm" to "video/webm",
        "mp4" to "video/mp4",
        "txt" to "text/plain"
    )

    fun extensionFor(mimeType: String): String? {
        val normalized = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
        return MIME_TO_EXTENSION[normalized]
    }

    fun mimeTypeFor(extension: String): String? {
        val normalized = extension.trim().removePrefix(".").lowercase(Locale.ROOT)
        return EXTENSION_TO_MIME[normalized]
    }
}
