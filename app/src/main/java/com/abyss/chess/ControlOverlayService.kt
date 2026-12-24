package com.abyss.chess

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

class ControlOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var root: LinearLayout? = null
    private var expandedView: LinearLayout? = null
    private var collapsedView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var eloLabel: TextView? = null
    private var depthLabel: TextView? = null
    private var statusText: TextView? = null
    private var startBtn: Button? = null

    private val handler = Handler(Looper.getMainLooper())
    private val statusUpdater = object : Runnable {
        override fun run() {
            val capture = if (EngineCoordinator.captureActive) "ON" else "OFF"
            val learned = if (EngineCoordinator.isLearned()) "yes" else "no"
            statusText?.text = "${EngineCoordinator.statusText}\nCap:$capture Lrn:$learned"
            startBtn?.text = if (EngineCoordinator.isStarted()) "STOP" else "START"
            handler.postDelayed(this, 600)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        addPanelSafe()
        handler.post(statusUpdater)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun addPanelSafe() {
        try {
            buildRoot()
            wm.addView(root, params)
        } catch (_: Exception) {
        }
    }

    private fun buildRoot() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        expandedView = buildExpanded()
        collapsedView = buildCollapsed()
        collapsedView!!.visibility = View.GONE
        root!!.addView(expandedView)
        root!!.addView(collapsedView)

        params = WindowManager.LayoutParams(
            dp(300),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 0
        }
    }

    private fun buildExpanded(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6080E14"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#6600FFAA"))
            }
        }

        // header row: title + minimize
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "abyss-chess"
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val minBtn = Button(this).apply {
            text = "–"
            textSize = 11f
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener { minimize() }
        }
        header.addView(title)
        header.addView(minBtn)

        // status line (small)
        statusText = TextView(this).apply {
            text = "Idle"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 9f
            maxLines = 2
            setPadding(0, dp(2), 0, dp(2))
        }

        // ELO row inline
        eloLabel = TextView(this).apply {
            text = "ELO ${EngineCoordinator.targetElo}"
            setTextColor(Color.parseColor("#7CFF7C"))
            textSize = 10f
        }
        val eloSlider = SeekBar(this).apply {
            max = 2900
            progress = (EngineCoordinator.targetElo - 100).coerceIn(0, 2900)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val elo = p + 100
                    EngineCoordinator.targetElo = elo
                    eloLabel?.text = "ELO $elo"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val eloRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        eloRow.addView(eloLabel, LinearLayout.LayoutParams(dp(52), LinearLayout.LayoutParams.WRAP_CONTENT))
        eloRow.addView(eloSlider, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // Depth row inline
        depthLabel = TextView(this).apply {
            text = "D ${EngineCoordinator.depth}"
            setTextColor(Color.parseColor("#7CFF7C"))
            textSize = 10f
        }
        val depthSlider = SeekBar(this).apply {
            max = 18
            progress = (EngineCoordinator.depth - 2).coerceIn(0, 18)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val d = p + 2
                    EngineCoordinator.depth = d
                    depthLabel?.text = "D $d"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val depthRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        depthRow.addView(depthLabel, LinearLayout.LayoutParams(dp(52), LinearLayout.LayoutParams.WRAP_CONTENT))
        depthRow.addView(depthSlider, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // button row
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        startBtn = Button(this).apply {
            text = if (EngineCoordinator.isStarted()) "STOP" else "START"
            textSize = 10f
            setPadding(dp(6), 0, dp(6), 0)
            setOnClickListener {
                if (EngineCoordinator.isStarted()) {
                    EngineCoordinator.stop()
                    text = "START"
                } else {
                    if (EngineCoordinator.ensureStarted(this@ControlOverlayService)) {
                        text = "STOP"
                        if (!EngineCoordinator.captureActive) {
                            val i = Intent(this@ControlOverlayService, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                .putExtra("auto_capture", true)
                            startActivity(i)
                        }
                    }
                }
            }
        }

        val resetBtn = Button(this).apply {
            text = "RESET"
            textSize = 10f
            setPadding(dp(6), 0, dp(6), 0)
            setOnClickListener { EngineCoordinator.resetLearning() }
        }

        val hideBtn = Button(this).apply {
            text = "HIDE"
            textSize = 10f
            setPadding(dp(6), 0, dp(6), 0)
            setOnClickListener { stopSelf() }
        }

        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(startBtn, lp)
        row.addView(resetBtn, lp)
        row.addView(hideBtn, lp)

        panel.addView(header)
        panel.addView(statusText)
        panel.addView(eloRow)
        panel.addView(depthRow)
        panel.addView(row)
        return panel
    }

    private fun buildCollapsed(): View {
        return TextView(this).apply {
            text = "♞"
            textSize = 18f
            setTextColor(Color.parseColor("#7CFF7C"))
            setGravity(Gravity.CENTER)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6080E14"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#8800FFAA"))
            }
            setOnClickListener { expand() }
            setOnTouchListener { v, e ->
                if (e.action == MotionEvent.ACTION_UP) v.performClick()
                handleDrag(e)
            }
        }
    }

    private var dragStartX = 0
    private var dragStartY = 0
    private var touchX = 0
    private var touchY = 0

    private fun handleDrag(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                dragStartX = params!!.x
                dragStartY = params!!.y
                touchX = event.rawX.toInt()
                touchY = event.rawY.toInt()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                params!!.x = dragStartX + (event.rawX.toInt() - touchX)
                params!!.y = dragStartY + (event.rawY.toInt() - touchY)
                runCatching { wm.updateViewLayout(root, params) }
                return true
            }
        }
        return false
    }

    private fun minimize() {
        expandedView?.visibility = View.GONE
        collapsedView?.visibility = View.VISIBLE
        params?.width = WindowManager.LayoutParams.WRAP_CONTENT
        params?.let { runCatching { wm.updateViewLayout(root, it) } }
    }

    private fun expand() {
        expandedView?.visibility = View.VISIBLE
        collapsedView?.visibility = View.GONE
        params?.width = dp(300)
        params?.let { runCatching { wm.updateViewLayout(root, it) } }
    }

    override fun onDestroy() {
        handler.removeCallbacks(statusUpdater)
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        super.onDestroy()
    }
}
