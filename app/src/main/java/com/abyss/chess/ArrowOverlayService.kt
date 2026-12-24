package com.abyss.chess

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class ArrowOverlayService : Service() {
    private lateinit var wm: WindowManager
    private var arrowView: ArrowView? = null
    private var added = false
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        try { startAsForeground() } catch (_: Throwable) {}
        try {
            wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            arrowView = ArrowView(this)
            added = addArrowView(wm, arrowView!!, fullScreen = true) || addArrowView(wm, arrowView!!, fullScreen = false)
        } catch (_: Exception) { added = false }
    }

    private fun addArrowView(wm: WindowManager, view: ArrowView, fullScreen: Boolean): Boolean {
        return try {
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                if (fullScreen && Build.VERSION.SDK_INT >= 30) {
                    try {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        fitInsetsTypes = 0
                    } catch (_: Throwable) {}
                }
            }
            wm.addView(view, params)
            true
        } catch (_: Throwable) { false }
    }

    private fun startAsForeground() {
        val channelId = "abyss_arrow"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(channelId, "Abyss Arrow", NotificationManager.IMPORTANCE_LOW))
        }
        val notif: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Abyss Chess")
                .setContentText("Arrow overlay running").build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Abyss Chess")
                .setContentText("Arrow overlay running").build()
        }
        if (Build.VERSION.SDK_INT >= 34) startForeground(1001, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1001, notif)
    }

    override fun onDestroy() {
        if (added && arrowView != null) runCatching { wm.removeView(arrowView) }
        added = false
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun setArrow(from: PointF, to: PointF, sqSize: Float) {
        mainHandler.post {
            arrowView?.setArrow(from, to, sqSize)
            arrowView?.invalidate()
        }
    }

    fun setDebugRect(rect: Rect?) {}
    fun setStatus(text: String) {}

    fun clearArrow() {
        mainHandler.post {
            arrowView?.clear()
            arrowView?.invalidate()
        }
    }

    class ArrowView(context: Context) : View(context) {
        private var from: PointF? = null
        private var to: PointF? = null
        private var sqSize: Float = 100f
        private val loc = IntArray(2)

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 0, 180, 255); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 0, 255, 140); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        }

        fun setArrow(f: PointF, t: PointF, sq: Float) {
            from = PointF(f.x, f.y); to = PointF(t.x, t.y); sqSize = sq
        }
        fun clear() { from = null; to = null }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val f0 = from ?: return
            val t0 = to ?: return
            val sq = if (sqSize > 0f) sqSize else 100f

            // Physical screen coords (accessibility) -> view-local coords.
            getLocationOnScreen(loc)
            val f = PointF(f0.x - loc[0], f0.y - loc[1])
            val t = PointF(t0.x - loc[0], t0.y - loc[1])

            glowPaint.strokeWidth = sq * 0.22f
            paint.strokeWidth = sq * 0.12f

            canvas.drawLine(f.x, f.y, t.x, t.y, glowPaint)
            canvas.drawLine(f.x, f.y, t.x, t.y, paint)

            val angle = atan2((t.y - f.y).toDouble(), (t.x - f.x).toDouble())
            val headLen = sq * 0.40f
            val spread = PI * 0.80
            val a1 = angle + spread
            val a2 = angle - spread
            val p1 = PointF(t.x + (headLen * cos(a1)).toFloat(), t.y + (headLen * sin(a1)).toFloat())
            val p2 = PointF(t.x + (headLen * cos(a2)).toFloat(), t.y + (headLen * sin(a2)).toFloat())

            canvas.drawLine(t.x, t.y, p1.x, p1.y, glowPaint)
            canvas.drawLine(t.x, t.y, p2.x, p2.y, glowPaint)
            canvas.drawLine(t.x, t.y, p1.x, p1.y, paint)
            canvas.drawLine(t.x, t.y, p2.x, p2.y, paint)
        }
    }

    companion object {
        @Volatile var instance: ArrowOverlayService? = null
            private set
        fun squareToScreen(sq: String, boardRect: Rect, flipped: Boolean): PointF {
            val file = sq[0] - 'a'; val rank = sq[1] - '1'
            val col = if (flipped) 7 - file else file
            val row = if (flipped) rank else 7 - rank
            val sqSize = boardRect.width() / 8f
            return PointF(boardRect.left + col * sqSize + sqSize / 2f, boardRect.top + row * sqSize + sqSize / 2f)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        return START_STICKY
    }
}
