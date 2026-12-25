package com.abyss.chess

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var eloSlider: SeekBar
    private lateinit var depthSlider: SeekBar
    private lateinit var timeSlider: SeekBar
    private lateinit var eloLabel: TextView
    private lateinit var depthLabel: TextView
    private lateinit var timeLabel: TextView
    private lateinit var statusLabel: TextView
    private lateinit var instructionsLabel: TextView
    private lateinit var autoAnalysis: Switch
    private lateinit var autoColor: Switch

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val svc = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra("result_code", result.resultCode)
                putExtra("data", result.data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
            startOverlays()
            statusLabel.text = "Capture started — open chess.com"
        } else {
            statusLabel.text = "Capture denied"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        eloSlider = findViewById(R.id.eloSlider)
        depthSlider = findViewById(R.id.depthSlider)
        timeSlider = findViewById(R.id.timeSlider)
        eloLabel = findViewById(R.id.eloLabel)
        depthLabel = findViewById(R.id.depthLabel)
        timeLabel = findViewById(R.id.timeLabel)
        statusLabel = findViewById(R.id.statusLabel)
        instructionsLabel = findViewById(R.id.instructionsLabel)
        autoAnalysis = findViewById(R.id.autoAnalysisSwitch)
        autoColor = findViewById(R.id.autoColorSwitch)

        instructionsLabel.text = AppInfo.instructionsText

        val btnStartEngine: Button = findViewById(R.id.btnStartEngine)
        val btnStartCapture: Button = findViewById(R.id.btnStartCapture)
        val btnOverlay: Button = findViewById(R.id.btnOverlay)
        val btnStop: Button = findViewById(R.id.btnStop)

        eloSlider.max = 2900
        eloSlider.progress = (EngineCoordinator.targetElo - 100).coerceIn(0, 2900)
        updateEloLabel(EngineCoordinator.targetElo)

        depthSlider.max = 18
        depthSlider.progress = (EngineCoordinator.depth - 2).coerceIn(0, 18)
        updateDepthLabel(EngineCoordinator.depth)

        timeSlider.max = 2900
        timeSlider.progress = (EngineCoordinator.thinkMs - 100).coerceIn(0, 2900)
        updateTimeLabel(EngineCoordinator.thinkMs)

        eloSlider.setOnSeekBarChangeListener(simpleSeek { p ->
            val elo = p + 100
            EngineCoordinator.targetElo = elo
            updateEloLabel(elo)
        })

        depthSlider.setOnSeekBarChangeListener(simpleSeek { p ->
            val d = p + 2
            EngineCoordinator.depth = d
            updateDepthLabel(d)
        })

        timeSlider.setOnSeekBarChangeListener(simpleSeek { p ->
            val ms = p + 100
            EngineCoordinator.thinkMs = ms
            updateTimeLabel(ms)
        })

        autoAnalysis.isChecked = EngineCoordinator.autoAnalysis
        autoColor.isChecked = EngineCoordinator.autoColor
        autoAnalysis.setOnCheckedChangeListener { _, checked -> EngineCoordinator.autoAnalysis = checked }
        autoColor.setOnCheckedChangeListener { _, checked -> EngineCoordinator.autoColor = checked }

        btnStartEngine.setOnClickListener {
            if (EngineCoordinator.ensureStarted(this)) {
                statusLabel.text = "Engine ready"
                if (!EngineCoordinator.captureActive) {
                    requestCapture()
                } else {
                    startOverlays()
                }
            } else {
                statusLabel.text = "Engine failed — check libstockfish.so"
            }
        }

        btnStartCapture.setOnClickListener { requestCapture() }

        btnOverlay.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
                return@setOnClickListener
            }
            startOverlays()
            Toast.makeText(this, "Floating panel shown", Toast.LENGTH_SHORT).show()
        }

        btnStop.setOnClickListener {
            stopService(Intent(this, ScreenCaptureService::class.java))
            stopService(Intent(this, ArrowOverlayService::class.java))
            stopService(Intent(this, ControlOverlayService::class.java))
            EngineCoordinator.captureActive = false
            EngineCoordinator.stop()
            statusLabel.text = "Stopped"
        }

        ScreenCaptureService.captureListener = { bmp ->
            EngineCoordinator.onFrame(this, bmp)
        }

        requestNotificationPermission()

        if (EngineCoordinator.ensureStarted(this)) {
            statusLabel.text = "Engine ready"
        } else {
            statusLabel.text = "Engine not loaded yet"
        }

        if (intent?.getBooleanExtra("auto_capture", false) == true) {
            requestCapture()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("auto_capture", false)) {
            requestCapture()
        }
    }

    private fun requestCapture() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow 'Draw over other apps' first", Toast.LENGTH_LONG).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        requestNotificationPermission()
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    override fun onResume() {
        super.onResume()
        statusLabel.text = EngineCoordinator.statusText
    }

    private fun startOverlays() {
        try { startService(Intent(this, ArrowOverlayService::class.java)) } catch (_: Exception) {}
        try { startService(Intent(this, ControlOverlayService::class.java)) } catch (_: Exception) {}
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }

    private fun simpleSeek(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) = onChange(progress)
        override fun onStartTrackingTouch(sb: SeekBar?) {}
        override fun onStopTrackingTouch(sb: SeekBar?) {}
    }

    private fun updateEloLabel(elo: Int) { eloLabel.text = "Engine strength: $elo ELO" }
    private fun updateDepthLabel(d: Int) { depthLabel.text = "Search depth: $d" }
    private fun updateTimeLabel(ms: Int) { timeLabel.text = "Thinking time: $ms ms" }
}
