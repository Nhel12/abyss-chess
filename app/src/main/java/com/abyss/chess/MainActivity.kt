package com.abyss.chess

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var eloSlider: SeekBar
    private lateinit var eloLabel: TextView
    private lateinit var statusLabel: TextView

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
            Toast.makeText(this, "Capture started", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        eloSlider = findViewById(R.id.eloSlider)
        eloLabel = findViewById(R.id.eloLabel)
        statusLabel = findViewById(R.id.statusLabel)
        val btnCapture: Button = findViewById(R.id.btnCapture)
        val btnOverlay: Button = findViewById(R.id.btnOverlay)
        val btnWhite: Button = findViewById(R.id.btnWhite)
        val btnBlack: Button = findViewById(R.id.btnBlack)
        val btnAnalyze: Button = findViewById(R.id.btnAnalyze)

        eloSlider.max = 3000 - 100
        eloSlider.progress = (EngineCoordinator.targetElo - 100).coerceAtLeast(0)
        updateEloLabel(EngineCoordinator.targetElo)

        eloSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val elo = progress + 100
                EngineCoordinator.targetElo = elo
                updateEloLabel(elo)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        btnCapture.setOnClickListener {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        }

        btnOverlay.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                startService(Intent(this, ArrowOverlayService::class.java))
                Toast.makeText(this, "Overlay ready", Toast.LENGTH_SHORT).show()
            }
        }

        btnWhite.setOnClickListener {
            EngineCoordinator.userIsWhite = true
            statusLabel.text = "Color: white"
        }
        btnBlack.setOnClickListener {
            EngineCoordinator.userIsWhite = false
            statusLabel.text = "Color: black"
        }

        btnAnalyze.setOnClickListener {
            if (EngineCoordinator.ensureStarted(this)) {
                statusLabel.text = "Engine ready — waiting for next frame"
            } else {
                statusLabel.text = "Engine failed — check libstockfish.so"
            }
        }

        ScreenCaptureService.captureListener = { bmp ->
            EngineCoordinator.onFrame(this, bmp)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }

    private fun updateEloLabel(elo: Int) {
        eloLabel.text = "Cheat strength: $elo ELO"
    }
}