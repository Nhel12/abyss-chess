package com.abyss.chess

import android.graphics.Bitmap
import android.graphics.Color
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.move.Move

object MoveTracker {

    private var board: Board = Board()
    private val applied = mutableListOf<String>()
    private var lastAppliedKey: String? = null
    private var lastError: String? = null
    private var prevSignature: FloatArray? = null

    private val BARE_SQUARE = Regex("""^[a-h][1-8][+#]?$""")

    @Synchronized
    fun reset() {
        board = Board()
        applied.clear()
        lastAppliedKey = null
        lastError = null
        prevSignature = null
    }

    @Synchronized
    fun getFen(): String = board.fen

    @Synchronized
    fun moveCount(): Int = applied.size

    @Synchronized
    fun sideToMoveWhite(): Boolean = board.sideToMove == Side.WHITE

    @Synchronized
    fun lastError(): String? = lastError

    @Synchronized
    fun applyTokens(tokens: List<MoveToken>, boardBitmap: Bitmap?, whiteBottom: Boolean): Boolean {
        if (tokens.isEmpty()) return false

        if (applied.size >= 2 && tokens.any { it.moveNumber == 1 }) {
            reset()
        }

        val diff = computeDiff(boardBitmap)

        var changed = false

        for (t in tokens) {
            val key = "${t.moveNumber}:${t.san}"
            if (key == lastAppliedKey) continue
            if (applied.isNotEmpty() && applied.last() == t.san && t.moveNumber <= expectedMoveNumber()) continue

            val beforeFen = board.fen
            try {
                if (BARE_SQUARE.matches(t.san)) {
                    val target = t.san.filter { it in 'a'..'h' || it in '1'..'8' }
                    val candidates = board.legalMoves().filter { squareName(it.to) == target }

                    val chosen: Move? = when {
                        candidates.isEmpty() -> null
                        candidates.size == 1 -> candidates[0]
                        diff != null -> {
                            var best: Move? = null
                            var bestScore = -1f
                            for (mv in candidates) {
                                val fromIdx = squareToBitmapIndex(mv.from, whiteBottom)
                                val toIdx = squareToBitmapIndex(mv.to, whiteBottom)
                                val score = diff[fromIdx] * 1.5f + diff[toIdx] * 1.0f
                                if (score > bestScore) {
                                    bestScore = score
                                    best = mv
                                }
                            }
                            best
                        }
                        else -> candidates[0]
                    }

                    if (chosen != null) board.doMove(chosen)
                } else {
                    board.doMove(t.san)
                }
            } catch (e: Exception) {
                lastError = "illegal ${t.san}: ${e.message}"
                continue
            }

            if (board.fen != beforeFen) {
                applied.add(t.san)
                lastAppliedKey = key
                lastError = null
                changed = true
            }
        }

        if (boardBitmap != null) {
            prevSignature = extractSignature(boardBitmap)
        }

        return changed
    }

    private fun expectedMoveNumber(): Int = applied.size / 2 + 1

    private fun computeDiff(current: Bitmap?): FloatArray? {
        if (current == null) return null
        val cur = extractSignature(current)
        val prev = prevSignature
        val diff = FloatArray(64)
        if (prev == null) return diff
        for (i in 0 until 64) {
            diff[i] = kotlin.math.abs(cur[i] - prev[i])
        }
        return diff
    }

    private fun extractSignature(bmp: Bitmap): FloatArray {
        val sq = bmp.width / 8
        if (sq <= 0) return FloatArray(64)
        val out = FloatArray(64)
        for (r in 0 until 8) for (c in 0 until 8) {
            val left = c * sq
            val top = r * sq
            val m = (sq * 0.22f).toInt()
            val x0 = left + m
            val x1 = (left + sq - m).coerceAtMost(bmp.width - 1)
            val y0 = top + m
            val y1 = (top + sq - m).coerceAtMost(bmp.height - 1)
            var sum = 0f
            var count = 0
            var y = y0
            while (y <= y1) {
                var x = x0
                while (x <= x1) {
                    val p = bmp.getPixel(x, y)
                    sum += Color.red(p) * 0.299f + Color.green(p) * 0.587f + Color.blue(p) * 0.114f
                    count++
                    x += 2
                }
                y += 2
            }
            out[r * 8 + c] = if (count > 0) sum / count else 0f
        }
        return out
    }

    private fun squareName(sq: Square): String = sq.value().lowercase()

    private fun squareToBitmapIndex(sq: Square, whiteBottom: Boolean): Int {
        val name = sq.value().lowercase()
        val file = name[0] - 'a'
        val rank = name[1] - '1'
        return if (whiteBottom) {
            val row = 7 - rank
            val col = file
            row * 8 + col
        } else {
            val row = rank
            val col = 7 - file
            row * 8 + col
        }
    }
}
