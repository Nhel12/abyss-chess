package com.abyss.chess

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

data class BoardState(
    val placement: Map<String, Char>,
    val sideToMove: Boolean,
    val turnKnown: Boolean,
    val playerIsWhite: Boolean,
    val orientationKnown: Boolean,
    val squareRects: Map<String, Rect>,
    val fen: String,
    val signature: String
) {
    companion object {
        private const val MAX_NODES = 600
        private const val MAX_DEPTH = 20
        private const val MAX_WALK_MS = 300L
        private const val MAX_LABEL = 120

        private val PIECE_RE = Regex(
            """^(White|Black)\s+(Pawn|Knight|Bishop|Rook|Queen|King)\s+on\s+([a-h][1-8])$""",
            RegexOption.IGNORE_CASE
        )
        private val EMPTY_RE = Regex("""^([a-h][1-8]),\s*empty$""", RegexOption.IGNORE_CASE)
        private val TO_MOVE_RE = Regex("""(White|Black)(?:'s)?\s+(?:to move|turn)""", RegexOption.IGNORE_CASE)

        fun fenFor(
            placement: Map<String, Char>,
            whiteToMove: Boolean,
            prevPlacement: Map<String, Char>? = null
        ): String = buildFen(placement, whiteToMove, prevPlacement)

        fun fromAccessibility(root: AccessibilityNodeInfo?): BoardState? {
            if (root == null) return null
            val start = System.currentTimeMillis()
            val pieces = mutableMapOf<String, Char>()
            val rects = mutableMapOf<String, Rect>()
            var sideToMove: Boolean? = null
            val diagLabels = mutableListOf<String>()
            var visited = 0

            val stack = ArrayList<Pair<AccessibilityNodeInfo, Int>>(128)
            stack.add(root to 0)

            while (stack.isNotEmpty()) {
                if (System.currentTimeMillis() - start > MAX_WALK_MS) break
                if (visited >= MAX_NODES) break
                val (node, depth) = stack.removeAt(stack.size - 1)
                visited++

                val cd = node.contentDescription?.toString()?.trim()
                val tx = node.text?.toString()?.trim()
                var label: String? = null
                if (!cd.isNullOrEmpty()) label = cd
                if (!tx.isNullOrEmpty() && tx != cd) label = if (label == null) tx else "$label $tx"

                if (label != null && label.length <= MAX_LABEL) {
                    if (diagLabels.size < 8) diagLabels.add(label)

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
                        if (!rects.containsKey(sq)) {
                            val r = Rect()
                            node.getBoundsInScreen(r)
                            if (r.width() > 0 && r.height() > 0) rects[sq] = r
                        }
                    }

                    TO_MOVE_RE.find(label)?.let { m ->
                        sideToMove = m.groupValues[1].equals("White", true)
                    }
                }

                if (depth < MAX_DEPTH) {
                    val count = node.childCount
                    for (i in count - 1 downTo 0) {
                        val child = try { node.getChild(i) } catch (_: Throwable) { null }
                        if (child != null) stack.add(child to depth + 1)
                        if (stack.size + visited >= MAX_NODES) break
                    }
                }
            }

            if (pieces.isEmpty() && rects.isEmpty()) {
                val diag = "pieces=0 rects=0 nodes=$visited sample=${diagLabels.take(5).joinToString(" | ")}"
                return BoardState(emptyMap(), true, false, true, false, emptyMap(), "", "diag|$diag")
            }

            val whiteKing = pieces.values.count { it == 'K' }
            val blackKing = pieces.values.count { it == 'k' }
            val whitePawns = pieces.values.count { it == 'P' }
            val blackPawns = pieces.values.count { it == 'p' }
            if (pieces.size > 32 || whiteKing != 1 || blackKing != 1 ||
                whitePawns > 8 || blackPawns > 8
            ) {
                val diag = "illegal pieces=${pieces.size} wk=$whiteKing bk=$blackKing " +
                        "wp=$whitePawns bp=$blackPawns nodes=$visited"
                return BoardState(pieces, true, false, true, false, rects, "", "diag|$diag")
            }

            if (rects.size < 16) {
                val diag = "pieces=${pieces.size} rects=${rects.size} nodes=$visited sample=${diagLabels.take(5).joinToString(" | ")}"
                return BoardState(pieces, true, false, true, false, rects, "", "diag|$diag")
            }

            var whiteYSum = 0f
            var whiteCnt = 0
            var blackYSum = 0f
            var blackCnt = 0
            for ((sq, p) in pieces) {
                val r = rects[sq] ?: continue
                val cy = r.exactCenterY()
                if (p.isUpperCase()) {
                    whiteYSum += cy
                    whiteCnt++
                } else {
                    blackYSum += cy
                    blackCnt++
                }
            }

            val a1 = rects["a1"]
            val a8 = rects["a8"]
            val orientationKnown = a1 != null && a8 != null
            val orientationWhiteBottom: Boolean? =
                if (orientationKnown) a1!!.centerY() > a8!!.centerY() else null

            val playerIsWhite: Boolean = orientationWhiteBottom ?: if (whiteCnt >= 4 && blackCnt >= 4) {
                (whiteYSum / whiteCnt) > (blackYSum / blackCnt)
            } else {
                true
            }

            val turnKnown = sideToMove != null
            val stm = sideToMove ?: playerIsWhite
            val fen = buildFen(pieces, stm, null)
            val stmTag = if (turnKnown) (if (stm) "w" else "b") else "?"
            val sig = stmTag + "|" +
                pieces.entries.sortedBy { it.key }.joinToString(",") { "${it.key}${it.value}" }
            return BoardState(pieces, stm, turnKnown, playerIsWhite, orientationKnown, rects, fen, sig)
        }

        private fun castlingRights(pieces: Map<String, Char>): String {
            val sb = StringBuilder()
            if (pieces["e1"] == 'K') {
                if (pieces["h1"] == 'R') sb.append('K')
                if (pieces["a1"] == 'R') sb.append('Q')
            }
            if (pieces["e8"] == 'k') {
                if (pieces["h8"] == 'r') sb.append('k')
                if (pieces["a8"] == 'r') sb.append('q')
            }
            return if (sb.isEmpty()) "-" else sb.toString()
        }

        private fun enPassantSquare(
            pieces: Map<String, Char>,
            prev: Map<String, Char>?,
            whiteToMove: Boolean
        ): String {
            if (prev == null) return "-"
            if (whiteToMove) {
                for (f in 'a'..'h') {
                    val from = "$f" + "7"
                    val to = "$f" + "5"
                    if (prev[from] == 'p' && pieces[to] == 'p' && pieces[from] == null) {
                        return "$f" + "6"
                    }
                }
            } else {
                for (f in 'a'..'h') {
                    val from = "$f" + "2"
                    val to = "$f" + "4"
                    if (prev[from] == 'P' && pieces[to] == 'P' && pieces[from] == null) {
                        return "$f" + "3"
                    }
                }
            }
            return "-"
        }

        private fun buildFen(
            pieces: Map<String, Char>,
            whiteToMove: Boolean,
            prev: Map<String, Char>?
        ): String {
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
            sb.append(castlingRights(pieces))
            sb.append(' ')
            sb.append(enPassantSquare(pieces, prev, whiteToMove))
            sb.append(" 0 1")
            return sb.toString()
        }
    }
}
