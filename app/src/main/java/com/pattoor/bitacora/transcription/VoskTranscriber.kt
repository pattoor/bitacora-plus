package com.pattoor.bitacora.transcription

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.vosk.Model
import org.vosk.Recognizer

class VoskTranscriber(
    context: Context,
    private val modelManager: VoskModelManager = VoskModelManager(context),
) : Transcriber {
    override val provider: TranscriptionProvider = TranscriptionProvider.VOSK
    private val mutex = Mutex()
    private val closed = AtomicBoolean(false)

    override suspend fun availability(languageTag: String): TranscriberAvailability {
        if (closed.get()) return TranscriberAvailability.Unavailable("Provider is closed")
        if (languageTag.isBlank()) return TranscriberAvailability.Unavailable("Language tag is blank")
        if (!modelManager.isInstalled()) {
            return TranscriberAvailability.Unavailable("Vosk model is not installed")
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
        if (!WavHeaderForVosk.isPcm16Mono16k(audioFile)) {
            return@withLock Result.failure(
                IllegalArgumentException("Vosk requires a PCM 16-bit mono 16 kHz WAV file"),
            )
        }

        runCatching {
            val model = Model(modelManager.modelDirectory().absolutePath)
            try {
                val recognizer = Recognizer(model, 16_000f)
                try {
                    RandomAccessFile(audioFile, "r").use { input ->
                        input.skipBytes(WavHeaderForVosk.headerSize(audioFile))
                        val buffer = ByteArray(4096)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            recognizer.acceptWaveForm(buffer, read)
                        }
                    }
                    val result = parseText(recognizer.getFinalResult())
                    TranscriptionResult(
                        text = result,
                        provider = provider,
                        processingTimeMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0),
                    )
                } finally {
                    recognizer.close()
                }
            } finally {
                model.close()
            }
        }
    }

    fun close() {
        closed.set(true)
    }

    private fun parseText(json: String): String {
        val match = Regex("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").find(json)
        return match?.groupValues?.getOrNull(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\\\", "\\")
            .orEmpty()
            .trim()
    }
}

private object WavHeaderForVosk {
    fun isPcm16Mono16k(file: File): Boolean {
        if (!file.isFile || file.length() < 44) return false
        return runCatching {
            RandomAccessFile(file, "r").use { input ->
                val riff = ByteArray(4).also(input::readFully)
                input.skipBytes(4)
                val wave = ByteArray(4).also(input::readFully)
                val fmt = readShort(input)
                val channels = readShort(input)
                val sampleRate = readInt(input)
                val bits = run {
                    input.skipBytes(6)
                    readShort(input)
                }
                riff.contentEquals("RIFF".toByteArray()) &&
                    wave.contentEquals("WAVE".toByteArray()) &&
                    fmt == 1 && channels == 1 && sampleRate == 16_000 && bits == 16
            }
        }.getOrDefault(false)
    }

    fun headerSize(file: File): Int = 44

    private fun readShort(input: RandomAccessFile): Int {
        val low = input.read()
        val high = input.read()
        return if (low < 0 || high < 0) -1 else low or (high shl 8)
    }

    private fun readInt(input: RandomAccessFile): Int {
        val b0 = input.read()
        val b1 = input.read()
        val b2 = input.read()
        val b3 = input.read()
        return if (b0 < 0 || b1 < 0 || b2 < 0 || b3 < 0) {
            -1
        } else {
            b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }
    }
}

