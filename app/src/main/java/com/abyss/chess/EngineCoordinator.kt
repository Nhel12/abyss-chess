package com.abyss.chess

import android.content.Context
import android.content.Intent
import android.graphics.PointF
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object EngineCoordinator {
    private val engine = ChessEngine()
    private var started = false
    private val busy = AtomicBoolean(false)

    @Volatile var targetElo: Int = 2000
    @Volatile var depth: Int = 12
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

    fun ensureStarted(context: Context): Boolean {
        if (started) return true
        return try {
            engine.start(context.applicationInfo.nativeLibraryDir)
            started = true
            if (ArrowOverlayService.instance == null) {
                runCatching { context.startService(Intent(context, ArrowOverlayService::class.java)) }
            }
            statusText = if (ChessAccessibilityService.isEnabled(context)) "Accessibility ready"
            else "Enable Accessibility"
            true
        } catch (t: Throwable) {
            started = false
            statusText = "Engine failed: ${t.message}"
            false
        }
    }

    fun stop() {
        runCatching { engine.stop() }
        started = false
        lastFen = null
        lastMove = null
        lastPlacement = null
        lastSideToMove = null
        statusText = "Stopped"
    }

    fun resetLearning() {
        lastFen = null
        lastMove = null
        lastPlacement = null
        lastSideToMove = null
        statusText = "Reset"
    }

    fun toggleColor() {
        userIsWhite = !userIsWhite
        autoColor = false
        statusText = "Color manual: ${if (userIsWhite) "W" else "B"}"
    }

    fun isStarted(): Boolean = started
    fun isLearned(): Boolean = true

    fun onBoardState(state: BoardState, context: Context) {
        if (!started) ensureStarted(context)

        if (state.signature.startsWith("diag|")) {
            statusText = "A11Y: ${state.signature.removePrefix("diag|")}"
            return
        }

        val playerWhite = if (autoColor) state.playerIsWhite else userIsWhite
        val sideWhite = inferSideToMove(state, playerWhite)

        if (busy.get()) return
        busy.set(true)
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val myTurn = (sideWhite == playerWhite)
                val base = "color=${if (playerWhite) "W" else "B"} | turn=${if (myTurn) "YOU" else "OPP"} | pieces=${state.placement.size}"

                if (!myTurn) {
                    statusText = "Opponent's turn | $base"
                    ArrowOverlayService.instance?.clearArrow()
                    lastMove = null
                    return@launch
                }

                val fen = state.fen
                if (fen == lastFen && lastMove != null) {
                    val mv = lastMove!!
                    statusText = "Play ${mv.substring(0, 2)} → ${mv.substring(2, 4)} | $base"
                    return@launch
                }

                statusText = "Thinking... | $base"
                EloManager.configure(engine, targetElo)
                val move = EloManager.pickMove(engine, fen, targetElo, depth)
                if (move.length < 4) {
                    statusText = "No move | $base"
                    return@launch
                }

                val fromSq = move.substring(0, 2)
                val toSq = move.substring(2, 4)
                val fromRect = state.squareRects[fromSq]
                val toRect = state.squareRects[toSq]
                if (fromRect == null || toRect == null) {
                    statusText = "No rect for $fromSq/$toSq | $base"
                    return@launch
                }

                val fromPt = PointF(fromRect.exactCenterX(), fromRect.exactCenterY())
                val toPt = PointF(toRect.exactCenterX(), toRect.exactCenterY())
                val sqSize = fromRect.width().toFloat()
                ArrowOverlayService.instance?.setArrow(fromPt, toPt, sqSize)

                lastFen = fen
                lastMove = move
                statusText = "Play $fromSq → $toSq | $base"
            } catch (t: Throwable) {
                statusText = "Err: ${t.message}"
            } finally {
                busy.set(false)
            }
        }
    }

    private fun inferSideToMove(state: BoardState, playerWhite: Boolean): Boolean {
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
            movedWhite && !movedBlack -> false   // White just moved -> Black to move
            movedBlack && !movedWhite -> true    // Black just moved -> White to move
            else -> state.sideToMove
        }
        lastSideToMove = side
        return side
    }

    fun onFrame(context: Context, screen: android.graphics.Bitmap) {}
}
