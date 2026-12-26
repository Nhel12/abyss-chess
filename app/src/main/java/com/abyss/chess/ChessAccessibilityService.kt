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
    @Volatile private var lastPkgLogMs = 0L
    @Volatile private var lastDiagLogMs = 0L
    @Volatile var active: Boolean = false
        private set

    private val pieceNames = Regex("""\b(Pawn|Knight|Bishop|Rook|Queen|King)\b""")
    private val squarePattern = Regex("""[a-h][1-8]""")

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!active) {
                if (EngineCoordinator.isStarted()) {
                    setActive(true)
                } else {
                    mainHandler.postDelayed(this, 200L)
                    return
                }
            }
            pollActiveWindow()
            mainHandler.postDelayed(this, 100L)
        }
    }

    fun setActive(v: Boolean) {
        val was = active
        active = v
        if (v && !was) {
            ChessEngine.log("AX active")
            mainHandler.removeCallbacks(pollRunnable)
            mainHandler.post(pollRunnable)
        } else if (!v && was) {
            ChessEngine.log("AX inactive")
            mainHandler.removeCallbacks(pollRunnable)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        ChessEngine.log("AX connected started=${EngineCoordinator.isStarted()}")
        EngineCoordinator.statusText = "Accessibility connected"
        if (EngineCoordinator.isStarted()) {
            setActive(true)
        } else {
            mainHandler.removeCallbacks(pollRunnable)
            mainHandler.postDelayed(pollRunnable, 200L)
        }
    }

    private fun looksLikePieceEvent(event: AccessibilityEvent): Boolean {
        try {
            val src = event.source ?: return false
            val cd = src.contentDescription?.toString() ?: ""
            val tx = src.text?.toString() ?: ""
            val combined = "$cd $tx"
            if (pieceNames.containsMatchIn(combined)) return true
            if (squarePattern.containsMatchIn(combined)) return true
        } catch (_: Throwable) {
        }
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!active) {
            if (EngineCoordinator.isStarted()) {
                setActive(true)
            } else {
                return
            }
        }
        val pkg = event.packageName?.toString() ?: return
        if (pkg != "com.chess") {
            logPkg(pkg)
            return
        }

        EngineCoordinator.noteChessEvent()

        if (looksLikePieceEvent(event)) {
            EngineCoordinator.onPieceMoveEvent()
        }

        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        requestParse()
    }

    private fun logPkg(pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastPkgLogMs < 5000L) return
        lastPkgLogMs = now
        ChessEngine.log("AX pkg=$pkg")
    }

    private fun pollActiveWindow() {
        if (!active) {
            if (EngineCoordinator.isStarted()) setActive(true) else return
        }
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg != "com.chess") {
            logPkg(pkg)
            return
        }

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
                    ChessEngine.log("parse null")
                    scheduleRetry()
                    return@execute
                }
                if (state.signature.startsWith("diag|")) {
                    logDiag(state.signature)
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

    private fun logDiag(sig: String) {
        val now = System.currentTimeMillis()
        if (now - lastDiagLogMs < 1000L) return
        lastDiagLogMs = now
        ChessEngine.log("parse $sig")
    }

    private fun dispatch(state: BoardState) {
        val sig = state.signature
        val now = System.currentTimeMillis()
        if (sig != pendingSignature) {
            pendingSignature = sig
            pendingSince = now
            EngineCoordinator.onBoardSignatureSeen(sig)
            return
        }
        if (now - pendingSince < 150L) return
        if (sig == lastSignature) {
            EngineCoordinator.tryRestoreArrow(sig)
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
                            logDiag(state.signature)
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
        }, 100)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        runCatching { mainHandler.removeCallbacks(pollRunnable) }
        runCatching { executor.shutdownNow() }
        ChessEngine.log("AX destroyed")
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
