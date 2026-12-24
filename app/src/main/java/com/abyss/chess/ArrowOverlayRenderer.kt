package com.abyss.chess

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object ArrowOverlayRenderer {
    private val main = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var view: ArrowView? = null
    private var added = false
    @Volatile var lastError: String = ""
    @Volatile var enabled: Boolean = true
    private var lastFrom: PointF? = null
    private var lastTo: PointF? = null
    private var lastSq: Float = 100f

    fun isReady(): Boolean = added && view != null

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        if (!on) {
            clear()
        } else {
            val f = lastFrom; val t = lastTo
            if (f != null && t != null) setArrow(context, f, t, lastSq)
        }
    }

    fun setArrow(context: Context, from: PointF, to: PointF, sqSize: Float) {
        lastFrom = PointF(from.x, from.y)
        lastTo = PointF(to.x, to.y)
        lastSq = sqSize
        val app = context.applicationContext
        main.post {
            if (!enabled) {
                view?.clear(); view?.invalidate(); return@post
            }
            ensureOnMain(app)
            val v = view
            if (v != null) {
                v.setArrow(from, to, sqSize)
                v.invalidate()
            } else {
                lastError = "no view (${lastError})"
            }
        }
    }

    fun clear() {
        main.post {
            view?.clear()
            view?.invalidate()
        }
    }

    private fun ensureOnMain(app: Context) {
        if (added && view != null) return
        try {
            val w = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val v = ArrowView(app)
            val ok = tryAdd(w, v, fullScreen = true) || tryAdd(w, v, fullScreen = false)
            if (ok) {
                wm = w; view = v; added = true; lastError = ""
            } else {
                lastError = "addView failed"
            }
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
        }
    }

    private fun tryAdd(w: WindowManager, v: ArrowView, fullScreen: Boolean): Boolean {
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
            w.addView(v, params)
            true
        } catch (_: Throwable) {
            false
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
            val a1 = angle + spread; val a2 = angle - spread
            val p1 = PointF(t.x + (headLen * cos(a1)).toFloat(), t.y + (headLen * sin(a1)).toFloat())
            val p2 = PointF(t.x + (headLen * cos(a2)).toFloat(), t.y + (headLen * sin(a2)).toFloat())

            canvas.drawLine(t.x, t.y, p1.x, p1.y, glowPaint)
            canvas.drawLine(t.x, t.y, p2.x, p2.y, glowPaint)
            canvas.drawLine(t.x, t.y, p1.x, p1.y, paint)
            canvas.drawLine(t.x, t.y, p2.x, p2.y, paint)
        }
    }
}
