package com.abyss.chess

import android.graphics.Bitmap
import android.graphics.Color
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side

object MoveTracker {
    private var board: Board = Board()
    private val history = mutableListOf<String>()
    private var appliedCount = 0
    private var lastError: String? = null

    @Volatile var unsynced: Boolean = false
        private set

    private val BARE_SQUARE = Regex("""^([a-h][1-8])[+#]?$""")

    @Synchronized fun reset() {
        board = Board(); history.clear(); appliedCount = 0; lastError = null; unsynced = false
    }
    @Synchronized fun getFen(): String = board.fen
    @Synchronized fun moveCount(): Int = appliedCount
    @Synchronized fun sideToMoveWhite(): Boolean = board.sideToMove == Side.WHITE
    @Synchronized fun lastError(): String? = lastError

    @Synchronized fun applyTokens(tokens: List<MoveToken>, boardBitmap: Bitmap?, whiteBottom: Boolean): Boolean {
        if (tokens.isEmpty()) return false
        val window = tokens.map { it.san }
        mergeWindow(tokens, window)
        if (appliedCount >= history.size) return false
        val bmp = boardBitmap ?: return false
        var changed = false
        var i = appliedCount
        while (i < history.size) {
            val before = board.fen
            val ok = try {
                applyOne(history[i], bmp, whiteBottom)
            } catch (e: Exception) {
                lastError = "illegal ${history[i]}: ${e.message}"; false
            }
            if (!ok) { unsynced = true; break }
            if (board.fen == before) { lastError = "no-op ${history[i]}"; unsynced = true; break }
            appliedCount++
            changed = true
            i++
        }
        if (changed) unsynced = false
        return changed
    }

    private fun mergeWindow(tokens: List<MoveToken>, window: List<String>) {
        if (window.isEmpty()) return
        if (history.isEmpty()) { history.addAll(window); lastError = null; return }
        var k = minOf(history.size, window.size)
        while (k > 0 && history.subList(history.size - k, history.size) != window.subList(0, k)) k--
        if (k == 0) {
            if (tokens.first().moveNumber == 1) {
                reset()
                history.addAll(window)
                return
            }
            unsynced = true
            lastError = "history gap: strip does not overlap"
            return
        }
        if (k == window.size) return
        history.addAll(window.subList(k, window.size))
    }

    private fun applyOne(san: String, bmp: Bitmap, whiteBottom: Boolean): Boolean {
        val bare = BARE_SQUARE.matchEntire(san)
        if (bare == null) { board.doMove(san); return true }
        val target = bare.groupValues[1]
        val candidates = board.legalMoves().filter { it.to.value().lowercase() == target }
        if (candidates.isEmpty()) { lastError = "no legal move to $target"; return false }
        if (candidates.size == 1) { board.doMove(candidates[0]); return true }

        val energies = squareEnergies(bmp)
        val scored = candidates.map { mv ->
            mv to energies[squareToBitmapIndex(mv.from, whiteBottom)]
        }.sortedBy { it.second }
        val best = scored[0]
        val second = scored[1]
        if (best.second >= second.second * 0.85f) {
            lastError = "ambiguous $target (from energy ${best.second} vs ${second.second})"
            return false
        }
        board.doMove(best.first)
        return true
    }

    @Synchronized fun isLegalUci(fen: String, uci: String): Boolean {
        if (uci.length < 4) return false
        return try {
            val b = Board(); b.loadFromFen(fen)
            val want = uci.substring(0, 4).lowercase()
            b.legalMoves().any { it.from.value().lowercase() + it.to.value().lowercase() == want }
        } catch (_: Throwable) { false }
    }

    private fun squareEnergies(bmp: Bitmap): FloatArray {
        val sq = minOf(bmp.width, bmp.height) / 8
        val out = FloatArray(64)
        if (sq <= 6) return out
        val m = (sq * 0.22f).toInt()
        for (r in 0 until 8) for (c in 0 until 8) {
            val left = c * sq
            val top = r * sq
            val x0 = left + m
            val x1 = left + sq - m - 1
            val y0 = top + m
            val y1 = top + sq - m - 1
            var sum = 0f
            var n = 0
            var y = y0
            while (y <= y1) {
                var x = x0
                while (x <= x1) {
                    val g = gray(bmp.getPixel(x, y))
                    val gx = gray(bmp.getPixel(x + 1, y))
                    val gy = gray(bmp.getPixel(x, y + 1))
                    sum += kotlin.math.abs(gx - g) + kotlin.math.abs(gy - g)
                    n++
                    x += 2
                }
                y += 2
            }
            out[r * 8 + c] = if (n > 0) sum / n else 0f
        }
        return out
    }

    private fun gray(p: Int): Float =
        Color.red(p) * 0.299f + Color.green(p) * 0.587f + Color.blue(p) * 0.114f

    private fun squareToBitmapIndex(sq: com.github.bhlangonijr.chesslib.Square, whiteBottom: Boolean): Int {
        val name = sq.value().lowercase()
        val file = name[0] - 'a'
        val rank = name[1] - '1'
        return if (whiteBottom) {
            (7 - rank) * 8 + file
        } else {
            rank * 8 + (7 - file)
        }
    }
}
