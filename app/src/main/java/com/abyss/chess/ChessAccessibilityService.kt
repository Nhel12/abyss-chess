package com.abyss.chess

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class ChessAccessibilityService : AccessibilityService() {
    private var lastSignature: String? = null
    private val parsing = AtomicBoolean(false)
    private val scope = CoroutineScope(Dispatchers.Default)
    @Volatile private var lastParseMs = 0L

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

        val now = System.currentTimeMillis()
        if (now - lastParseMs < 150) return
        if (!parsing.compareAndSet(false, true)) return
        lastParseMs = now

        val root = rootInActiveWindow
        if (root == null) { parsing.set(false); return }

        scope.launch {
            try {
                val state = BoardState.fromAccessibility(root) ?: return@launch
                if (state.signature == lastSignature) {
                    EngineCoordinator.onBoardState(state, this@ChessAccessibilityService, force = true)
                    return@launch
                }
                lastSignature = state.signature
                EngineCoordinator.onBoardState(state, this@ChessAccessibilityService, force = false)
            } catch (_: Throwable) {
            } finally {
                parsing.set(false)
            }
        }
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
