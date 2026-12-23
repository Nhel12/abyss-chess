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
            startService(Intent(this, ArrowOverlayService::class.java))
            startService(Intent(this, ControlOverlayService::class.java))
            statusLabel.text = "Running — open chess.com"
            Toast.makeText(this, "Cheat started", Toast.LENGTH_SHORT).show()
        } else {
            statusLabel.text = "Capture permission denied"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        eloSlider = findViewById(R.id.eloSlider)
        eloLabel = findViewById(R.id.eloLabel)
        statusLabel = findViewById(R.id.statusLabel)
        val btnStart: Button = findViewById(R.id.btnStart)
        val btnStop: Button = findViewById(R.id.btnStop)
        val btnTest: Button = findViewById(R.id.btnTest)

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

        btnStart.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Allow 'Draw over other apps' first", Toast.LENGTH_LONG).show()
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
                return@setOnClickListener
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        }

        btnStop.setOnClickListener {
            stopService(Intent(this, ScreenCaptureService::class.java))
            stopService(Intent(this, ArrowOverlayService::class.java))
            stopService(Intent(this, ControlOverlayService::class.java))
            EngineCoordinator.stop()
            statusLabel.text = "Stopped"
        }

        btnTest.setOnClickListener {
            if (EngineCoordinator.ensureStarted(this)) {
                statusLabel.text = "Engine ready"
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
