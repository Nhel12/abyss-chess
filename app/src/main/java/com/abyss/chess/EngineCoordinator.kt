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

    private var lastFen: String? = null
    private var lastMove: String? = null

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
        if (!started) ensureStarted(context)
        if (!started) return
        if (busy.get()) return
        val rect = BoardCalibration.load(context) ?: return
        val board = cropBoard(screen, rect) ?: return

        busy.set(true)
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val placement = classifier!!.classifyBoard(board)
                val fen = FenBuilder.build(placement, userIsWhite)
                if (fen == lastFen) return@launch
                lastFen = fen

                EloManager.configure(engine, targetElo)
                val move = EloManager.pickMove(engine, fen, targetElo, searchDepth)
                if (move.length < 4) return@launch
                lastMove = move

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

    private fun cropBoard(screen: Bitmap, rect: Rect): Bitmap? {
        val w = rect.width()
        val h = rect.height()
        if (w <= 0 || h <= 0) return null
        val side = minOf(w, h)
        val left = rect.left.coerceAtLeast(0)
        val top = rect.top.coerceAtLeast(0)
        if (left + side > screen.width || top + side > screen.height) return null
        return Bitmap.createBitmap(screen, left, top, side, side)
    }
}