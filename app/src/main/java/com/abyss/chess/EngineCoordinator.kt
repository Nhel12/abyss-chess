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
    @Volatile var captureActive: Boolean = false

    private var lastPlacement: String? = null
    private var lastFen: String? = null
    private var sideToMoveWhite: Boolean = true
    private var cachedRect: Rect? = null

    @Volatile var statusText: String = "Idle"

    fun ensureStarted(context: Context): Boolean {
        if (started) return true
        return try {
            val cls = classifier ?: PieceClassifier(context)
            classifier = cls
            cls.loadCalibration(context)
            engine.start(context.applicationInfo.nativeLibraryDir)
            started = true
            statusText = "Engine ready | calibrated=${cls.isLearned()}"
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
        cachedRect = null
        classifier?.reset()
        statusText = "Stopped"
    }

    fun resetLearning() {
        classifier?.reset()
        lastFen = null
        lastPlacement = null
        cachedRect = null
    }

    fun isStarted(): Boolean = started
    fun isMyTurn(): Boolean = sideToMoveWhite == userIsWhite
    fun isLearned(): Boolean = classifier?.isLearned() == true

    fun onFrame(context: Context, screen: Bitmap) {
        if (paused) return
        if (!autoAnalysis) return
        if (!started) {
            if (!ensureStarted(context)) return
        }
        if (busy.get()) return

        val rect = cachedRect ?: BoardDetector.detect(screen).also { cachedRect = it }
        val board = cropBoard(screen, rect) ?: return

        busy.set(true)
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val cls = classifier ?: return@launch

                if (!cls.isLearned()) {
                    val ok = cls.loadCalibration(context)
                    if (!ok) {
                        statusText = "Calibration image missing — upload calibration_board.png"
                        ArrowOverlayService.instance?.clearArrow()
                        return@launch
                    }
                }

                val raw = cls.classifyBoard(board)

                var pieceCount = 0
                for (ch in raw) if (ch.isLetter()) pieceCount++

                if (pieceCount < 20) {
                    cachedRect = null
                    val colorStr = if (userIsWhite) "W" else "B"
                    statusText = "Read $pieceCount pieces — collapse panel, check board | color=$colorStr"
                    ArrowOverlayService.instance?.clearArrow()
                    return@launch
                }

                updateTurn(raw)

                if (autoColor) {
                    val detected = detectUserWhite(raw)
                    if (detected != null) userIsWhite = detected
                }

                val base = "pieces=$pieceCount | color=${if (userIsWhite) "W" else "B"} | turn=${if (isMyTurn()) "YOU" else "OPP"}"

                val placement = if (userIsWhite) raw else rotate180(raw)
                val fen = FenBuilder.build(placement, sideToMoveWhite)

                if (fen == lastFen) {
                    statusText = "Waiting | $base"
                    return@launch
                }
                lastFen = fen

                if (!isMyTurn()) {
                    statusText = "Opponent's turn | $base"
                    ArrowOverlayService.instance?.clearArrow()
                    return@launch
                }

                statusText = "Thinking... | $base"
                EloManager.configure(engine, targetElo)
                val move = pickMoveWithTime(fen)
                if (move.length < 4) {
                    statusText = "No move | $base"
                    return@launch
                }

                val from = move.substring(0, 2)
                val to = move.substring(2, 4)
                val flipped = !userIsWhite
                val fPt: PointF = ArrowOverlayService.squareToScreen(from, rect, flipped)
                val tPt: PointF = ArrowOverlayService.squareToScreen(to, rect, flipped)
                ArrowOverlayService.instance?.setArrow(fPt, tPt)

                statusText = "Your turn — $from → $to | $base"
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
        } catch (_: Throwable) {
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
        if (whiteMoves > blackMoves) sideToMoveWhite = false
        else if (blackMoves > whiteMoves) sideToMoveWhite = true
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

    private fun rotate180(placement: String): String {
        val rows = placement.split('/')
        if (rows.size != 8) return placement

        val grid = Array(8) { CharArray(8) { ' ' } }
        for (r in 0 until 8) {
            var c = 0
            for (ch in rows[r]) {
                if (ch.isDigit()) c += ch - '0'
                else {
                    if (c < 8) grid[r][c] = ch
                    c++
                }
            }
        }

        val sb = StringBuilder()
        for (r in 7 downTo 0) {
            var empty = 0
            for (c in 7 downTo 0) {
                val ch = grid[r][c]
                if (ch == ' ') empty++
                else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(ch)
                }
            }
            if (empty > 0) sb.append(empty)
            if (r > 0) sb.append('/')
        }
        return sb.toString()
    }

    private fun cropBoard(screen: Bitmap, rect: Rect): Bitmap? {
        val side = minOf(rect.width(), rect.height()).coerceAtMost(minOf(screen.width, screen.height))
        if (side <= 0) return null
        val left = rect.left.coerceIn(0, screen.width - side)
        val top = rect.top.coerceIn(0, screen.height - side)
        return Bitmap.createBitmap(screen, left, top, side, side)
    }
}
