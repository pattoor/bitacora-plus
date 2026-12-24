package com.pattoor.bitacora.capture

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class ProjectionScreenshotCapturer(
    private val projection: MediaProjection,
    private val width: Int,
    private val height: Int,
    private val densityDpi: Int,
) {
    suspend fun capture(destination: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(width > 0 && height > 0) { "Invalid display dimensions" }
            destination.parentFile?.mkdirs()
            val thread = HandlerThread("bitacora-screenshot").apply { start() }
            val handler = Handler(thread.looper)
            val reader = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                2,
            )
            var display: android.hardware.display.VirtualDisplay? = null
            try {
                val image = withTimeout(3_000L) {
                    suspendCancellableCoroutine<Image> { continuation ->
                    val resumed = AtomicBoolean(false)
                    reader.setOnImageAvailableListener({ source ->
                        if (!resumed.compareAndSet(false, true)) return@setOnImageAvailableListener
                        val latest = source.acquireLatestImage()
                        if (latest == null) {
                            continuation.resumeWith(Result.failure(IllegalStateException("No screenshot frame")))
                        } else {
                            continuation.resume(latest)
                        }
                    }, handler)
                    display = projection.createVirtualDisplay(
                        "BitacoraScreenshot",
                        width,
                        height,
                        densityDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        reader.surface,
                        null,
                        handler,
                    )
                    continuation.invokeOnCancellation {
                        reader.setOnImageAvailableListener(null, null)
                    }
                    }
                }
                try {
                    copyToPng(image, destination)
                } finally {
                    image.close()
                }
            } finally {
                runCatching { display?.release() }
                reader.close()
                thread.quitSafely()
            }
        }
    }

    private fun copyToPng(image: Image, destination: File) {
        val plane = image.planes.firstOrNull() ?: error("Screenshot has no plane")
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = (rowStride - pixelStride * width).coerceAtLeast(0)
        val bitmapWidth = width + rowPadding / pixelStride
        val bitmap = Bitmap.createBitmap(bitmapWidth, height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.copyPixelsFromBuffer(plane.buffer)
            val cropped = if (bitmapWidth == width) bitmap else {
                Bitmap.createBitmap(bitmap, 0, 0, width, height)
            }
            try {
                FileOutputStream(destination).use { output ->
                    check(cropped.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        "Could not encode screenshot"
                    }
                    output.fd.sync()
                }
            } finally {
                if (cropped !== bitmap) cropped.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }
}

