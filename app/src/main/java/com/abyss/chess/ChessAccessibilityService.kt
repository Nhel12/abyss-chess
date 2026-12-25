package com.abyss.chess

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ChessAccessibilityService : AccessibilityService() {
    private var lastSignature: String? = null
    private var pendingSignature: String? = null
    private var pendingSince = 0L
    private val parsing = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var lastParseMs = 0L
    @Volatile var active: Boolean = false
        private set

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!active) return
            pollActiveWindow()
            mainHandler.postDelayed(this, 1500L)
        }
    }

    fun setActive(v: Boolean) {
        val was = active
        active = v
        if (v && !was) {
            mainHandler.post(pollRunnable)
        } else if (!v && was) {
            mainHandler.removeCallbacks(pollRunnable)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        active = EngineCoordinator.isStarted()
        EngineCoordinator.statusText = "Accessibility connected"
        if (active) {
            mainHandler.post(pollRunnable)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!active || event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg != "com.chess") return

        EngineCoordinator.noteChessEvent()

        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        requestParse()
    }

    private fun pollActiveWindow() {
        if (!active) return
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg != "com.chess") return

        EngineCoordinator.noteChessEvent()
        requestParse()
    }

    private fun requestParse() {
        val now = System.currentTimeMillis()
        if (now - lastParseMs < 500L) return
        if (!parsing.compareAndSet(false, true)) return
        lastParseMs = now

        executor.execute {
            try {
                val root = rootInActiveWindow
                if (root == null) {
                    scheduleRetry()
                    return@execute
                }
                val state = BoardState.fromAccessibility(root)
                if (state == null || state.signature.startsWith("diag|")) {
                    scheduleRetry()
                    return@execute
                }

                val sig = state.signature
                val now2 = System.currentTimeMillis()
                if (sig != pendingSignature) {
                    pendingSignature = sig
                    pendingSince = now2
                    return@execute
                }
                if (now2 - pendingSince < 700L) return@execute
                if (sig == lastSignature) return@execute

                lastSignature = sig
                EngineCoordinator.onBoardState(state, this, force = false)
            } catch (_: Throwable) {
            } finally {
                parsing.set(false)
            }
        }
    }

    private fun scheduleRetry() {
        if (!active) return
        parsing.set(false)
        mainHandler.postDelayed({
            if (active && parsing.compareAndSet(false, true)) {
                lastParseMs = System.currentTimeMillis()
                executor.execute {
                    try {
                        val root = rootInActiveWindow ?: return@execute
                        val state = BoardState.fromAccessibility(root) ?: return@execute
                        if (state.signature.startsWith("diag|")) return@execute
                        val sig = state.signature
                        val now2 = System.currentTimeMillis()
                        if (sig != pendingSignature) {
                            pendingSignature = sig
                            pendingSince = now2
                            return@execute
                        }
                        if (now2 - pendingSince < 700L) return@execute
                        if (sig == lastSignature) return@execute
                        lastSignature = sig
                        EngineCoordinator.onBoardState(state, this, force = false)
                    } catch (_: Throwable) {
                    } finally {
                        parsing.set(false)
                    }
                }
            }
        }, 300)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        runCatching { mainHandler.removeCallbacks(pollRunnable) }
        runCatching { executor.shutdownNow() }
        if (instance === this) instance = null
        super.onDestroy()
    }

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
