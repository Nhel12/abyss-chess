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
    private var colorBtn: Button? = null
    private var arrowBtn: Button? = null

    private var wasCaptureActive = false
    private var autoCollapsedOnce = false

    private val handler = Handler(Looper.getMainLooper())
    private val statusUpdater = object : Runnable {
        override fun run() {
            val capture = if (EngineCoordinator.captureActive) "ON" else "OFF"
            val learned = if (EngineCoordinator.isLearned()) "yes" else "no"
            statusText?.text = "${EngineCoordinator.statusText}\nCap:$capture Lrn:$learned"
            startBtn?.text = if (EngineCoordinator.isStarted()) "Stop" else "Start"
            colorBtn?.text = "Color:${if (EngineCoordinator.userIsWhite) "W" else "B"}"
            arrowBtn?.text = "Arrow:${if (ArrowOverlayRenderer.enabled) "ON" else "OFF"}"

            if (EngineCoordinator.captureActive && !wasCaptureActive && !autoCollapsedOnce) {
                autoCollapsedOnce = true
                minimize()
            }
            wasCaptureActive = EngineCoordinator.captureActive

            handler.postDelayed(this, 500)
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
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(8)
            y = dp(36)
        }
    }

    private fun compactButton(text: String): Button = Button(this).apply {
        this.text = text
        textSize = 10f
        isAllCaps = false
        minWidth = 0
        minHeight = 0
        setPadding(dp(2), dp(2), dp(2), dp(2))
    }

    private fun buildExpanded(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6101820"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#6600FFAA"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(220), LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "Abyss Chess"
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val minBtn = Button(this).apply {
            text = "–"
            textSize = 11f
            isAllCaps = false
            minWidth = 0
            minHeight = 0
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener { minimize() }
        }

        header.addView(title)
        header.addView(minBtn)

        val dragTouch = View.OnTouchListener { _, event -> handleDrag(event) }
        header.setOnTouchListener(dragTouch)
        title.setOnTouchListener(dragTouch)

        statusText = TextView(this).apply {
            text = "Idle"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 9f
            maxLines = 3
            setPadding(0, dp(1), 0, dp(2))
        }

        eloLabel = TextView(this).apply {
            text = "Elo ${EngineCoordinator.targetElo}"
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
                    eloLabel?.text = "Elo $elo"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        depthLabel = TextView(this).apply {
            text = "Depth ${EngineCoordinator.depth}"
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
                    depthLabel?.text = "Depth $d"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        startBtn = compactButton("Start").apply {
            setOnClickListener {
                if (EngineCoordinator.isStarted()) {
                    EngineCoordinator.stop()
                } else {
                    EngineCoordinator.ensureStarted(this@ControlOverlayService)
                }
            }
        }

        val resetBtn = compactButton("Reset").apply {
            setOnClickListener { EngineCoordinator.resetLearning() }
        }

        row1.addView(startBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f))
        row1.addView(resetBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        colorBtn = compactButton("Color:W").apply {
            setOnClickListener { EngineCoordinator.toggleColor() }
        }

        arrowBtn = compactButton("Arrow:ON").apply {
            setOnClickListener {
                ArrowOverlayRenderer.setEnabled(this@ControlOverlayService.applicationContext, !ArrowOverlayRenderer.enabled)
            }
        }

        val hideBtn = compactButton("Hide").apply {
            setOnClickListener { stopSelf() }
        }

        row2.addView(colorBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(arrowBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(hideBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f))

        panel.addView(header)
        panel.addView(statusText)
        panel.addView(eloLabel)
        panel.addView(eloSlider)
        panel.addView(depthLabel)
        panel.addView(depthSlider)
        panel.addView(row1)
        panel.addView(row2)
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
                setColor(Color.parseColor("#E6101820"))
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
        EngineCoordinator.panelExpanded = false
    }

    private fun expand() {
        expandedView?.visibility = View.VISIBLE
        collapsedView?.visibility = View.GONE
        EngineCoordinator.panelExpanded = true
    }

    override fun onDestroy() {
        handler.removeCallbacks(statusUpdater)
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        EngineCoordinator.panelExpanded = false
        super.onDestroy()
    }
}
