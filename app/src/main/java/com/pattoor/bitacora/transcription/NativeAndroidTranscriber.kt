package com.pattoor.bitacora.transcription

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Experimental provider for an already-saved WAV/PCM source. It intentionally
 * creates the on-device recognizer only; cloud-capable SpeechRecognizer is
 * never selected as a silent fallback.
 */
class NativeAndroidTranscriber(
    private val context: Context,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
) : Transcriber {
    override val provider: TranscriptionProvider = TranscriptionProvider.NATIVE_ANDROID
    private val mutex = Mutex()

    override suspend fun availability(languageTag: String): TranscriberAvailability {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return TranscriberAvailability.Unavailable("On-device recognition requires API 31+")
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return TranscriberAvailability.Unavailable("No Android recognition service is installed")
        }
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            return TranscriberAvailability.Unavailable("On-device recognition is not available")
        }
        if (languageTag.isBlank()) {
            return TranscriberAvailability.Unavailable("Language tag is blank")
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return TranscriberAvailability.Unavailable(
                "Existing audio input requires API 33+ EXTRA_AUDIO_SOURCE",
            )
        }
        return TranscriberAvailability.Available
    }

    override suspend fun transcribe(
        audioFile: File,
        languageTag: String,
    ): Result<TranscriptionResult> = mutex.withLock {
        val startedAt = System.currentTimeMillis()
        val available = availability(languageTag)
        if (available !is TranscriberAvailability.Available) {
            return@withLock Result.failure(
                IllegalStateException((available as TranscriberAvailability.Unavailable).reason),
            )
        }
        if (!audioFile.isFile || audioFile.length() == 0L) {
            return@withLock Result.failure(IllegalArgumentException("Audio file is missing or empty"))
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return@withLock Result.failure(
                IllegalStateException("Existing audio input requires API 33+"),
            )
        }

        withContext(Dispatchers.Main.immediate) {
            runCatching {
                transcribeOnMain(audioFile, languageTag)
            }.map { text ->
                TranscriptionResult(
                    text = text.trim(),
                    provider = provider,
                    processingTimeMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0),
                )
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun transcribeOnMain(
        audioFile: File,
        languageTag: String,
    ): String = suspendCancellableCoroutine { continuation ->
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        val descriptor = ParcelFileDescriptor.open(
            audioFile,
            ParcelFileDescriptor.MODE_READ_ONLY,
        )
        val finished = AtomicBoolean(false)
        val finish: (Result<String>) -> Unit = { result ->
            if (finished.compareAndSet(false, true)) {
                runCatching { descriptor.close() }
                recognizer.destroy()
                if (continuation.isActive) {
                    continuation.resumeWith(result)
                }
            }
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onError(error: Int) {
                finish(Result.failure(IllegalStateException("Native recognizer error: $error")))
            }

            override fun onResults(results: Bundle?) {
                val values = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = values?.firstOrNull().orEmpty()
                if (text.isBlank()) {
                    finish(Result.failure(IllegalStateException("Native recognizer returned no text")))
                } else {
                    finish(Result.success(text))
                }
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, descriptor)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16_000)
        }
        try {
            recognizer.startListening(intent)
        } catch (error: Throwable) {
            finish(Result.failure(error))
        }

        continuation.invokeOnCancellation {
            mainHandler.post {
                if (finished.compareAndSet(false, true)) {
                    runCatching { recognizer.cancel() }
                    runCatching { recognizer.destroy() }
                    runCatching { descriptor.close() }
                }
            }
        }
    }
}

