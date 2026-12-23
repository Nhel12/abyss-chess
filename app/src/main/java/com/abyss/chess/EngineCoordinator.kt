package com.abyss.chess

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.Rect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object EngineCoordinator {

    private val engine = ChessEngine()
    private var classifier: PieceClassifier? = null
    private var started = false
    private val busy = AtomicBoolean(false)

    @Volatile var targetElo: Int = 2000
    @Volatile var depth: Int = 12
    @Volatile var thinkMs: Int = 500
    @Volatile var userIsWhite: Boolean = true
    @Volatile var autoColor: Boolean = true
    @Volatile var autoAnalysis: Boolean = true
    @Volatile var paused: Boolean = false

    private var lastPlacement: String? = null
    private var lastFen: String? = null
    private var sideToMoveWhite: Boolean = true
    @Volatile var statusText: String = "Idle"
    @Volatile var lastFenDebug: String = "no FEN yet"
    @Volatile var lastPieceCount: Int = 0

    fun ensureStarted(context: Context): Boolean {
        if (started) return true
        return try {
            classifier = classifier ?: PieceClassifier(context)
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
        statusText = "Stopped"
    }

    fun isStarted(): Boolean = started
    fun isMyTurn(): Boolean = sideToMoveWhite == userIsWhite

    fun onFrame(context: Context, screen: Bitmap) {
        if (paused) return
        if (!autoAnalysis) return
        if (!started) {
            if (!ensureStarted(context)) return
        }
        if (busy.get()) return

        val rect = BoardDetector.detect(screen)
        val board = cropBoard(screen, rect) ?: return

        busy.set(true)
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val placement = classifier!!.classifyBoard(board)
                updateTurn(placement)

                var pieceCount = 0
                for (ch in placement) if (ch.isLetter()) pieceCount++
                lastPieceCount = pieceCount

                if (autoColor) {
                    val detected = detectUserWhite(placement)
                    if (detected != null) userIsWhite = detected
                }

                val fen = FenBuilder.build(placement, sideToMoveWhite)
                lastFenDebug = fen

                if (pieceCount < 8) {
                    statusText = "Board read: $pieceCount pieces — theme mismatch?"
                    ArrowOverlayService.instance?.setStatus("No pieces read — theme mismatch?")
                    ArrowOverlayService.instance?.clearArrow()
                    return@launch
                }

                if (fen == lastFen) return@launch
                lastFen = fen

                if (!isMyTurn()) {
                    statusText = "Opponent's turn"
                    ArrowOverlayService.instance?.setStatus("Opponent's turn")
                    ArrowOverlayService.instance?.clearArrow()
                    return@launch
                }

                statusText = "Thinking..."
                ArrowOverlayService.instance?.setStatus("Thinking...")
                EloManager.configure(engine, targetElo)
                val move = pickMoveWithTime(fen)
                if (move.length < 4) {
                    statusText = "No move"
                    ArrowOverlayService.instance?.setStatus("No move")
                    return@launch
                }

                val from = move.substring(0, 2)
                val to = move.substring(2, 4)
                val flipped = !userIsWhite
                val fPt: PointF = ArrowOverlayService.squareToScreen(from, rect, flipped)
                val tPt: PointF = ArrowOverlayService.squareToScreen(to, rect, flipped)
                ArrowOverlayService.instance?.setArrow(fPt, tPt)
                val msg = "Your turn — $from → $to"
                ArrowOverlayService.instance?.setStatus(msg)
                statusText = msg
            } catch (t: Throwable) {
                statusText = "Err: ${t.message}"
            } finally {
                busy.set(false)
            }
        }
    }

    private fun pickMoveWithTime(fen: String): String {
        if (thinkMs <= 0) {
            return EloManager.pickMove(engine, fen, targetElo, depth)
        }
        return try {
            val result = EloManager.pickMove(engine, fen, targetElo, depth)
            if (result.isNotEmpty()) result else engine.getBestMove(fen, depth)
        } catch (t: Throwable) {
            ""
        }
    }

    private fun updateTurn(placement: String) {
        val prev = lastPlacement
        lastPlacement = placement
        if (prev == null) return
        val prevBoard = parseBoard(prev)
        val curBoard = parseBoard(placement)
        var whiteMoves = 0
        var blackMoves = 0
        for (i in 0 until 64) {
            val p = prevBoard[i]
            val c = curBoard[i]
            if (p != c) {
                if (p.isUpperCase()) whiteMoves++
                if (p.isLowerCase()) blackMoves++
            }
        }
        if (whiteMoves > blackMoves) {
            sideToMoveWhite = false
        } else if (blackMoves > whiteMoves) {
            sideToMoveWhite = true
        }
    }

    private fun parseBoard(placement: String): CharArray {
        val out = CharArray(64) { ' ' }
        val rows = placement.split('/')
        if (rows.size != 8) return out
        for (r in 0 until 8) {
            var c = 0
            for (ch in rows[r]) {
                if (ch.isDigit()) c += ch - '0'
                else {
                    if (c < 8) out[r * 8 + c] = ch
                    c++
                }
            }
        }
        return out
    }

    private fun detectUserWhite(placement: String): Boolean? {
        val board = parseBoard(placement)
        var whiteBottom = 0
        var blackBottom = 0
        for (r in 6..7) for (c in 0..7) {
            val ch = board[r * 8 + c]
            if (ch.isUpperCase()) whiteBottom++
            else if (ch.isLowerCase()) blackBottom++
        }
        if (whiteBottom == blackBottom) return null
        return whiteBottom > blackBottom
    }

    private fun cropBoard(screen: Bitmap, rect: Rect): Bitmap? {
        val side = minOf(rect.width(), rect.height()).coerceAtMost(minOf(screen.width, screen.height))
        if (side <= 0) return null
        val left = rect.left.coerceIn(0, screen.width - side)
        val top = rect.top.coerceIn(0, screen.height - side)
        return Bitmap.createBitmap(screen, left, top, side, side)
    }
}
