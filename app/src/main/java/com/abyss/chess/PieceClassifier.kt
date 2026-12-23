package com.abyss.chess

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlin.math.sqrt

class PieceClassifier(context: Context) {

    private val templates: List<Template> = loadTemplates(context)

    companion object {
        private const val SIZE = 32
        private const val MATCH_THRESHOLD = 0.55f
    }

    private data class Template(val name: String, val sig: FloatArray)

    private fun loadTemplates(ctx: Context): List<Template> {
        val names = listOf(
            "white_pawn", "white_knight", "white_bishop",
            "white_rook", "white_queen", "white_king",
            "black_pawn", "black_knight", "black_bishop",
            "black_rook", "black_queen", "black_king"
        )
        val out = mutableListOf<Template>()
        for (n in names) {
            try {
                ctx.assets.open("pieces/$n.png").use { stream ->
                    val bmp = BitmapFactory.decodeStream(stream)
                    out.add(Template(n, silhouetteSignature(bmp)))
                }
            } catch (_: Exception) {
            }
        }
        return out
    }

    fun classifyBoard(boardBitmap: Bitmap): String {
        val sqSize = boardBitmap.width / 8
        val rows = Array(8) { CharArray(8) { ' ' } }

        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val left = col * sqSize
                val top = row * sqSize
                val square = Bitmap.createBitmap(boardBitmap, left, top, sqSize, sqSize)
                rows[row][col] = classifySquare(square)
            }
        }
        return buildFenFromRows(rows)
    }

    private fun classifySquare(square: Bitmap): Char {
        val scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        val sig = silhouetteSignature(scaled)

        var nonZero = 0
        for (v in sig) if (v > 0.15f) nonZero++
        if (nonZero < 40) return ' '

        var bestScore = -1f
        var bestName = ""

        for (t in templates) {
            val score = ncc(sig, t.sig)
            if (score > bestScore) {
                bestScore = score
                bestName = t.name
            }
        }

        if (bestScore < MATCH_THRESHOLD) return ' '
        return nameToFen(bestName)
    }

    private fun nameToFen(name: String): Char {
        val white = name.startsWith("white")
        val piece = name.substringAfter("_")
        val ch = when (piece) {
            "pawn" -> 'p'; "knight" -> 'n'; "bishop" -> 'b'
            "rook" -> 'r'; "queen" -> 'q'; "king" -> 'k'
            else -> return ' '
        }
        return if (white) ch.uppercaseChar() else ch
    }

    private fun buildFenFromRows(rows: Array<CharArray>): String {
        val sb = StringBuilder()
        for (r in 0 until 8) {
            var empty = 0
            for (c in 0 until 8) {
                val ch = rows[r][c]
                if (ch == ' ') empty++
                else { if (empty > 0) { sb.append(empty); empty = 0 }; sb.append(ch) }
            }
            if (empty > 0) sb.append(empty)
            if (r < 7) sb.append('/')
        }
        return sb.toString()
    }

    /**
     * Alpha-aware silhouette: pixels with alpha < 40 are treated as background (0),
     * otherwise luminance normalized. This handles transparent PNG templates.
     */
    private fun silhouetteSignature(src: Bitmap): FloatArray {
        val gray = FloatArray(SIZE * SIZE)
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val sx = (x.toFloat() * src.width / SIZE).toInt().coerceIn(0, src.width - 1)
            val sy = (y.toFloat() * src.height / SIZE).toInt().coerceIn(0, src.height - 1)
            val c = src.getPixel(sx, sy)
            val a = Color.alpha(c)
            if (a < 40) {
                gray[y * SIZE + x] = 0f
            } else {
                val lum = Color.red(c) * 0.299f + Color.green(c) * 0.587f + Color.blue(c) * 0.114f
                gray[y * SIZE + x] = lum / 255f * (a / 255f)
            }
        }

        val edge = FloatArray(SIZE * SIZE)
        for (y in 1 until SIZE - 1) for (x in 1 until SIZE - 1) {
            val gx = gray[(y-1)*SIZE+(x-1)]*-1 + gray[(y-1)*SIZE+(x+1)]*1 +
                     gray[(y)*SIZE+(x-1)]*-2 + gray[(y)*SIZE+(x+1)]*2 +
                     gray[(y+1)*SIZE+(x-1)]*-1 + gray[(y+1)*SIZE+(x+1)]*1
            val gy = gray[(y-1)*SIZE+(x-1)]*-1 + gray[(y-1)*SIZE+(x)]*-2 + gray[(y-1)*SIZE+(x+1)]*-1 +
                     gray[(y+1)*SIZE+(x-1)]*1  + gray[(y+1)*SIZE+(x)]*2  + gray[(y+1)*SIZE+(x+1)]*1
            edge[y * SIZE + x] = sqrt(gx*gx + gy*gy)
        }

        var max = 0f
        for (v in edge) if (v > max) max = v
        if (max > 0f) for (i in edge.indices) edge[i] = edge[i] / max
        return edge
    }

    private fun ncc(a: FloatArray, b: FloatArray): Float {
        var meanA = 0f; var meanB = 0f
        for (i in a.indices) { meanA += a[i]; meanB += b[i] }
        meanA /= a.size; meanB /= b.size
        var num = 0f; var da = 0f; var db = 0f
        for (i in a.indices) {
            val xa = a[i] - meanA; val xb = b[i] - meanB
            num += xa * xb; da += xa * xa; db += xb * xb
        }
        val denom = sqrt(da * db)
        return if (denom == 0f) 0f else num / denom
    }
}
