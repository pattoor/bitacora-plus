package com.pattoor.bitacora.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.pattoor.bitacora.R
import com.pattoor.bitacora.audio.AudioRecorder
import com.pattoor.bitacora.audio.PcmWavAudioRecorder
import com.pattoor.bitacora.data.BitacoraDatabase
import com.pattoor.bitacora.data.RecordRepository
import com.pattoor.bitacora.domain.AssetState
import com.pattoor.bitacora.domain.AssetType
import com.pattoor.bitacora.domain.BinaryWriter
import com.pattoor.bitacora.domain.CaptureEvent
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.CaptureState
import com.pattoor.bitacora.storage.PrivateAssetStore
import com.pattoor.bitacora.transcription.TranscriptionWorker
import com.pattoor.bitacora.video.ScreenVideoRecorder
import com.pattoor.bitacora.video.VideoMarker
import com.pattoor.bitacora.video.MarkerSource
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CaptureService : Service() {
    companion object {
        const val ACTION_CONFIGURE_PROJECTION = "com.pattoor.bitacora.CONFIGURE_PROJECTION"
        const val ACTION_START_CAPTURE = "com.pattoor.bitacora.START_CAPTURE"
        const val ACTION_STOP_CAPTURE = "com.pattoor.bitacora.STOP_CAPTURE"
        const val ACTION_ADD_MARKER = "com.pattoor.bitacora.ADD_MARKER"
        const val EXTRA_PROJECTION_RESULT_CODE = "projection_result_code"
        const val EXTRA_PROJECTION_DATA = "projection_data"
        const val EXTRA_CAPTURE_MODE = "capture_mode"
        const val EXTRA_MARKER_TEXT = "marker_text"
        private const val NOTIFICATION_CHANNEL = "capture"
        private const val NOTIFICATION_ID = 1001

        fun configureIntent(
            context: Context,
            resultCode: Int,
            data: Intent,
            mode: CaptureMode,
        ): Intent =
            Intent(context, CaptureService::class.java).apply {
                action = ACTION_CONFIGURE_PROJECTION
                putExtra(EXTRA_PROJECTION_RESULT_CODE, resultCode)
                putExtra(EXTRA_PROJECTION_DATA, data)
                putExtra(EXTRA_CAPTURE_MODE, mode.name)
            }

        fun captureIntent(context: Context, mode: CaptureMode, action: String): Intent =
            Intent(context, CaptureService::class.java).apply {
                this.action = action
                putExtra(EXTRA_CAPTURE_MODE, mode.name)
            }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val database by lazy { BitacoraDatabase.create(applicationContext) }
    private val assetStore by lazy { PrivateAssetStore(filesDir) }
    private val repository by lazy { RecordRepository(database, assetStore) }
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var active: ActiveCapture? = null
    private var foregroundWithProjection = false
    private var foregroundWithMicrophone = false
    private var configuredMode: CaptureMode = CaptureMode.SCREENSHOT_AUDIO

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        ensureForeground(withProjection = false, withMicrophone = false)
        serviceScope.launch(Dispatchers.IO) {
            repository.resetInterruptedTranscriptions()
            repository.recoverAbandonedRecordings()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONFIGURE_PROJECTION -> configureProjection(intent)
            ACTION_START_CAPTURE -> {
                val mode = intent.captureMode() ?: CaptureMode.SCREENSHOT_AUDIO
                serviceScope.launch { startCapture(mode) }
            }
            ACTION_STOP_CAPTURE -> serviceScope.launch { stopCapture() }
            ACTION_ADD_MARKER -> addMarker(intent.getStringExtra(EXTRA_MARKER_TEXT))
        }
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.launch {
            interruptCapture("SERVICE_DESTROYED")
            releaseProjection()
            serviceScope.cancel()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun configureProjection(intent: Intent) {
        val resultCode = intent.getIntExtra(EXTRA_PROJECTION_RESULT_CODE, Int.MIN_VALUE)
        @Suppress("DEPRECATION")
        val data = intent.getParcelableExtra<Intent>(EXTRA_PROJECTION_DATA)
        if (resultCode == Int.MIN_VALUE || data == null) return
        configuredMode = intent.captureMode() ?: configuredMode
        runCatching {
            releaseProjection()
            val manager = getSystemService(MediaProjectionManager::class.java)
            val newProjection = manager.getMediaProjection(resultCode, data)
            checkNotNull(newProjection) { "MediaProjection was not granted" }
            val callback = object : MediaProjection.Callback() {
                override fun onStop() {
                    serviceScope.launch { interruptCapture("PROJECTION_STOPPED") }
                }
            }
            newProjection.registerCallback(callback, null)
            projection = newProjection
            projectionCallback = callback
            ensureForeground(
                withProjection = true,
                withMicrophone = configuredMode.hasMicrophone,
            )
        }.onFailure {
            serviceScope.launch { interruptCapture("PROJECTION_CONFIGURATION_FAILED") }
        }
    }

    private suspend fun startCapture(mode: CaptureMode) {
        if (active != null) return
        if (mode == CaptureMode.NOTE) return
        if (!ensureForeground(
                withProjection = projection != null && mode.expectedAssets.any {
                    it == AssetType.SCREENSHOT || it == AssetType.VIDEO
                },
                withMicrophone = mode.hasMicrophone,
            )
        ) {
            return
        }
        val recordId = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val record = runCatching {
            repository.createRecordingRecord(mode, recordId, now)
        }.getOrElse { return }
        var machine = CaptureMachine.idle().handle(CaptureEvent.Start(record.id, mode, now)).machine
        val session = ActiveCapture(record.id, mode, machine)
        active = session
        try {
            when (mode) {
                CaptureMode.SCREENSHOT -> {
                    if (projection == null) {
                        session.machine = session.machine.handle(
                            CaptureEvent.TrackFailed(
                                AssetType.SCREENSHOT,
                                "NO_PROJECTION",
                                System.currentTimeMillis(),
                            ),
                        ).machine
                    } else {
                        captureScreenshot(session)
                    }
                }

                CaptureMode.AUDIO, CaptureMode.VOICE_NOTE -> {
                    startAudio(session)
                }

                CaptureMode.SCREENSHOT_AUDIO -> {
                    if (projection == null) {
                        session.machine = session.machine.handle(
                            CaptureEvent.TrackFailed(
                                AssetType.SCREENSHOT,
                                "NO_PROJECTION",
                                System.currentTimeMillis(),
                            ),
                        ).machine
                    } else {
                        captureScreenshot(session)
                    }
                    startAudio(session)
                }

                CaptureMode.VIDEO -> startVideo(session)
                CaptureMode.NOTE -> Unit
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            session.machine = session.machine.handle(
                CaptureEvent.Interrupt("CAPTURE_START_FAILED", System.currentTimeMillis()),
            ).machine
            persistFinishedEffects(session)
            active = null
        }
    }

    private suspend fun captureScreenshot(session: ActiveCapture) {
        val now = System.currentTimeMillis()
        session.machine = session.machine.handle(
            CaptureEvent.TrackStarted(AssetType.SCREENSHOT, now),
        ).machine
        val file = File(cacheDir, "capture-${session.recordId}-screenshot.png.part")
        session.screenshotFile = file
        val metrics = resources.displayMetrics
        val result = ProjectionScreenshotCapturer(
            projection = requireNotNull(projection),
            width = metrics.widthPixels,
            height = metrics.heightPixels,
            densityDpi = metrics.densityDpi,
        ).capture(file)
        if (result.isSuccess && file.isFile && file.length() > 0) {
            persistAsset(session, AssetType.SCREENSHOT, file, "png", "image/png", null)
            session.machine = session.machine.handle(
                CaptureEvent.TrackCaptured(AssetType.SCREENSHOT, System.currentTimeMillis()),
            ).machine
        } else {
            session.machine = session.machine.handle(
                CaptureEvent.TrackFailed(
                    AssetType.SCREENSHOT,
                    "SCREENSHOT_FAILED",
                    System.currentTimeMillis(),
                ),
            ).machine
        }
    }

    private suspend fun startAudio(session: ActiveCapture) {
        val now = System.currentTimeMillis()
        val type = if (session.mode == CaptureMode.VOICE_NOTE) AssetType.VOICE_NOTE else AssetType.AUDIO
        session.audioType = type
        session.machine = session.machine.handle(CaptureEvent.TrackStarted(type, now)).machine
        val file = File(cacheDir, "capture-${session.recordId}-audio.wav.part")
        session.audioFile = file
        val recorder: AudioRecorder = PcmWavAudioRecorder(applicationContext, file)
        session.audioRecorder = recorder
        val started = recorder.start()
        if (started.isFailure) {
            session.machine = session.machine.handle(
                CaptureEvent.TrackFailed(type, "AUDIO_START_FAILED", System.currentTimeMillis()),
            ).machine
        }
    }

    private fun startVideo(session: ActiveCapture) {
        val currentProjection = projection ?: run {
            session.machine = session.machine.handle(
                CaptureEvent.TrackFailed(AssetType.VIDEO, "NO_PROJECTION", System.currentTimeMillis()),
            ).machine
            return
        }
        val metrics = resources.displayMetrics
        val file = File(cacheDir, "capture-${session.recordId}-video.mp4.part")
        session.videoFile = file
        session.machine = session.machine.handle(
            CaptureEvent.TrackStarted(AssetType.VIDEO, System.currentTimeMillis()),
        ).machine
        val recorder = ScreenVideoRecorder(
            currentProjection,
            metrics.widthPixels,
            metrics.heightPixels,
            metrics.densityDpi,
            file,
        )
        session.videoRecorder = recorder
        if (recorder.start().isFailure) {
            session.machine = session.machine.handle(
                CaptureEvent.TrackFailed(AssetType.VIDEO, "VIDEO_START_FAILED", System.currentTimeMillis()),
            ).machine
        }
    }

    private suspend fun stopCapture() {
        val session = active ?: return
        val transition = session.machine.handle(CaptureEvent.StopRequested(System.currentTimeMillis()))
        session.machine = transition.machine
        stopSessionTracks(session)
        persistFinishedEffects(session)
        active = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun stopSessionTracks(session: ActiveCapture) {
        session.audioRecorder?.let { recorder ->
            val result = recorder.stop()
            val type = session.audioType ?: AssetType.AUDIO
            if (result.isUsable) {
                persistAsset(session, type, result.file, "wav", "audio/wav", result.durationMs)
                session.machine = session.machine.handle(
                    CaptureEvent.TrackCaptured(type, System.currentTimeMillis()),
                ).machine
            } else {
                session.machine = session.machine.handle(
                    CaptureEvent.TrackFailed(type, "AUDIO_STOP_FAILED", System.currentTimeMillis()),
                ).machine
            }
        }
        session.videoRecorder?.let { recorder ->
            val result = recorder.stop()
            if (result.isUsable) {
                persistAsset(session, AssetType.VIDEO, result.file, "mp4", "video/mp4", result.durationMs)
                session.machine = session.machine.handle(
                    CaptureEvent.TrackCaptured(AssetType.VIDEO, System.currentTimeMillis()),
                ).machine
            } else {
                session.machine = session.machine.handle(
                    CaptureEvent.TrackFailed(AssetType.VIDEO, "VIDEO_STOP_FAILED", System.currentTimeMillis()),
                ).machine
            }
        }
    }

    private suspend fun persistAsset(
        session: ActiveCapture,
        type: AssetType,
        file: File,
        extension: String,
        mimeType: String,
        durationMs: Long?,
    ) {
        if (!file.isFile || file.length() == 0L) return
        val assetId = UUID.randomUUID()
        val stored = withContext(Dispatchers.IO) {
            assetStore.writeAsset(
                session.recordId,
                assetId,
                extension,
                BinaryWriter { output -> file.inputStream().use { it.copyTo(output) } },
            )
        }
        repository.addAsset(
            recordId = session.recordId,
            type = type,
            relativePath = stored.relativePath,
            mimeType = mimeType,
            sizeBytes = stored.sizeBytes,
            sha256 = stored.sha256,
            durationMs = durationMs,
            state = AssetState.PRESENT,
            assetId = assetId,
        )
        file.delete()
    }

    private suspend fun persistFinishedEffects(session: ActiveCapture) {
        val finished = session.machine.state as? CaptureSessionState.Finished ?: return
        repository.finalizeCapture(
            recordId = finished.recordId,
            state = finished.state,
            errorCode = finished.errorCode,
            transcriptPending = finished.transcriptionQueued,
            atMillis = finished.finishedAt,
        )
        if (finished.transcriptionQueued) {
            TranscriptionWorker.enqueue(applicationContext)
        }
    }

    private suspend fun interruptCapture(errorCode: String) {
        val session = active ?: return
        session.machine = session.machine.handle(
            CaptureEvent.Interrupt(errorCode, System.currentTimeMillis()),
        ).machine
        session.audioRecorder?.cancel()
        session.videoRecorder?.cancel()
        persistFinishedEffects(session)
        active = null
    }

    private fun addMarker(text: String?) {
        val session = active ?: return
        session.markers.add(
            VideoMarker(
                timestampMs = (System.currentTimeMillis() - session.startedAt).coerceAtLeast(0),
                text = text?.takeIf { it.isNotBlank() },
                source = MarkerSource.BUTTON,
            ),
        )
    }

    private fun ensureForeground(withProjection: Boolean, withMicrophone: Boolean): Boolean {
        if (withProjection == foregroundWithProjection &&
            withMicrophone == foregroundWithMicrophone
        ) return true
        val notification = buildNotification()
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val type = (if (withMicrophone) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0) or
                    if (withProjection) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
                startForeground(NOTIFICATION_ID, notification, type)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foregroundWithProjection = withProjection
            foregroundWithMicrophone = withMicrophone
            true
        }.getOrElse {
            stopSelf()
            false
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, NOTIFICATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Captura local activa")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, com.pattoor.bitacora.ui.MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                NOTIFICATION_CHANNEL,
                "Captura",
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun releaseProjection() {
        projection?.let { current ->
            projectionCallback?.let { callback -> runCatching { current.unregisterCallback(callback) } }
            runCatching { current.stop() }
        }
        projection = null
        projectionCallback = null
        foregroundWithProjection = false
        foregroundWithMicrophone = false
    }

    private fun Intent.captureMode(): CaptureMode? =
        getStringExtra(EXTRA_CAPTURE_MODE)?.let { value ->
            runCatching { CaptureMode.valueOf(value) }.getOrNull()
        }

    private val CaptureMode.hasMicrophone: Boolean
        get() = expectedAssets.any { it == AssetType.AUDIO || it == AssetType.VOICE_NOTE }

    private class ActiveCapture(
        val recordId: UUID,
        val mode: CaptureMode,
        var machine: CaptureMachine,
    ) {
        val startedAt: Long = System.currentTimeMillis()
        var screenshotFile: File? = null
        var audioFile: File? = null
        var videoFile: File? = null
        var audioType: AssetType? = null
        var audioRecorder: AudioRecorder? = null
        var videoRecorder: ScreenVideoRecorder? = null
        val markers = mutableListOf<VideoMarker>()
    }
}

