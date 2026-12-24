package com.pattoor.bitacora.transcription

import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptionSelectorTest {
    @Test
    fun automaticModeFallsBackOnlyToTheExplicitLocalProvider() = runTest {
        val native = FakeTranscriber(
            provider = TranscriptionProvider.NATIVE_ANDROID,
            result = Result.failure(IllegalStateException("native unavailable")),
        )
        val vosk = FakeTranscriber(
            provider = TranscriptionProvider.VOSK,
            result = Result.success(
                TranscriptionResult("texto local", TranscriptionProvider.VOSK, 10),
            ),
        )

        val result = TranscriptionSelector(native, vosk).transcribe(
            TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK,
            File("audio.wav"),
            "es-ES",
        )

        assertTrue(result.isSuccess)
        assertEquals(TranscriptionProvider.VOSK, result.getOrThrow().provider)
        assertTrue(native.calls == 1 && vosk.calls == 1)
    }

    @Test
    fun disabledModeDoesNotCallAnyProvider() = runTest {
        val native = FakeTranscriber(TranscriptionProvider.NATIVE_ANDROID, Result.success(null))
        val vosk = FakeTranscriber(TranscriptionProvider.VOSK, Result.success(null))

        val result = TranscriptionSelector(native, vosk).transcribe(
            TranscriptionProvider.DISABLED,
            File("audio.wav"),
            "es-ES",
        )

        assertTrue(result.isFailure)
        assertEquals(0, native.calls + vosk.calls)
    }

    @Test
    fun automaticModeReportsBothLocalFailures() = runTest {
        val native = FakeTranscriber(
            provider = TranscriptionProvider.NATIVE_ANDROID,
            result = Result.failure(IllegalStateException("sin reconocimiento local")),
        )
        val vosk = FakeTranscriber(
            provider = TranscriptionProvider.VOSK,
            result = Result.failure(IllegalArgumentException("falta el modelo")),
        )

        val result = TranscriptionSelector(native, vosk).transcribe(
            TranscriptionProvider.AUTOMATIC_OFFLINE_FALLBACK,
            File("audio.wav"),
            "es-ES",
        )

        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertTrue(message.contains("sin reconocimiento local"))
        assertTrue(message.contains("falta el modelo"))
    }

    private class FakeTranscriber(
        override val provider: TranscriptionProvider,
        private val result: Result<TranscriptionResult?>,
    ) : Transcriber {
        var calls: Int = 0

        override suspend fun availability(languageTag: String): TranscriberAvailability =
            TranscriberAvailability.Available

        override suspend fun transcribe(
            audioFile: File,
            languageTag: String,
        ): Result<TranscriptionResult> {
            calls++
            return result.map { requireNotNull(it) }
        }
    }
}

