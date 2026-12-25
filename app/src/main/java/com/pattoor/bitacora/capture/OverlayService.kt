package com.pattoor.bitacora.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pattoor.bitacora.R
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.settings.AppSettings
import com.pattoor.bitacora.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.abs

class OverlayService : Service() {
    companion object {
        const val EXTRA_CAPTURE_MODE = "overlay_capture_mode"
        const val EXTRA_HOLD_TO_RECORD = "overlay_hold_to_record"
        private const val CHANNEL_ID = "overlay"
        private const val NOTIFICATION_ID = 1002
    }

    private lateinit var windowManager: WindowManager
    private lateinit var settingsStore: SettingsStore
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var button: View? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var mode: CaptureMode = CaptureMode.SCREENSHOT_AUDIO
    private var holdToRecord = true
    private var pressed = false
    private var toggled = false
    private var captureStarted = false
    private var dragging = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var initialX = 0
    private var initialY = 0
    private var pendingCaptureStart: Runnable? = null
    private var positionSaveJob: Job? = null
    private var latestSettings = AppSettings()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        settingsStore = SettingsStore(this)
        serviceScope.launch {
            settingsStore.settings.collect { settings ->
                latestSettings = settings
                if (button == null) addCaptureButton(settings) else updateButtonLayout(settings)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (button != null) updateButtonLayout(latestSettings)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_CAPTURE_MODE)?.let {
            mode = runCatching { CaptureMode.valueOf(it) }.getOrDefault(mode)
        }
        holdToRecord = intent?.getBooleanExtra(EXTRA_HOLD_TO_RECORD, true) ?: holdToRecord
        return START_STICKY
    }

    override fun onDestroy() {
        cancelPendingCaptureStart()
        positionSaveJob?.cancel()
        if (pressed || toggled || captureStarted) sendCapture(CaptureService.ACTION_STOP_CAPTURE)
        button?.let { view -> runCatching { windowManager.removeView(view) } }
        button = null
        windowParams = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun addCaptureButton(settings: AppSettings) {
        val size = sizePx(settings.overlaySizeDp)
        val captureButton = Button(this).apply {
            text = getString(R.string.overlay_button_label)
            textSize = 22f
            setTextColor(getColor(R.color.bitacora_on_accent))
            setBackgroundResource(R.drawable.floating_capture_background)
            alpha = settings.overlayOpacityPercent / 100f
            contentDescription = getString(R.string.capture_overlay)
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        pressed = true
                        dragging = false
                        captureStarted = false
                        downRawX = event.rawX
                        downRawY = event.rawY
                        initialX = windowParams?.x ?: 0
                        initialY = windowParams?.y ?: 0
                        if (holdToRecord) {
                            val start = Runnable {
                                if (pressed && !dragging) {
                                    sendCapture(CaptureService.ACTION_START_CAPTURE)
                                    captureStarted = true
                                }
                            }
                            pendingCaptureStart = start
                            mainHandler.postDelayed(start, ViewConfiguration.getTapTimeout().toLong())
                        }
                        true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (!pressed) return@setOnTouchListener true
                        val deltaX = event.rawX - downRawX
                        val deltaY = event.rawY - downRawY
                        if (!dragging &&
                            (abs(deltaX) > ViewConfiguration.get(this@OverlayService).scaledTouchSlop ||
                                abs(deltaY) > ViewConfiguration.get(this@OverlayService).scaledTouchSlop)
                        ) {
                            dragging = true
                            cancelPendingCaptureStart()
                            if (captureStarted) {
                                sendCapture(CaptureService.ACTION_STOP_CAPTURE)
                                captureStarted = false
                            }
                        }
                        if (dragging) {
                            updateDraggedPosition(initialX + deltaX.toInt(), initialY + deltaY.toInt())
                        }
                        true
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        cancelPendingCaptureStart()
                        if (dragging) {
                            schedulePositionSave(immediate = true)
                        } else if (holdToRecord) {
                            if (captureStarted) {
                                sendCapture(CaptureService.ACTION_STOP_CAPTURE)
                            }
                        } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                            toggled = !toggled
                            sendCapture(
                                if (toggled) CaptureService.ACTION_START_CAPTURE
                                else CaptureService.ACTION_STOP_CAPTURE,
                            )
                        }
                        if (!dragging && event.actionMasked == MotionEvent.ACTION_UP) {
                            view.performClick()
                        }
                        captureStarted = false
                        pressed = false
                        dragging = false
                        true
                    }

                    else -> true
                }
            }
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            size,
            size,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            val default = OverlayPositioning.defaultPosition(
                buttonSizePx = size,
                screenWidthPx = resources.displayMetrics.widthPixels,
                screenHeightPx = resources.displayMetrics.heightPixels,
                marginPx = (16 * resources.displayMetrics.density).toInt(),
            )
            val requested = OverlayPosition(
                x = settings.overlayPositionX ?: default.x,
                y = settings.overlayPositionY ?: default.y,
            )
            val bounded = boundedPosition(requested, size)
            x = bounded.x
            y = bounded.y
        }
        runCatching {
            windowManager.addView(captureButton, params)
            button = captureButton
            windowParams = params
        }.onFailure {
            stopSelf()
        }
    }

    private fun updateButtonLayout(settings: AppSettings) {
        val view = button ?: return
        val params = windowParams ?: return
        val size = sizePx(settings.overlaySizeDp)
        val default = OverlayPositioning.defaultPosition(
            buttonSizePx = size,
            screenWidthPx = resources.displayMetrics.widthPixels,
            screenHeightPx = resources.displayMetrics.heightPixels,
            marginPx = (16 * resources.displayMetrics.density).toInt(),
        )
        val bounded = boundedPosition(
            OverlayPosition(
                x = settings.overlayPositionX ?: params.x.takeIf { it >= 0 } ?: default.x,
                y = settings.overlayPositionY ?: params.y.takeIf { it >= 0 } ?: default.y,
            ),
            size,
        )
        params.width = size
        params.height = size
        params.x = bounded.x
        params.y = bounded.y
        view.alpha = settings.overlayOpacityPercent / 100f
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun updateDraggedPosition(x: Int, y: Int) {
        val view = button ?: return
        val params = windowParams ?: return
        val bounded = boundedPosition(
            OverlayPosition(x, y),
            params.width.coerceAtLeast(1),
        )
        params.x = bounded.x
        params.y = bounded.y
        runCatching { windowManager.updateViewLayout(view, params) }
        schedulePositionSave(immediate = false)
    }

    private fun boundedPosition(position: OverlayPosition, buttonSizePx: Int): OverlayPosition =
        OverlayPositioning.clamp(
            position = position,
            buttonSizePx = buttonSizePx,
            screenWidthPx = resources.displayMetrics.widthPixels,
            screenHeightPx = resources.displayMetrics.heightPixels,
        )

    private fun sizePx(sizeDp: Int): Int =
        (sizeDp * resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun schedulePositionSave(immediate: Boolean) {
        val params = windowParams ?: return
        positionSaveJob?.cancel()
        val x = params.x
        val y = params.y
        positionSaveJob = serviceScope.launch {
            if (!immediate) delay(200)
            settingsStore.setOverlayPosition(x, y)
        }
    }

    private fun cancelPendingCaptureStart() {
        pendingCaptureStart?.let(mainHandler::removeCallbacks)
        pendingCaptureStart = null
    }

    private fun sendCapture(action: String) {
        val intent = CaptureService.captureIntent(this, mode, action)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.overlay_active))
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

    private fun createNotificationChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Botón flotante",
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }
}

