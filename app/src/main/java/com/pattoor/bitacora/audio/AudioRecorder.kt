package com.pattoor.bitacora.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.SystemClock
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AudioRecordingResult(
    val file: File,
    val durationMs: Long,
    val isUsable: Boolean,
    val error: String? = null,
)

interface AudioRecorder {
    suspend fun start(): Result<Unit>
    suspend fun stop(): AudioRecordingResult
    fun cancel()
}

/**
 * Records only the microphone input. It deliberately does not configure an
 * audio playback/internal-audio source.
 */
class MediaRecorderAudioRecorder(
    private val context: Context,
    private val outputFile: File,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
) : AudioRecorder {
    private var recorder: MediaRecorder? = null
    private var startedAt: Long? = null

    override suspend fun start(): Result<Unit> = withContext(Dispatchers.IO) {
        if (recorder != null) {
            return@withContext Result.failure(IllegalStateException("Recorder already started"))
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext Result.failure(
                SecurityException("RECORD_AUDIO permission is not granted"),
            )
        }
        try {
            outputFile.parentFile?.mkdirs()
            val mediaRecorder = MediaRecorder()
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mediaRecorder.setAudioSamplingRate(44_100)
            mediaRecorder.setAudioEncodingBitRate(96_000)
            mediaRecorder.setOutputFile(outputFile.absolutePath)
            mediaRecorder.prepare()
            mediaRecorder.start()
            recorder = mediaRecorder
            startedAt = clock()
            Result.success(Unit)
        } catch (error: Throwable) {
            recorder?.release()
            recorder = null
            startedAt = null
            outputFile.delete()
            Result.failure(error)
        }
    }

    override suspend fun stop(): AudioRecordingResult = withContext(Dispatchers.IO) {
        val activeRecorder = recorder ?: return@withContext AudioRecordingResult(
            file = outputFile,
            durationMs = 0,
            isUsable = false,
            error = "Recorder was not started",
        )
        val duration = (clock() - (startedAt ?: clock())).coerceAtLeast(0)
        var error: String? = null
        try {
            activeRecorder.stop()
        } catch (stopError: RuntimeException) {
            error = stopError.message ?: stopError::class.java.simpleName
        } finally {
            activeRecorder.reset()
            activeRecorder.release()
            recorder = null
            startedAt = null
        }
        val usable = error == null && outputFile.isFile && outputFile.length() > 0L
        AudioRecordingResult(
            file = outputFile,
            durationMs = duration,
            isUsable = usable,
            error = error,
        )
    }

    override fun cancel() {
        val activeRecorder = recorder ?: return
        runCatching { activeRecorder.stop() }
        activeRecorder.reset()
        activeRecorder.release()
        recorder = null
        startedAt = null
        outputFile.delete()
    }
}

