package com.abyss.chess

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PointF
import android.graphics.Rect
import android.os.Build
import android.os.IBinder

class ArrowOverlayService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    private val stopReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            ChessAccessibilityService.instance?.setActive(false)
            EngineCoordinator.stop()
            ArrowOverlayRenderer.clear()
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        try {
            val filter = IntentFilter("com.abyss.chess.STOP")
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(stopReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(stopReceiver, filter)
            }
        } catch (_: Throwable) {}
        try { startAsForeground() } catch (_: Throwable) {}
    }

    private fun startAsForeground() {
        val channelId = "abyss_arrow"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(channelId, "Abyss Arrow", NotificationManager.IMPORTANCE_LOW))
        }
        val stopIntent = PendingIntent.getBroadcast(
            this, 0,
            Intent("com.abyss.chess.STOP").setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Abyss Chess")
                .setContentText("Tap STOP to stop engine and arrow")
                .addAction(Notification.Action.Builder(null, "STOP", stopIntent).build())
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Abyss Chess")
                .setContentText("Tap STOP to stop engine and arrow")
                .addAction(Notification.Action.Builder(null, "STOP", stopIntent).build())
                .build()
        }
        if (Build.VERSION.SDK_INT >= 34) startForeground(1001, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1001, notif)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(stopReceiver) }
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        return START_STICKY
    }

    fun setArrow(from: PointF, to: PointF, sqSize: Float) {}
    fun clearArrow() {}
    fun setDebugRect(rect: Rect?) {}
    fun setStatus(text: String) {}

    companion object {
        @Volatile var instance: ArrowOverlayService? = null
            private set
    }
}
