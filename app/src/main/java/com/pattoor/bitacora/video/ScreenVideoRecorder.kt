package com.pattoor.bitacora.video

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.os.SystemClock
import android.view.Surface
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class VideoRecordingResult(
    val file: File,
    val durationMs: Long,
    val isUsable: Boolean,
    val error: String? = null,
)

data class VideoMarker(
    val timestampMs: Long,
    val text: String?,
    val source: MarkerSource,
)

enum class MarkerSource {
    BUTTON,
    VOICE_NOTE,
    WRITTEN_NOTE,
}

/**
 * H.264 surface encoder for screen content. It does not configure or capture
 * an audio input; microphone voice notes are separate assets.
 */
class ScreenVideoRecorder(
    private val projection: MediaProjection,
    private val width: Int,
    private val height: Int,
    private val densityDpi: Int,
    private val outputFile: File,
) {
    private var codec: MediaCodec? = null
    private var surface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var drainThread: Thread? = null
    private var startedAt = 0L
    private val stopRequested = AtomicBoolean(false)
    private val eosSeen = AtomicBoolean(false)
    private val muxerStarted = AtomicBoolean(false)

    @Synchronized
    fun start(): Result<Unit> {
        if (codec != null) return Result.failure(IllegalStateException("Video already started"))
        return runCatching {
            require(width > 0 && height > 0) { "Invalid display dimensions" }
            outputFile.parentFile?.mkdirs()
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfoCompat.COLOR_FormatSurface,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, (width * height * 4).coerceIn(1_000_000, 12_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = encoder.createInputSurface()
            encoder.start()
            codec = encoder
            surface = inputSurface
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            virtualDisplay = projection.createVirtualDisplay(
                "BitacoraScreen",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                null,
            )
            startedAt = SystemClock.elapsedRealtime()
            stopRequested.set(false)
            eosSeen.set(false)
            drainThread = thread(
                name = "bitacora-video",
                isDaemon = true,
                start = true,
            ) {
                drainEncoder()
            }
        }.onFailure {
            releaseResources(deleteOutput = true)
        }
    }

    @Synchronized
    fun stop(): VideoRecordingResult {
        val activeCodec = codec
            ?: return VideoRecordingResult(outputFile, 0L, false, "Recorder was not started")
        val duration = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0)
        stopRequested.set(true)
        runCatching { activeCodec.signalEndOfInputStream() }
        drainThread?.join(5_000)
        drainThread = null
        releaseResources(deleteOutput = false)
        val usable = eosSeen.get() && outputFile.isFile && outputFile.length() > 0
        return VideoRecordingResult(
            file = outputFile,
            durationMs = duration,
            isUsable = usable,
            error = if (usable) null else "Video encoder did not produce a complete stream",
        )
    }

    @Synchronized
    fun cancel() {
        stopRequested.set(true)
        runCatching { codec?.signalEndOfInputStream() }
        drainThread?.join(2_000)
        drainThread = null
        releaseResources(deleteOutput = true)
    }

    private fun drainEncoder() {
        val encoder = codec ?: return
        val bufferInfo = MediaCodec.BufferInfo()
        try {
            while (true) {
                val index = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        check(!muxerStarted.get()) { "Encoder changed output format twice" }
                        trackIndex = muxer?.addTrack(encoder.outputFormat) ?: -1
                        check(trackIndex >= 0)
                        muxer?.start()
                        muxerStarted.set(true)
                    }

                    index >= 0 -> {
                        val outputBuffer = encoder.getOutputBuffer(index)
                        if (outputBuffer != null && bufferInfo.size > 0 && muxerStarted.get()) {
                            outputBuffer.position(bufferInfo.offset)
                            outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            muxer?.writeSampleData(trackIndex, outputBuffer, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(index, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            eosSeen.set(true)
                            break
                        }
                    }

                    else -> if (stopRequested.get()) {
                        // Keep draining until EOS after signalEndOfInputStream.
                        Thread.yield()
                    }
                }
                if (stopRequested.get() && eosSeen.get()) break
            }
        } catch (_: Throwable) {
            // The service records an incomplete asset rather than losing the
            // metadata or deleting a potentially recoverable file.
        }
    }

    private fun releaseResources(deleteOutput: Boolean) {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { surface?.release() }
        surface = null
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        if (muxerStarted.get()) runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        muxer = null
        muxerStarted.set(false)
        trackIndex = -1
        if (deleteOutput) outputFile.delete()
    }
}

private object MediaCodecInfoCompat {
    // MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface = 0x7F000789.
    const val COLOR_FormatSurface = 0x7F000789
}

