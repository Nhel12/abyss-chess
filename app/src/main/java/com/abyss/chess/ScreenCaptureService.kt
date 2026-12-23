package com.abyss.chess

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat

class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var bgThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    private var lastCapture: Long = 0
    private val minIntervalMs = 250L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("result_code", -1) ?: -1
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra("data", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra("data")
        }
        if (resultCode != -1 && data != null) {
            try {
                startForegroundCapture(resultCode, data)
            } catch (t: Throwable) {
                fail("start: ${t.message}")
            }
        } else {
            fail("no result data")
        }
        return START_NOT_STICKY
    }

    private fun fail(msg: String) {
        EngineCoordinator.captureActive = false
        EngineCoordinator.statusText = "Capture err: $msg"
        ArrowOverlayService.instance?.setStatus("Capture err: $msg")
    }

    private fun startForegroundCapture(resultCode: Int, data: Intent) {
        ensureNotificationChannel()
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("abyss-chess")
            .setContentText("Screen capture active — open chess.com")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        bgThread = HandlerThread("capture-bg").also { it.start() }
        bgHandler = Handler(bgThread!!.looper)

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(resultCode, data)

        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                EngineCoordinator.captureActive = false
                EngineCoordinator.statusText = "Projection stopped"
                stopSelf()
            }
        }, bgHandler)

        val metrics = resources.displayMetrics
        imageReader = ImageReader.newInstance(
            metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2
        )

        virtualDisplay = projection?.createVirtualDisplay(
            "abyss-capture",
            metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, bgHandler
        )

        imageReader!!.setOnImageAvailableListener({ reader ->
            val now = System.currentTimeMillis()
            if (now - lastCapture < minIntervalMs) {
                runCatching { reader.acquireLatestImage()?.close() }
                return@setOnImageAvailableListener
            }
            lastCapture = now
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val bitmap = imageToBitmap(image)
                if (bitmap != null) {
                    EngineCoordinator.captureActive = true
                    EngineCoordinator.statusText = "Capture frame ${bitmap.width}x${bitmap.height}"
                    captureListener?.invoke(bitmap)
                }
            } catch (t: Throwable) {
                fail("frame: ${t.message}")
            } finally {
                runCatching { image.close() }
            }
        }, bgHandler)

        EngineCoordinator.captureActive = true
        EngineCoordinator.statusText = "Capture active"
    }

    private fun imageToBitmap(image: android.media.Image): Bitmap? {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width

        val bmpWidth = image.width + rowPadding / pixelStride
        val bmp = Bitmap.createBitmap(bmpWidth, image.height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        bmp.copyPixelsFromBuffer(buffer)

        return if (rowPadding == 0) bmp
        else Bitmap.createBitmap(bmp, 0, 0, image.width, image.height)
    }

    override fun onDestroy() {
        EngineCoordinator.captureActive = false
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { bgThread?.quitSafely() }
        runCatching { projection?.stop() }
        virtualDisplay = null
        imageReader = null
        projection = null
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "abyss-chess capture", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "abyss_chess_capture"
        private const val NOTIF_ID = 1001
        var captureListener: ((Bitmap) -> Unit)? = null
    }
}
