package com.pattoor.bitacora.transcription

import java.io.File

enum class TranscriptionProvider {
    DISABLED,
    NATIVE_ANDROID,
    VOSK,
    AUTOMATIC_OFFLINE_FALLBACK,
}

sealed interface TranscriberAvailability {
    data object Available : TranscriberAvailability

    data class Unavailable(val reason: String) : TranscriberAvailability
}

data class TranscriptionResult(
    val text: String,
    val provider: TranscriptionProvider,
    val processingTimeMs: Long,
    val confidence: Float? = null,
)

interface Transcriber {
    val provider: TranscriptionProvider

    suspend fun availability(languageTag: String): TranscriberAvailability

    suspend fun transcribe(
        audioFile: File,
        languageTag: String,
    ): Result<TranscriptionResult>
}

