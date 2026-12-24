package com.pattoor.bitacora.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pattoor.bitacora.R
import com.pattoor.bitacora.domain.CaptureMode

class OverlayService : Service() {
    companion object {
        const val EXTRA_CAPTURE_MODE = "overlay_capture_mode"
        const val EXTRA_HOLD_TO_RECORD = "overlay_hold_to_record"
        private const val CHANNEL_ID = "overlay"
        private const val NOTIFICATION_ID = 1002
    }

    private lateinit var windowManager: WindowManager
    private var button: View? = null
    private var mode: CaptureMode = CaptureMode.SCREENSHOT_AUDIO
    private var holdToRecord = true
    private var pressed = false
    private var toggled = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        addCaptureButton()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_CAPTURE_MODE)?.let {
            mode = runCatching { CaptureMode.valueOf(it) }.getOrDefault(mode)
        }
        holdToRecord = intent?.getBooleanExtra(EXTRA_HOLD_TO_RECORD, true) ?: holdToRecord
        return START_STICKY
    }

    override fun onDestroy() {
        if (pressed || toggled) sendCapture(CaptureService.ACTION_STOP_CAPTURE)
        button?.let { view -> runCatching { windowManager.removeView(view) } }
        button = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun addCaptureButton() {
        val size = (64 * resources.displayMetrics.density).toInt()
        val captureButton = Button(this).apply {
            text = "●"
            textSize = 22f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.floating_capture_background)
            contentDescription = getString(R.string.capture_overlay)
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        pressed = true
                        if (holdToRecord) {
                            sendCapture(CaptureService.ACTION_START_CAPTURE)
                        } else {
                            toggled = !toggled
                            sendCapture(
                                if (toggled) CaptureService.ACTION_START_CAPTURE
                                else CaptureService.ACTION_STOP_CAPTURE,
                            )
                        }
                        true
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (holdToRecord && pressed) {
                            sendCapture(CaptureService.ACTION_STOP_CAPTURE)
                        }
                        pressed = false
                        view.performClick()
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
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = (16 * resources.displayMetrics.density).toInt()
        }
        runCatching {
            windowManager.addView(captureButton, params)
            button = captureButton
        }.onFailure {
            stopSelf()
        }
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

