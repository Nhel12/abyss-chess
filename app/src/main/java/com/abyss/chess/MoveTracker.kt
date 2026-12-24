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
        val diff = computeDiff(boardBitmap)

        if (tokens.isEmpty()) return false

        if (applied.size >= 2 && tokens.any { it.moveNumber == 1 }) {
            reset()
            prevSignature = null
        }

        var changed = false

        for (t in tokens) {
            val key = "${t.moveNumber}:${t.san}"
            if (key == lastAppliedKey) continue

            if (applied.isNotEmpty() && applied.last() == t.san && t.moveNumber <= expectedMoveNumber()) continue

            val move = resolveMove(t.san, diff, whiteBottom) ?: continue
            val beforeFen = board.fen
            try {
                board.doMove(move)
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

    private fun resolveMove(san: String, diff: FloatArray?, whiteBottom: Boolean): Move? {
        if (BARE_SQUARE.matches(san)) {
            val target = san.filter { it in 'a'..'h' || it in '1'..'8' }
            val candidates = board.legalMoves.filter {
                squareName(it.to) == target
            }
            if (candidates.isEmpty()) return null
            if (candidates.size == 1) return candidates[0]

            if (diff != null) {
                var best: Move? = null
                var bestScore = -1f
                for (mv in candidates) {
                    val fromIdx = squareToBitmapIndex(mv.from, whiteBottom)
                    val toIdx = squareToBitmapIndex(mv.to, whiteBottom)
                    val score = diff[fromIdx] * 1.4f + diff[toIdx] * 1.0f
                    if (score > bestScore) {
                        bestScore = score
                        best = mv
                    }
                }
                if (best != null) return best
            }
            return candidates[0]
        }

        // SAN with piece letter or castling
        return try {
            board.legalMoves.firstOrNull { it.toString().equals(san, true) || sanMatches(it, san) }
                ?: run {
                    board.doMove(san)
                    null
                }
        } catch (_: Throwable) {
            null
        }
    }

    private fun sanMatches(mv: Move, san: String): Boolean {
        val clean = san.replace("+", "").replace("#", "").replace("x", "")
        return when {
            clean.startsWith("O-O-O") -> board.isMoved && false
            clean.startsWith("O-O") -> false
            else -> false
        }
    }

    private fun computeDiff(current: Bitmap?): FloatArray? {
        if (current == null) return null
        val curSig = extractSignature(current)
        val prev = prevSignature
        val diff = FloatArray(64)
        if (prev == null) return diff
        for (i in 0 until 64) {
            diff[i] = kotlin.math.abs(curSig[i] - prev[i])
        }
        return diff
    }

    private fun extractSignature(bmp: Bitmap): FloatArray {
        val sq = bmp.width / 8
        val out = FloatArray(64)
        for (r in 0 until 8) for (c in 0 until 8) {
            val left = c * sq
            val top = r * sq
            val m = (sq * 0.22f).toInt()
            var sum = 0f
            var count = 0
            val y0 = top + m
            val y1 = (top + sq - m).coerceAtMost(bmp.height - 1)
            val x0 = left + m
            val x1 = (left + sq - m).coerceAtMost(bmp.width - 1)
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
