package com.abyss.chess

import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class ControlOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var root: LinearLayout? = null
    private var expandedView: LinearLayout? = null
    private var collapsedView: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var eloLabel: TextView? = null
    private var eloSlider: SeekBar? = null
    private var eloInput: EditText? = null
    private var depthLabel: TextView? = null
    private var depthSlider: SeekBar? = null
    private var thinkLabel: TextView? = null
    private var thinkSlider: SeekBar? = null
    private var statusText: TextView? = null
    private var startBtn: Button? = null
    private var arrowBtn: Button? = null
    private var abBtn: Button? = null
    private var amBtn: Button? = null
    private var humBtn: Button? = null

    private var logWindow: LinearLayout? = null
    private var logText: TextView? = null
    private var logParams: WindowManager.LayoutParams? = null

    private var autoCollapsedOnce = false
    private var isEditingElo = false
    private var suppressFocus = false

    private val handler = Handler(Looper.getMainLooper())
    private val statusUpdater = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val seen = EngineCoordinator.boardLastSeenMs
            if (seen > 0L && now - seen > 4000L) {
                EngineCoordinator.onBoardStale()
            }

            if (isEditingElo && eloInput?.isFocused != true) {
                releasePanelFocus()
            }

            val src = if (EngineCoordinator.captureActive) "CAP" else "AX"
            val lrn = if (EngineCoordinator.isLearned()) "yes" else "no"
            statusText?.text = "${EngineCoordinator.statusText}\nSrc:$src | Lrn:$lrn"
            val short = EngineCoordinator.statusText.substringBefore('\n')
            collapsedView?.text = "♞ $short"
            startBtn?.text = if (EngineCoordinator.isStarted()) "Stop" else "Start"
            arrowBtn?.text = "Arrow:${if (ArrowOverlayRenderer.enabled) "ON" else "OFF"}"
            abBtn?.text = "AB:${if (EloManager.antiBlunder) "ON" else "OFF"}"
            amBtn?.text = "AM:${if (EloManager.antiMiss) "ON" else "OFF"}"
            humBtn?.text = "HUM:${if (EloManager.humanizer) "ON" else "OFF"}"
            if (logWindow != null) refreshLogs()
            if (EngineCoordinator.isStarted() && !autoCollapsedOnce && !isEditingElo) {
                autoCollapsedOnce = true
                minimize()
            }
            handler.postDelayed(this, 400)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        runCatching { stopService(Intent(this, ScreenCaptureService::class.java)) }
        EngineCoordinator.captureActive = false
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        addPanelSafe()
        handler.post(statusUpdater)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun addPanelSafe() {
        try {
            buildRoot()
            wm.addView(root, params)
            minimize()
        } catch (_: Exception) {}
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
            x = dp(6)
            y = dp(6)
        }
    }

    private fun compactBtn(text: String): Button = Button(this).apply {
        this.text = text
        textSize = 11f
        isAllCaps = false
        minWidth = 0
        minHeight = 0
        setPadding(dp(4), dp(2), dp(4), dp(2))
    }

    private fun buildExpanded(): LinearLayout {
        val dm = resources.displayMetrics
        val panelWidth = (dm.widthPixels - dp(12)).coerceAtLeast(dp(280))
        val maxPanelHeight = (dm.heightPixels * 0.22f).toInt().coerceAtLeast(dp(120))

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(panelWidth, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(panelWidth, maxPanelHeight)
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6101820"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#6600FFAA"))
            }
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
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
            isAllCaps = false
            minWidth = 0
            minHeight = 0
            setPadding(dp(8), 0, dp(8), 0)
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
            textSize = 10f
            maxLines = 2
            setPadding(0, dp(2), 0, dp(2))
        }

        val sliderRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        eloLabel = TextView(this).apply {
            text = "Elo ${EngineCoordinator.targetElo}"
            setTextColor(Color.parseColor("#7CFF7C"))
            textSize = 10f
            layoutParams = LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        eloInput = EditText(this).apply {
            hint = "Elo"
            textSize = 10f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#666666"))
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE
            layoutParams = LinearLayout.LayoutParams(dp(56), LinearLayout.LayoutParams.WRAP_CONTENT)
            setPadding(dp(4), dp(2), dp(4), dp(2))
            setText(EngineCoordinator.targetElo.toString())
            setOnFocusChangeListener { _, hasFocus ->
                if (suppressFocus) return@setOnFocusChangeListener
                isEditingElo = hasFocus
                setPanelFocusable(hasFocus)
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    applyEloInput()
                    releasePanelFocus()
                    true
                } else false
            }
        }

        eloSlider = SeekBar(this).apply {
            max = 3100
            progress = (EngineCoordinator.targetElo - 100).coerceIn(0, 3100)
            layoutParams = LinearLayout.LayoutParams(0, dp(26), 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val elo = p + 100
                    EngineCoordinator.targetElo = elo
                    eloLabel?.text = "Elo $elo"
                    if (fromUser && eloInput != null && !eloInput!!.isFocused) {
                        eloInput?.setText(elo.toString())
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    EngineCoordinator.onEloChanged()
                    syncScaledControls()
                }
            })
        }

        val eloSetBtn = compactBtn("Set").apply {
            setOnClickListener {
                applyEloInput()
                releasePanelFocus()
            }
        }

        sliderRow1.addView(eloLabel)
        sliderRow1.addView(eloInput)
        sliderRow1.addView(eloSetBtn)
        sliderRow1.addView(eloSlider)

        depthLabel = TextView(this).apply {
            text = "D ${EngineCoordinator.depth}"
            setTextColor(Color.parseColor("#7CFF7C"))
            textSize = 10f
            layoutParams = LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        depthSlider = SeekBar(this).apply {
            max = 20
            progress = (EngineCoordinator.depth - 2).coerceIn(0, 20)
            layoutParams = LinearLayout.LayoutParams(0, dp(26), 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val d = p + 2
                    EngineCoordinator.depth = d
                    depthLabel?.text = "D $d"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    EngineCoordinator.onSettingsChanged()
                }
            })
        }

        sliderRow1.addView(depthLabel)
        sliderRow1.addView(depthSlider)

        val sliderRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        thinkLabel = TextView(this).apply {
            text = "T ${EngineCoordinator.thinkMs}ms"
            setTextColor(Color.parseColor("#7CFF7C"))
            textSize = 10f
            layoutParams = LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        thinkSlider = SeekBar(this).apply {
            max = 24
            progress = ((EngineCoordinator.thinkMs - 100) / 100).coerceIn(0, 24)
            layoutParams = LinearLayout.LayoutParams(0, dp(26), 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val t = (p + 1) * 100
                    EngineCoordinator.thinkMs = t
                    thinkLabel?.text = "T ${t}ms"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    EngineCoordinator.onSettingsChanged()
                }
            })
        }

        sliderRow2.addView(thinkLabel)
        sliderRow2.addView(thinkSlider)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        startBtn = compactBtn("Start").apply {
            setOnClickListener {
                if (EngineCoordinator.isStarted()) EngineCoordinator.stop()
                else EngineCoordinator.ensureStarted(this@ControlOverlayService)
            }
        }

        val resetBtn = compactBtn("Reset").apply {
            setOnClickListener { EngineCoordinator.resetLearning() }
        }

        arrowBtn = compactBtn("Arrow:ON").apply {
            setOnClickListener {
                ArrowOverlayRenderer.setEnabled(this@ControlOverlayService.applicationContext, !ArrowOverlayRenderer.enabled)
            }
        }

        val hideBtn = compactBtn("Hide").apply {
            setOnClickListener { stopSelf() }
        }

        row1.addView(startBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
        row1.addView(resetBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row1.addView(arrowBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
        row1.addView(hideBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f))

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        abBtn = compactBtn("AB:ON").apply {
            setOnClickListener { EngineCoordinator.toggleAntiBlunder() }
        }

        amBtn = compactBtn("AM:ON").apply {
            setOnClickListener { EngineCoordinator.toggleAntiMiss() }
        }

        humBtn = compactBtn("HUM:ON").apply {
            setOnClickListener { EngineCoordinator.toggleHumanizer() }
        }

        row2.addView(abBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(amBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(humBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val row3 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val logsBtn = compactBtn("Logs").apply {
            setOnClickListener { toggleLogWindow() }
        }

        row3.addView(logsBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        panel.addView(header)
        panel.addView(statusText)
        panel.addView(sliderRow1)
        panel.addView(sliderRow2)
        panel.addView(row1)
        panel.addView(row2)
        panel.addView(row3)
        panel.addView(buildInfoSection())

        scroll.addView(panel)
        outer.addView(scroll)
        return outer
    }

    private fun syncScaledControls() {
        depthLabel?.text = "D ${EngineCoordinator.depth}"
        thinkLabel?.text = "T ${EngineCoordinator.thinkMs}ms"
        depthSlider?.progress = (EngineCoordinator.depth - 2).coerceIn(0, 20)
        thinkSlider?.progress = ((EngineCoordinator.thinkMs - 100) / 100).coerceIn(0, 24)
    }

    private fun toggleLogWindow() {
        if (logWindow != null) {
            closeLogWindow()
        } else {
            openLogWindow()
        }
    }

    private fun openLogWindow() {
        try {
            val dm = resources.displayMetrics
            val width = (dm.widthPixels * 0.92f).toInt().coerceAtLeast(dp(280))
            val height = (dm.heightPixels * 0.55f).toInt().coerceAtLeast(dp(220))

            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F2101820"))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), Color.parseColor("#AA00FFAA"))
                }
                layoutParams = LinearLayout.LayoutParams(width, height)
            }

            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val logTitle = TextView(this).apply {
                text = "Engine Log"
                setTextColor(Color.parseColor("#00FFAA"))
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val copyBtn = compactBtn("Copy").apply {
                setOnClickListener { copyLogs() }
            }

            val clearBtn = compactBtn("Clear").apply {
                setOnClickListener {
                    ChessEngine.clearLogs()
                    refreshLogs()
                }
            }

            val closeBtn = compactBtn("Close").apply {
                setOnClickListener { closeLogWindow() }
            }

            head.addView(logTitle)
            head.addView(copyBtn)
            head.addView(clearBtn)
            head.addView(closeBtn)

            val scroll = ScrollView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
                isFillViewport = true
                isVerticalScrollBarEnabled = true
            }

            logText = TextView(this).apply {
                setTextColor(Color.parseColor("#CCCCCC"))
                textSize = 9f
                typeface = Typeface.MONOSPACE
                setPadding(dp(4), dp(4), dp(4), dp(4))
                text = ChessEngine.recentLogs()
            }

            scroll.addView(logText)
            box.addView(head)
            box.addView(scroll)

            logParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }

            wm.addView(box, logParams)
            logWindow = box
            refreshLogs()
        } catch (t: Throwable) {
            Toast.makeText(this, "Log window failed: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshLogs() {
        val tv = logText ?: return
        val logs = ChessEngine.recentLogs()
        tv.text = if (logs.isEmpty()) "(no engine logs yet)" else logs
    }

    private fun copyLogs() {
        val logs = ChessEngine.recentLogs()
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("AbyssEngineLog", logs))
        Toast.makeText(this, "Logs copied (${logs.count { it == '\n' } + 1} lines)", Toast.LENGTH_SHORT).show()
    }

    private fun closeLogWindow() {
        val w = logWindow ?: return
        runCatching { wm.removeView(w) }
        logWindow = null
        logText = null
        logParams = null
    }

    private fun setPanelFocusable(focusable: Boolean) {
        val p = params ?: return
        val r = root ?: return
        if (focusable) {
            p.flags = p.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            p.flags = p.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        runCatching { wm.updateViewLayout(r, p) }
        if (focusable) {
            eloInput?.requestFocus()
        }
    }

    private fun releasePanelFocus() {
        isEditingElo = false
        suppressFocus = true
        try {
            eloInput?.clearFocus()
            root?.clearFocus()
        } finally {
            suppressFocus = false
        }
        setPanelFocusable(false)
    }

    private fun applyEloInput() {
        val txt = eloInput?.text?.toString()?.trim() ?: return
        val v = txt.toIntOrNull() ?: return
        val clamped = v.coerceIn(100, 3200)
        EngineCoordinator.targetElo = clamped
        eloLabel?.text = "Elo $clamped"
        eloSlider?.progress = (clamped - 100).coerceIn(0, 3100)
        eloInput?.setText(clamped.toString())
        EngineCoordinator.onEloChanged()
        syncScaledControls()
    }

    private fun buildInfoSection(): LinearLayout {
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(2))
        }

        val infoHeader = TextView(this).apply {
            text = "Information"
            setTextColor(Color.parseColor("#00FFAA"))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(2))
        }

        val versionLine = TextView(this).apply {
            text = "Version: ${AppInfo.VERSION_NAME}"
            setTextColor(Color.WHITE)
            textSize = 11f
            setPadding(0, 0, 0, dp(4))
        }

        val whatsNewHeader = TextView(this).apply {
            text = "What's New and Fixes"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(2))
        }

        section.addView(infoHeader)
        section.addView(versionLine)
        section.addView(whatsNewHeader)

        for (item in AppInfo.whatsNew) {
            val tv = TextView(this).apply {
                text = "• $item"
                setTextColor(Color.parseColor("#CCCCCC"))
                textSize = 9.5f
                setPadding(dp(4), dp(1), 0, dp(1))
            }
            section.addView(tv)
        }

        return section
    }

    private fun buildCollapsed(): TextView {
        return TextView(this).apply {
            text = "♞ Idle"
            textSize = 11f
            setTextColor(Color.parseColor("#7CFF7C"))
            setGravity(Gravity.CENTER_VERTICAL)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            maxLines = 1
            maxWidth = dp(260)
            ellipsize = TextUtils.TruncateAt.END
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6101820"))
                cornerRadius = dp(22).toFloat()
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
        releasePanelFocus()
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
        closeLogWindow()
        releasePanelFocus()
        handler.removeCallbacks(statusUpdater)
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        EngineCoordinator.panelExpanded = false
        super.onDestroy()
    }
}
