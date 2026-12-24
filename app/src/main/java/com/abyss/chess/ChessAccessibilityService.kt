package com.abyss.chess

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

class ChessAccessibilityService : AccessibilityService() {
    private var lastSignature: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        runCatching { startService(Intent(this, ArrowOverlayService::class.java)) }
        EngineCoordinator.statusText = "Accessibility connected"
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg != "com.chess") return
        val root = rootInActiveWindow ?: return
        val state = BoardState.fromAccessibility(root) ?: return
        if (state.signature == lastSignature) return
        lastSignature = state.signature
        EngineCoordinator.onBoardState(state, this)
    }

    override fun onInterrupt() {}

    companion object {
        @Volatile var instance: ChessAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            val list = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            return list.any { it.resolveInfo.serviceInfo.packageName == context.packageName }
        }
    }
}
