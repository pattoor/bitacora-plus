package com.pattoor.bitacora.transcription

import java.io.File

class TranscriptionSelector(
    private val native: Transcriber,
    private val vosk: Transcriber,
) {
    suspend fun transcribe(
        mode: TranscriptionProvider,
        audioFile: File,
        languageTag: String,
    ): Result<TranscriptionResult> {
        return when (mode) {
            TranscriptionProvider.DISABLED -> Result.failure(
                IllegalStateException("Transcription is disabled"),
            )
            TranscriptionProvider.NATIVE_ANDROID -> native.transcribe(audioFile, languageTag)
            TranscriptionProvider.VOSK -> vosk.transcribe(audioFile, languageTag)
            TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK -> {
                val nativeResult = native.transcribe(audioFile, languageTag)
                if (nativeResult.isSuccess) nativeResult else vosk.transcribe(audioFile, languageTag)
            }
        }
    }
}

