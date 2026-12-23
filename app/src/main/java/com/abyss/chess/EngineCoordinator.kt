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
    @Volatile var userIsWhite: Boolean = true
    @Volatile var searchDepth: Int = 12
    @Volatile var paused: Boolean = false

    private var lastFen: String? = null

    fun ensureStarted(context: Context): Boolean {
        if (started) return true
        return try {
            classifier = classifier ?: PieceClassifier(context)
            engine.start(context.applicationInfo.nativeLibraryDir)
            started = true
            true
        } catch (t: Throwable) {
            started = false
            false
        }
    }

    fun stop() {
        engine.stop()
        started = false
    }

    fun onFrame(context: Context, screen: Bitmap) {
        if (paused) return
        if (!started) ensureStarted(context)
        if (!started) return
        if (busy.get()) return

        val rect = BoardDetector.detect(screen)
        val board = cropBoard(screen, rect) ?: return

        busy.set(true)
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val placement = classifier!!.classifyBoard(board)
                val detected = detectUserWhite(placement)
                if (detected != null) userIsWhite = detected

                val fen = FenBuilder.build(placement, userIsWhite)
                if (fen == lastFen) return@launch
                lastFen = fen

                EloManager.configure(engine, targetElo)
                val move = EloManager.pickMove(engine, fen, targetElo, searchDepth)
                if (move.length < 4) return@launch

                val from = move.substring(0, 2)
                val to = move.substring(2, 4)
                val flipped = !userIsWhite
                val fPt: PointF = ArrowOverlayService.squareToScreen(from, rect, flipped)
                val tPt: PointF = ArrowOverlayService.squareToScreen(to, rect, flipped)
                ArrowOverlayService.instance?.setArrow(fPt, tPt)
            } catch (_: Exception) {
            } finally {
                busy.set(false)
            }
        }
    }

    private fun detectUserWhite(placement: String): Boolean? {
        val rows = placement.split('/')
        if (rows.size != 8) return null
        val board = Array(8) { CharArray(8) { ' ' } }
        for (r in 0 until 8) {
            var c = 0
            for (ch in rows[r]) {
                if (ch.isDigit()) c += ch - '0'
                else {
                    if (c < 8) board[r][c] = ch
                    c++
                }
            }
        }
        var whiteBottom = 0
        var blackBottom = 0
        for (r in 6..7) for (c in 0..7) {
            val ch = board[r][c]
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
