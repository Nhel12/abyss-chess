package com.abyss.chess

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.core.app.NotificationCompat
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class ArrowOverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var arrowView: ArrowView
    private var added = false
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        arrowView = ArrowView(this)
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
        }
        wm.addView(arrowView, params)
        added = true
        postNotification()
    }

    override fun onDestroy() {
        if (added) {
            wm.removeView(arrowView)
            added = false
        }
        super.onDestroy()
    }

    fun setArrow(from: PointF, to: PointF) {
        mainHandler.post {
            arrowView.setArrow(from, to)
            arrowView.invalidate()
        }
    }

    fun clearArrow() {
        mainHandler.post {
            arrowView.clear()
            arrowView.invalidate()
        }
    }

    class ArrowView(context: Context) : View(context) {
        private var from: PointF? = null
        private var to: PointF? = null

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 0, 180, 255)
            strokeWidth = 30f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(245, 0, 255, 140)
            strokeWidth = 16f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        fun setArrow(f: PointF, t: PointF) {
            from = f
            to = t
        }

        fun clear() {
            from = null
            to = null
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val f = from ?: return
            val t = to ?: return
            canvas.drawLine(f.x, f.y, t.x, t.y, glowPaint)
            canvas.drawLine(f.x, f.y, t.x, t.y, paint)

            val angle = atan2((t.y - f.y).toDouble(), (t.x - f.x).toDouble())
            val arrowLen = 56f
            val a1 = angle + PI * 0.82
            val a2 = angle - PI * 0.82
            val p1 = PointF(t.x + (arrowLen * cos(a1)).toFloat(), t.y + (arrowLen * sin(a1)).toFloat())
            val p2 = PointF(t.x + (arrowLen * cos(a2)).toFloat(), t.y + (arrowLen * sin(a2)).toFloat())
            canvas.drawLine(t.x, t.y, p1.x, p1.y, glowPaint)
            canvas.drawLine(t.x, t.y, p2.x, p2.y, glowPaint)
            canvas.drawLine(t.x, t.y, p1.x, p1.y, paint)
            canvas.drawLine(t.x, t.y, p2.x, p2.y, paint)
        }
    }

    companion object {
        var instance: ArrowOverlayService? = null
            private set

        fun squareToScreen(sq: String, boardRect: Rect, flipped: Boolean): PointF {
            val file = sq[0] - 'a'
            val rank = sq[1] - '1'
            val col = if (flipped) 7 - file else file
            val row = if (flipped) rank else 7 - rank
            val sqSize = boardRect.width() / 8f
            return PointF(
                boardRect.left + col * sqSize + sqSize / 2f,
                boardRect.top + row * sqSize + sqSize / 2f
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        return START_STICKY
    }

    private fun postNotification() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = "abyss_overlay"
        if (nm.getNotificationChannel(ch) == null) {
            nm.createNotificationChannel(NotificationChannel(ch, "abyss-chess overlay", NotificationManager.IMPORTANCE_LOW))
        }
        val n = NotificationCompat.Builder(this, ch)
            .setContentTitle("abyss-chess")
            .setContentText("Overlay arrow active")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        nm.notify(1002, n)
    }
}
