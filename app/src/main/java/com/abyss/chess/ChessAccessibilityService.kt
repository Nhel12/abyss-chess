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
            mainHandler.postDelayed(this, 120L)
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
        if (now - lastParseMs < 80L) return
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
                if (state == null) {
                    scheduleRetry()
                    return@execute
                }
                if (state.signature.startsWith("diag|")) {
                    EngineCoordinator.onBoardInvalid()
                    scheduleRetry()
                    return@execute
                }
                dispatch(state)
            } catch (_: Throwable) {
            } finally {
                parsing.set(false)
            }
        }
    }

    private fun dispatch(state: BoardState) {
        val sig = state.signature
        val now = System.currentTimeMillis()
        if (sig != pendingSignature) {
            pendingSignature = sig
            pendingSince = now
            // First sighting of a new position: clear the old arrow NOW,
            // not after the stability gate.
            EngineCoordinator.onBoardSignatureSeen(sig)
            return
        }
        if (now - pendingSince < 220L) return
        if (sig == lastSignature) {
            if (!EngineCoordinator.restoreArrowIfUnchanged(sig)) {
                if (!EngineCoordinator.isBusy()) {
                    EngineCoordinator.onBoardState(state, this, force = true)
                }
            }
            return
        }
        lastSignature = sig
        EngineCoordinator.onBoardState(state, this, force = false)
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
                        if (state.signature.startsWith("diag|")) {
                            EngineCoordinator.onBoardInvalid()
                            return@execute
                        }
                        dispatch(state)
                    } catch (_: Throwable) {
                    } finally {
                        parsing.set(false)
                    }
                }
            }
        }, 120)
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
