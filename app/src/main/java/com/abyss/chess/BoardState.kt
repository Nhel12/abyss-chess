package com.abyss.chess

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

data class BoardState(
    val placement: Map<String, Char>,
    val sideToMove: Boolean,
    val playerIsWhite: Boolean,
    val squareRects: Map<String, Rect>,
    val fen: String,
    val signature: String
) {
    companion object {
        private val PIECE_RE = Regex(
            """^(White|Black)\s+(Pawn|Knight|Bishop|Rook|Queen|King)\s+on\s+([a-h][1-8])$""",
            RegexOption.IGNORE_CASE
        )
        private val EMPTY_RE = Regex("""^([a-h][1-8]),\s*empty$""", RegexOption.IGNORE_CASE)
        private val TO_MOVE_RE = Regex("""(White|Black)\s+to move""", RegexOption.IGNORE_CASE)

        fun fromAccessibility(root: AccessibilityNodeInfo?): BoardState? {
            if (root == null) return null
            val pieces = mutableMapOf<String, Char>()
            val rects = mutableMapOf<String, Rect>()
            var sideToMoveLabel: Boolean? = null
            val signatures = mutableListOf<String>()
            val diagLabels = mutableListOf<String>()

            fun walk(node: AccessibilityNodeInfo?) {
                if (node == null) return
                val labels = listOfNotNull(
                    node.contentDescription?.toString(),
                    node.text?.toString()
                ).map { it.trim() }

                for (label in labels) {
                    if (label.isNotEmpty()) diagLabels.add(label)

                    PIECE_RE.matchEntire(label)?.let { m ->
                        val color = if (m.groupValues[1].equals("White", true)) 'W' else 'B'
                        val piece = m.groupValues[2].lowercase()
                        val sq = m.groupValues[3].lowercase()
                        val ch = when (piece) {
                            "pawn" -> 'p'; "knight" -> 'n'; "bishop" -> 'b'
                            "rook" -> 'r'; "queen" -> 'q'; "king" -> 'k'
                            else -> '?'
                        }
                        val finalChar = if (color == 'W') ch.uppercaseChar() else ch
                        pieces[sq] = finalChar
                        signatures.add("$sq$finalChar")
                        val r = Rect()
                        node.getBoundsInScreen(r)
                        if (r.width() > 0 && r.height() > 0) {
                            val existing = rects[sq]
                            if (existing == null || r.width() * r.height() > existing.width() * existing.height()) {
                                rects[sq] = r
                            }
                        }
                    }

                    EMPTY_RE.matchEntire(label)?.let { m ->
                        val sq = m.groupValues[1].lowercase()
                        signatures.add("$sq.")
                        if (!rects.containsKey(sq)) {
                            val r = Rect()
                            node.getBoundsInScreen(r)
                            if (r.width() > 0 && r.height() > 0) rects[sq] = r
                        }
                    }

                    TO_MOVE_RE.find(label)?.let { m ->
                        sideToMoveLabel = m.groupValues[1].equals("White", true)
                    }
                }
                for (i in 0 until node.childCount) walk(node.getChild(i))
            }

            walk(root)

            if (pieces.isEmpty() && rects.isEmpty()) {
                val diag = "pieces=0 rects=0 labels=${diagLabels.size} sample=${diagLabels.take(6).joinToString(" | ")}"
                return BoardState(emptyMap(), true, true, emptyMap(), "", "diag|$diag")
            }
            if (rects.size < 16) {
                val diag = "pieces=${pieces.size} rects=${rects.size} labels=${diagLabels.size} sample=${diagLabels.take(6).joinToString(" | ")}"
                return BoardState(pieces, true, true, rects, "", "diag|$diag")
            }

            // Player color = color of pieces at the bottom of the board.
            val pieceRects = pieces.keys.mapNotNull { sq -> rects[sq]?.let { sq to it.centerY() } }
            val playerIsWhite: Boolean = if (pieceRects.size >= 4) {
                val sorted = pieceRects.sortedByDescending { it.second }
                val bottomSquares = sorted.take(16).map { it.first }
                var whiteCnt = 0
                var blackCnt = 0
                for (sq in bottomSquares) {
                    val p = pieces[sq] ?: continue
                    if (p.isUpperCase()) whiteCnt++ else blackCnt++
                }
                whiteCnt >= blackCnt
            } else {
                val a1 = rects["a1"]; val a8 = rects["a8"]
                if (a1 != null && a8 != null) a1.centerY() > a8.centerY() else true
            }

            // If tree gives "Black to move", use it. If not, default to player's turn
            // (EngineCoordinator corrects it via board diff on next state).
            val stm = sideToMoveLabel ?: playerIsWhite
            val fen = buildFen(pieces, stm)
            val sig = (if (stm) "w" else "b") + "|" + signatures.sorted().joinToString(",")
            return BoardState(pieces, stm, playerIsWhite, rects, fen, sig)
        }

        private fun buildFen(pieces: Map<String, Char>, whiteToMove: Boolean): String {
            val sb = StringBuilder()
            for (rank in 8 downTo 1) {
                var empty = 0
                for (file in 'a'..'h') {
                    val sq = "$file$rank"
                    val p = pieces[sq]
                    if (p == null) empty++ else {
                        if (empty > 0) { sb.append(empty); empty = 0 }
                        sb.append(p)
                    }
                }
                if (empty > 0) sb.append(empty)
                if (rank > 1) sb.append('/')
            }
            sb.append(if (whiteToMove) " w " else " b ")
            sb.append("- - 0 1")
            return sb.toString()
        }
    }
}
