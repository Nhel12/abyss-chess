package com.abyss.chess

import android.content.Context
import android.content.Intent
import android.graphics.PointF
import com.github.bhlangonijr.chesslib.Board
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object EngineCoordinator {
    private val engine = ChessEngine()
    private val engineReady = AtomicBoolean(false)
    private val engineStarting = AtomicBoolean(false)
    private val busy = AtomicBoolean(false)

    @Volatile var targetElo: Int = 2000
    @Volatile var depth: Int = 14
    @Volatile var thinkMs: Int = 500
    @Volatile var userIsWhite: Boolean = true
    @Volatile var autoColor: Boolean = true
    @Volatile var autoAnalysis: Boolean = true
    @Volatile var paused: Boolean = false
    @Volatile var captureActive: Boolean = false
    @Volatile var panelExpanded: Boolean = true
    @Volatile var statusText: String = "Idle"

    private var lastFen: String? = null
    private var lastMove: String? = null
    private var lastPlacement: Map<String, Char>? = null
    private var lastSideToMove: Boolean? = null
    @Volatile private var pendingState: BoardState? = null
    @Volatile private var arrowCleared = true

    @Volatile var boardLastSeenMs: Long = 0L
        private set

    fun noteChessEvent() {
        boardLastSeenMs = System.currentTimeMillis()
    }

    fun noteBoardSeen() {
        noteChessEvent()
    }

    fun onBoardStale() {
        if (arrowCleared && lastMove == null) return
        ArrowOverlayRenderer.clear()
        arrowCleared = true
        lastMove = null
        lastFen = null
        statusText = "No board"
    }

    fun ensureStarted(context: Context): Boolean {
        val app = context.applicationContext
        runCatching { app.stopService(Intent(app, ScreenCaptureService::class.java)) }
        captureActive = false
        startOverlayService(app)

        if (engineReady.get()) {
            ChessAccessibilityService.instance?.setActive(true)
            return true
        }

        if (!engineStarting.compareAndSet(false, true)) return false
        paused = false
        statusText = "Starting engine..."

        CoroutineScope(Dispatchers.IO).launch {
            try {
                engine.start(app.applicationInfo.nativeLibraryDir)
                engineReady.set(true)
                ChessAccessibilityService.instance?.setActive(true)
                statusText = if (ChessAccessibilityService.isEnabled(app)) {
                    "Accessibility ready"
                } else {
                    "Enable Accessibility"
                }

                val ps = pendingState
                if (ps != null) {
                    pendingState = null
                    onBoardState(ps, app)
                }
            } catch (t: Throwable) {
                engineReady.set(false)
                statusText = "Engine failed: ${t.message}"
            } finally {
                engineStarting.set(false)
            }
        }
        return false
    }

    private fun startOverlayService(context: Context) {
        val app = context.applicationContext
        val intent = Intent(app, ArrowOverlayService::class.java)
        runCatching { app.startForegroundService(intent) }
            .recoverCatching { app.startService(intent) }
    }

    fun stop() {
        runCatching { engine.stop() }
        engineReady.set(false)
        engineStarting.set(false)
        ChessAccessibilityService.instance?.setActive(false)
        captureActive = false
        lastFen = null
        lastMove = null
        lastPlacement = null
        lastSideToMove = null
        pendingState = null
        ArrowOverlayRenderer.clear()
        arrowCleared = true
        boardLastSeenMs = 0L
        statusText = "Stopped"
    }

    fun resetLearning() {
        lastFen = null
        lastMove = null
        lastPlacement = null
        lastSideToMove = null
        ArrowOverlayRenderer.clear()
        arrowCleared = true
        statusText = "Reset"
    }

    fun toggleColor() {
        userIsWhite = !userIsWhite
        autoColor = false
        statusText = "Color manual: ${if (userIsWhite) "W" else "B"}"
    }

    fun toggleArrow(context: Context) {
        ArrowOverlayRenderer.setEnabled(
            context.applicationContext,
            !ArrowOverlayRenderer.enabled
        )
        statusText = "Arrow: ${if (ArrowOverlayRenderer.enabled) "ON" else "OFF"}"
    }

    fun toggleAntiBlunder() {
        EloManager.antiBlunder = !EloManager.antiBlunder
        statusText = "AntiBlunder: ${if (EloManager.antiBlunder) "ON" else "OFF"}"
    }

    fun toggleAntiMiss() {
        EloManager.antiMiss = !EloManager.antiMiss
        statusText = "AntiMiss: ${if (EloManager.antiMiss) "ON" else "OFF"}"
    }

    fun toggleHumanizer() {
        EloManager.humanizer = !EloManager.humanizer
        statusText = "Humanizer: ${if (EloManager.humanizer) "ON" else "OFF"}"
    }

    fun isStarted(): Boolean = engineReady.get()
    fun isLearned(): Boolean = true

    fun onBoardState(state: BoardState, context: Context, force: Boolean = false) {
        if (state.signature.startsWith("diag|")) return
        noteBoardSeen()

        if (!engineReady.get()) {
            pendingState = state
            ensureStarted(context)
            return
        }

        val playerWhite = state.playerIsWhite
        userIsWhite = playerWhite
        autoColor = true

        val inferred = inferSideToMove(state)
        val sideWhite = if (state.turnKnown) state.sideToMove else inferred
        lastSideToMove = sideWhite

        if (busy.get()) return
        busy.set(true)

        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val myTurn = sideWhite == playerWhite
                val arr = if (ArrowOverlayRenderer.isReady()) "ok" else "no"
                val base =
                    "color=${if (playerWhite) "W" else "B"} | " +
                    "turn=${if (myTurn) "YOU" else "OPP"} | " +
                    "pieces=${state.placement.size} | arr=$arr"

                if (!myTurn) {
                    statusText = "Opponent's turn | $base"
                    if (!arrowCleared) {
                        ArrowOverlayRenderer.clear()
                        arrowCleared = true
                    }
                    lastMove = null
                    return@launch
                }

                val fen = state.fen
                var move = lastMove

                if (fen != lastFen || move == null) {
                    statusText = "Thinking... | $base"
                    val computed = EloManager.pickMove(
                        engine,
                        fen,
                        targetElo,
                        depth,
                        thinkMs
                    )

                    if (!isLegalUci(fen, computed)) {
                        statusText = "No legal move | $base"
                        return@launch
                    }

                    lastFen = fen
                    lastMove = computed
                    move = computed
                    arrowCleared = true
                }

                val fromSq = move.substring(0, 2)
                val toSq = move.substring(2, 4)
                val fromRect = state.squareRects[fromSq]
                val toRect = state.squareRects[toSq]

                if (fromRect == null || toRect == null) {
                    statusText = "No rect $fromSq/$toSq | $base"
                    return@launch
                }

                val fromPt = PointF(
                    fromRect.exactCenterX(),
                    fromRect.exactCenterY()
                )
                val toPt = PointF(
                    toRect.exactCenterX(),
                    toRect.exactCenterY()
                )
                val sqSize = fromRect.width().toFloat()

                ArrowOverlayRenderer.setArrow(appContext, fromPt, toPt, sqSize)
                arrowCleared = false
                statusText = "Play $fromSq → $toSq | $base"
            } catch (t: Throwable) {
                statusText = "Err: ${t.message}"
            } finally {
                busy.set(false)
            }
        }
    }

    private fun isLegalUci(fen: String, uci: String): Boolean {
        if (uci.length < 4) return false
        return try {
            val b = Board()
            b.loadFromFen(fen)
            val want = uci.substring(0, 4).lowercase()
            b.legalMoves().any {
                it.from.value().lowercase() + it.to.value().lowercase() == want
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun inferSideToMove(state: BoardState): Boolean {
        val prev = lastPlacement
        val prevSide = lastSideToMove
        lastPlacement = state.placement

        if (prev == null || prev == state.placement) {
            val s = prevSide ?: state.sideToMove
            lastSideToMove = s
            return s
        }

        var movedWhite = false
        var movedBlack = false
        val allKeys = prev.keys + state.placement.keys

        for (sq in allKeys) {
            val old = prev[sq]
            val new = state.placement[sq]
            if (old != new && new != null) {
                if (new.isUpperCase()) movedWhite = true else movedBlack = true
            }
        }

        val side = when {
            movedWhite && !movedBlack -> false
            movedBlack && !movedWhite -> true
            else -> state.sideToMove
        }

        lastSideToMove = side
        return side
    }

    fun onFrame(context: Context, screen: android.graphics.Bitmap) {}
}
