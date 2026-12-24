package com.pattoor.bitacora.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Produces a 16 kHz, mono, 16-bit PCM WAV suitable for the optional Vosk
 * provider. The source is AudioRecord.MIC only.
 */
class PcmWavAudioRecorder(
    private val context: Context,
    private val outputFile: File,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
) : AudioRecorder {
    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
    }

    private val running = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var worker: Thread? = null
    private var startedAt = 0L
    private var bytesWritten = 0L
    private var startError: Throwable? = null

    override suspend fun start(): Result<Unit> {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return Result.failure(SecurityException("RECORD_AUDIO permission is not granted"))
        }
        if (!running.compareAndSet(false, true)) {
            return Result.failure(IllegalStateException("Recorder already started"))
        }
        return try {
            outputFile.parentFile?.mkdirs()
            writeHeader(0L, reset = true)
            startError = null
            bytesWritten = 0L
            val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, ENCODING)
            require(minBuffer > 0) { "AudioRecord returned invalid buffer size: $minBuffer" }
            val bufferSize = (minBuffer * 2).coerceAtLeast(4096)
            val record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                CHANNEL_CONFIG,
                ENCODING,
                bufferSize,
            )
            require(record.state == AudioRecord.STATE_INITIALIZED) {
                record.release()
                "AudioRecord could not be initialized"
            }
            audioRecord = record
            startedAt = clock()
            record.startRecording()
            worker = thread(
                name = "bitacora-audio",
                isDaemon = true,
                start = true,
            ) {
                val pcm = ByteArray(bufferSize)
                try {
                    while (running.get()) {
                        val read = record.read(pcm, 0, pcm.size, AudioRecord.READ_BLOCKING)
                        if (read > 0) {
                            synchronized(this) {
                                outputFile.appendBytes(pcm.copyOf(read))
                                bytesWritten += read
                            }
                        } else if (read == AudioRecord.ERROR_DEAD_OBJECT) {
                            startError = IllegalStateException("AudioRecord died during capture")
                            running.set(false)
                        }
                    }
                } catch (error: Throwable) {
                    startError = error
                    running.set(false)
                }
            }
            Result.success(Unit)
        } catch (error: Throwable) {
            running.set(false)
            audioRecord?.release()
            audioRecord = null
            outputFile.delete()
            Result.failure(error)
        }
    }

    override suspend fun stop(): AudioRecordingResult {
        if (audioRecord == null && !running.get()) {
            return AudioRecordingResult(outputFile, 0L, false, "Recorder was not started")
        }
        running.set(false)
        runCatching { audioRecord?.stop() }
        worker?.join(2_000)
        worker = null
        audioRecord?.release()
        audioRecord = null
        val duration = (clock() - startedAt).coerceAtLeast(0)
        runCatching { writeHeader(bytesWritten, reset = false) }
            .onFailure { startError = it }
        val usable = startError == null && bytesWritten >= 2 && outputFile.isFile
        val result = AudioRecordingResult(
            file = outputFile,
            durationMs = duration,
            isUsable = usable,
            error = startError?.message,
        )
        startError = null
        bytesWritten = 0
        return result
    }

    override fun cancel() {
        running.set(false)
        runCatching { audioRecord?.stop() }
        worker?.join(2_000)
        worker = null
        audioRecord?.release()
        audioRecord = null
        outputFile.delete()
        bytesWritten = 0
        startError = null
    }

    private fun writeHeader(dataLength: Long, reset: Boolean) {
        RandomAccessFile(outputFile, "rw").use { file ->
            if (reset) file.setLength(0)
            file.seek(0)
            file.writeBytes("RIFF")
            file.writeIntLE((36L + dataLength).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            file.writeBytes("WAVE")
            file.writeBytes("fmt ")
            file.writeIntLE(16)
            file.writeShortLE(1)
            file.writeShortLE(1)
            file.writeIntLE(SAMPLE_RATE)
            file.writeIntLE(SAMPLE_RATE * 2)
            file.writeShortLE(2)
            file.writeShortLE(16)
            file.writeBytes("data")
            file.writeIntLE(dataLength.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }
    }

    private fun RandomAccessFile.writeIntLE(value: Int) {
        write(byteArrayOf(
            (value and 0xff).toByte(),
            (value shr 8 and 0xff).toByte(),
            (value shr 16 and 0xff).toByte(),
            (value shr 24 and 0xff).toByte(),
        ))
    }

    private fun RandomAccessFile.writeShortLE(value: Int) {
        write(byteArrayOf((value and 0xff).toByte(), (value shr 8 and 0xff).toByte()))
    }
}

