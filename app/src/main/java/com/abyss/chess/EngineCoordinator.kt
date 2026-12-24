package com.abyss.chess

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object EngineCoordinator {
    private const val TAG = "AbyssChess"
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
    private var lastFen: String? = null
    private var lastMove: String? = null
    private var lastArrowRect: Rect? = null
    private var lastFlipped: Boolean? = null
    private var lastLoggedTokens: String = ""
    @Volatile var statusText: String = "Idle"

    fun ensureStarted(context: Context): Boolean {
        if (started) return true
        return try {
            engine.start(context.applicationInfo.nativeLibraryDir)
            started = true
            statusText = "Engine ready"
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
        lastArrowRect = null
        lastFlipped = null
        lastFen = null
        lastMove = null
        autoColor = true
        MoveTracker.reset()
        statusText = "Stopped"
    }

    fun resetLearning() {
        MoveTracker.reset()
        lastFen = null
        lastMove = null
        lastArrowRect = null
        lastFlipped = null
        autoColor = true
        statusText = "Reset — start new game"
    }

    fun toggleColor() {
        userIsWhite = !userIsWhite
        autoColor = false
        statusText = "Color manual: ${if (userIsWhite) "W" else "B"}"
    }

    fun isStarted(): Boolean = started
    fun isLearned(): Boolean = true

    fun onFrame(context: Context, screen: Bitmap) {
        if (paused) return
        if (!autoAnalysis) return
        if (!started) { if (!ensureStarted(context)) return }
        if (busy.get()) return
        busy.set(true)
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val rect = BoardDetector.detect(screen)
                if (rect == null) {
                    statusText = "Searching board..."
                    ArrowOverlayService.instance?.clearArrow()
                    lastArrowRect = null
                    return@launch
                }
                val board = cropBoard(screen, rect)
                val whiteBottom = if (board != null) detectWhiteBottom(board) else null
                val flipped = whiteBottom?.let { !it } ?: !userIsWhite

                val tokens = MoveOcrReader.readMoves(screen)
                val tokenKey = tokens.joinToString(" ") { it.san }
                if (tokenKey != lastLoggedTokens) {
                    lastLoggedTokens = tokenKey
                    Log.d(TAG, "rect=$rect flipped=$flipped tokens=[${tokens.joinToString(" ") { "${it.moveNumber}:${it.san}" }}] raw=[${MoveOcrReader.lastRawText}]")
                }

                MoveTracker.applyTokens(tokens, board, whiteBottom ?: userIsWhite)
                val moves = MoveTracker.moveCount()
                val myTurn = MoveTracker.sideToMoveWhite() == userIsWhite
                val base = "moves=$moves | color=${if (userIsWhite) "W" else "B"} | turn=${if (myTurn) "YOU" else "OPP"}"

                if (MoveTracker.unsynced) {
                    statusText = "UNSYNCED: ${MoveTracker.lastError() ?: "history"} | $base"
                    ArrowOverlayService.instance?.clearArrow()
                    lastArrowRect = null
                    return@launch
                }

                val fen = MoveTracker.getFen()
                val fenChanged = fen != lastFen
                if (fenChanged) {
                    lastFen = fen
                    lastMove = null
                }
                if (!myTurn) {
                    statusText = "Opponent's turn | $base"
                    ArrowOverlayService.instance?.clearArrow()
                    lastArrowRect = null
                    lastMove = null
                    return@launch
                }
                if (fenChanged || lastMove == null) {
                    statusText = "Thinking... | $base"
                    EloManager.configure(engine, targetElo)
                    val move = pickMoveWithTime(fen)
                    if (MoveTracker.getFen() != fen) return@launch
                    if (move.length < 4 || !MoveTracker.isLegalUci(fen, move)) {
                        statusText = "Rejected engine move '${move.ifEmpty { "none" }}' | $base"
                        Log.w(TAG, "illegal engine move '$move' for fen=$fen")
                        return@launch
                    }
                    lastMove = move
                }
                val move = lastMove ?: return@launch
                val rectChanged = lastArrowRect != rect
                val flipChanged = lastFlipped != flipped
                if (fenChanged || rectChanged || flipChanged) {
                    val from = move.substring(0, 2)
                    val to = move.substring(2, 4)
                    val fPt: PointF = ArrowOverlayService.squareToScreen(from, rect, flipped)
                    val tPt: PointF = ArrowOverlayService.squareToScreen(to, rect, flipped)
                    val sqSize = rect.width() / 8f
                    ArrowOverlayService.instance?.setArrow(fPt, tPt, sqSize)
                    lastArrowRect = Rect(rect)
                    lastFlipped = flipped
                }
                statusText = "Play ${move.substring(0, 2)} → ${move.substring(2, 4)} | $base"
            } catch (t: Throwable) {
                statusText = "Err: ${t.message}"
            } finally {
                busy.set(false)
            }
        }
    }

    private fun pickMoveWithTime(fen: String): String {
        if (thinkMs <= 0) return EloManager.pickMove(engine, fen, targetElo, depth)
        return try {
            val result = EloManager.pickMove(engine, fen, targetElo, depth)
            if (result.isNotEmpty()) result else engine.getBestMove(fen, depth)
        } catch (_: Throwable) { "" }
    }

    private fun detectWhiteBottom(board: Bitmap): Boolean? {
        val sq = board.width / 8
        if (sq <= 0) return null
        fun rowLum(rowRange: IntRange): Float {
            var sum = 0f
            var count = 0
            for (r in rowRange) {
                for (c in 0 until 8) {
                    val cx = c * sq + sq / 2
                    val cy = r * sq + sq / 2
                    val x0 = (cx - sq / 3).coerceAtLeast(0)
                    val x1 = (cx + sq / 3).coerceAtMost(board.width - 1)
                    val y0 = (cy - sq / 3).coerceAtLeast(0)
                    val y1 = (cy + sq / 3).coerceAtMost(board.height - 1)
                    for (y in y0..y1 step 2) for (x in x0..x1 step 2) {
                        val p = board.getPixel(x, y)
                        sum += Color.red(p) * 0.299f + Color.green(p) * 0.587f + Color.blue(p) * 0.114f
                        count++
                    }
                }
            }
            return if (count == 0) 0f else sum / count
        }
        val top = rowLum(0..1)
        val bottom = rowLum(6..7)
        if (kotlin.math.abs(top - bottom) < 8f) return null
        return bottom > top
    }

    private fun cropBoard(screen: Bitmap, rect: Rect): Bitmap? {
        val side = minOf(rect.width(), rect.height()).coerceAtMost(minOf(screen.width, screen.height))
        if (side <= 0) return null
        val left = rect.left.coerceIn(0, screen.width - side)
        val top = rect.top.coerceIn(0, screen.height - side)
        return Bitmap.createBitmap(screen, left, top, side, side)
    }
}
