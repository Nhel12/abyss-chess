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

    private var wasCaptureActive = false
    private var autoCollapsedOnce = false

    private val handler = Handler(Looper.getMainLooper())
    private val statusUpdater = object : Runnable {
        override fun run() {
            val capture = if (EngineCoordinator.captureActive) "ON" else "OFF"
            val learned = if (EngineCoordinator.isLearned()) "yes" else "no"
            statusText?.text = "Status: ${EngineCoordinator.statusText}\nCapture: $capture | Learned: $learned"
            startBtn?.text = if (EngineCoordinator.isStarted()) "Stop Engine" else "Start Engine"
            colorBtn?.text = "Color: ${if (EngineCoordinator.userIsWhite) "W" else "B"}"

            if (EngineCoordinator.captureActive && !wasCaptureActive && !autoCollapsedOnce) {
                autoCollapsedOnce = true
                minimize()
            }
            wasCaptureActive = EngineCoordinator.captureActive

            handler.postDelayed(this, 700)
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
            x = dp(12)
            y = dp(40)
        }
    }

    private fun buildExpanded(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6101820"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#6600FFAA"))
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "Abyss Chess"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val minBtn = Button(this).apply {
            text = "–"
            textSize = 14f
            setOnClickListener { minimize() }
        }

        header.addView(title)
        header.addView(minBtn)

        val dragTouch = View.OnTouchListener { _, event -> handleDrag(event) }
        header.setOnTouchListener(dragTouch)
        title.setOnTouchListener(dragTouch)

        statusText = TextView(this).apply {
            text = "Status: Idle\nCapture: OFF | Learned: no"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 11f
            setPadding(0, dp(2), 0, dp(4))
        }

        eloLabel = TextView(this).apply {
            text = "Strength: ${EngineCoordinator.targetElo} ELO"
            setTextColor(Color.parseColor("#7CFF7C"))
            textSize = 12f
        }

        val eloSlider = SeekBar(this).apply {
            max = 2900
            progress = (EngineCoordinator.targetElo - 100).coerceIn(0, 2900)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val elo = p + 100
                    EngineCoordinator.targetElo = elo
                    eloLabel?.text = "Strength: $elo ELO"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        depthLabel = TextView(this).apply {
            text = "Depth: ${EngineCoordinator.depth}"
            setTextColor(Color.parseColor("#7CFF7C"))
            textSize = 12f
        }

        val depthSlider = SeekBar(this).apply {
            max = 18
            progress = (EngineCoordinator.depth - 2).coerceIn(0, 18)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val d = p + 2
                    EngineCoordinator.depth = d
                    depthLabel?.text = "Depth: $d"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        startBtn = Button(this).apply {
            text = if (EngineCoordinator.isStarted()) "Stop Engine" else "Start Engine"
            setOnClickListener {
                if (EngineCoordinator.isStarted()) {
                    EngineCoordinator.stop()
                    text = "Start Engine"
                } else {
                    if (EngineCoordinator.ensureStarted(this@ControlOverlayService)) {
                        text = "Stop Engine"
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
            text = "Reset"
            setOnClickListener { EngineCoordinator.resetLearning() }
        }

        colorBtn = Button(this).apply {
            text = "Color: ${if (EngineCoordinator.userIsWhite) "W" else "B"}"
            setOnClickListener { EngineCoordinator.toggleColor() }
        }

        val hideBtn = Button(this).apply {
            text = "Hide"
            setOnClickListener { stopSelf() }
        }

        row.addView(startBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
        row.addView(resetBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(colorBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
        row.addView(hideBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        panel.addView(header)
        panel.addView(statusText)
        panel.addView(eloLabel)
        panel.addView(eloSlider)
        panel.addView(depthLabel)
        panel.addView(depthSlider)
        panel.addView(row)
        return panel
    }

    private fun buildCollapsed(): View {
        return TextView(this).apply {
            text = "♞"
            textSize = 22f
            setTextColor(Color.parseColor("#7CFF7C"))
            setGravity(Gravity.CENTER)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6101820"))
                cornerRadius = dp(28).toFloat()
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
