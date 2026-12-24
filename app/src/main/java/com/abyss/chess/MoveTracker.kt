package com.abyss.chess

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side

object MoveTracker {

    private var board: Board = Board()
    private val applied = mutableListOf<String>()
    private var lastAppliedKey: String? = null
    private var lastError: String? = null

    @Synchronized
    fun reset() {
        board = Board()
        applied.clear()
        lastAppliedKey = null
        lastError = null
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
    fun appliedMoves(): List<String> = applied.toList()

    @Synchronized
    fun applyTokens(tokens: List<MoveToken>): Boolean {
        if (tokens.isEmpty()) return false

        // New game detected: move 1 appears again after we already tracked moves
        if (applied.size >= 2 && tokens.any { it.moveNumber == 1 }) {
            reset()
        }

        var changed = false
        for (t in tokens) {
            val key = "${t.moveNumber}:${t.san}"

            // Skip the exact same move token that OCR keeps seeing on the latest-move box
            if (key == lastAppliedKey) continue

            // Skip if same SAN was just applied as the last tracked move
            if (applied.isNotEmpty() && applied.last() == t.san && t.moveNumber <= expectedMoveNumber()) continue

            val beforeFen = board.fen
            try {
                // chesslib rejects illegal moves for the current side to move
                board.doMove(t.san)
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
        return changed
    }

    private fun expectedMoveNumber(): Int = applied.size / 2 + 1
}
