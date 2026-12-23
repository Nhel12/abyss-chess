package com.abyss.chess

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.Rect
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
        try {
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
        } catch (_: Exception) {
            added = false
        }
    }

    override fun onDestroy() {
        if (added && arrowView != null) {
            runCatching { wm.removeView(arrowView) }
        }
        added = false
        super.onDestroy()
    }

    fun setArrow(from: PointF, to: PointF) {
        mainHandler.post {
            arrowView?.setArrow(from, to)
            arrowView?.invalidate()
        }
    }

    fun setStatus(text: String) {
        mainHandler.post {
            arrowView?.setStatus(text)
            arrowView?.invalidate()
        }
    }

    fun setDebug(rect: Rect, placement: String, status: String) {
        mainHandler.post {
            arrowView?.setDebug(rect, placement, status)
            arrowView?.invalidate()
        }
    }

    fun clearArrow() {
        mainHandler.post {
            arrowView?.clear()
            arrowView?.invalidate()
        }
    }

    class ArrowView(context: Context) : View(context) {
        private var from: PointF? = null
        private var to: PointF? = null
        private var status: String = ""

        private var debugRect: Rect? = null
        private var debugGrid: Array<CharArray>? = null
        private var debugFen: String = ""

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(80, 0, 180, 255)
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

        private val debugRectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 255, 80, 80)
            strokeWidth = 6f
            style = Paint.Style.STROKE
        }

        private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 255, 255, 0)
            textSize = 60f
            isFakeBoldText = true
        }

        private val cellOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 0, 0, 0)
            textSize = 60f
            isFakeBoldText = true
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }

        private val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 124, 255, 124)
            textSize = 32f
            isFakeBoldText = true
        }

        private val fenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 255, 255, 0)
            textSize = 22f
            typeface = android.graphics.Typeface.MONOSPACE
        }

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 0, 0, 0)
        }

        fun setArrow(f: PointF, t: PointF) {
            from = f
            to = t
        }

        fun setStatus(text: String) {
            status = text
        }

        fun setDebug(rect: Rect, placement: String, statusMsg: String) {
            debugRect = rect
            debugFen = placement
            debugGrid = parsePlacement(placement)
            status = statusMsg
        }

        fun clear() {
            from = null
            to = null
        }

        private fun parsePlacement(placement: String): Array<CharArray> {
            val grid = Array(8) { CharArray(8) { ' ' } }
            val rows = placement.split('/')
            if (rows.size != 8) return grid
            for (r in 0 until 8) {
                var c = 0
                for (ch in rows[r]) {
                    if (ch.isDigit()) c += ch - '0'
                    else {
                        if (c < 8) grid[r][c] = ch
                        c++
                    }
                }
            }
            return grid
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            // debug board rect
            val dr = debugRect
            if (dr != null) {
                canvas.drawRect(dr.left.toFloat(), dr.top.toFloat(), dr.right.toFloat(), dr.bottom.toFloat(), debugRectPaint)
            }

            // debug piece letters on each square
            val grid = debugGrid
            if (dr != null && grid != null) {
                val sqSize = dr.width() / 8f
                cellPaint.textSize = sqSize * 0.55f
                cellOutlinePaint.textSize = sqSize * 0.55f
                for (r in 0 until 8) {
                    for (c in 0 until 8) {
                        val ch = grid[r][c]
                        if (ch == ' ') continue
                        val cx = dr.left + c * sqSize + sqSize / 2f
                        val cy = dr.top + r * sqSize + sqSize / 2f
                        val tw = cellPaint.measureText(ch.toString())
                        val tx = cx - tw / 2f
                        val ty = cy + sqSize * 0.18f
                        canvas.drawText(ch.toString(), tx, ty, cellOutlinePaint)
                        canvas.drawText(ch.toString(), tx, ty, cellPaint)
                    }
                }
            }

            // arrow
            val f = from
            val t = to
            if (f != null && t != null) {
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

            // status + FEN bar at top
            val pad = 16f
            val lineH = 30f
            var y = 30f
            if (status.isNotEmpty()) {
                val w = statusPaint.measureText(status)
                canvas.drawRect(12f, y - 26f, 24f + w, y + 10f, bgPaint)
                canvas.drawText(status, 18f, y, statusPaint)
                y += lineH + 6f
            }
            if (debugFen.isNotEmpty()) {
                // wrap the FEN if long
                val maxChars = 40
                var i = 0
                while (i < debugFen.length) {
                    val end = minOf(i + maxChars, debugFen.length)
                    val part = debugFen.substring(i, end)
                    val w = fenPaint.measureText(part)
                    canvas.drawRect(12f, y - 22f, 24f + w, y + 8f, bgPaint)
                    canvas.drawText(part, 18f, y, fenPaint)
                    y += 26f
                    i = end
                }
            }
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
        return START_NOT_STICKY
    }
}
