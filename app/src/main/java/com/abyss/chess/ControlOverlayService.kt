package com.abyss.chess

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.app.NotificationCompat

class ControlOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var panel: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var eloLabel: TextView? = null
    private var pauseBtn: Button? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        addPanel()
        postNotification()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun addPanel() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#DD101820"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#5500FFAA"))
            }
        }

        val title = TextView(this).apply {
            text = "abyss-chess"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        }

        eloLabel = TextView(this).apply {
            text = "Strength: ${EngineCoordinator.targetElo} ELO"
            setTextColor(Color.parseColor("#7CFF7C"))
            textSize = 13f
        }

        val seek = SeekBar(this).apply {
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

        pauseBtn = Button(this).apply {
            text = if (EngineCoordinator.paused) "Resume" else "Pause"
            setOnClickListener {
                EngineCoordinator.paused = !EngineCoordinator.paused
                text = if (EngineCoordinator.paused) "Resume" else "Pause"
            }
        }

        val captureBtn = Button(this).apply {
            text = "Capture"
            setOnClickListener {
                startActivity(
                    Intent(this@ControlOverlayService, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }

        val hideBtn = Button(this).apply {
            text = "Hide"
            setOnClickListener { stopSelf() }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(pauseBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(captureBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(hideBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        root.addView(title)
        root.addView(eloLabel)
        root.addView(seek)
        root.addView(row)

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
            y = dp(80)
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0
        var touchY = 0
        title.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params!!.x
                    initialY = params!!.y
                    touchX = event.rawX.toInt()
                    touchY = event.rawY.toInt()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params!!.x = initialX + (event.rawX.toInt() - touchX)
                    params!!.y = initialY + (event.rawY.toInt() - touchY)
                    wm.updateViewLayout(panel, params)
                    true
                }
                else -> true
            }
        }

        wm.addView(root, params)
        panel = root
    }

    override fun onDestroy() {
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
        super.onDestroy()
    }

    private fun postNotification() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = "abyss_control"
        if (nm.getNotificationChannel(ch) == null) {
            nm.createNotificationChannel(NotificationChannel(ch, "abyss-chess controls", NotificationManager.IMPORTANCE_LOW))
        }
        val n = NotificationCompat.Builder(this, ch)
            .setContentTitle("abyss-chess")
            .setContentText("Floating control panel active")
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .build()
        nm.notify(1003, n)
    }
}
