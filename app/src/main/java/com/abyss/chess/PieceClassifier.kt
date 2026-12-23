package com.abyss.chess

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlin.math.sqrt

class PieceClassifier(context: Context) {

    private val assetTemplates: List<Template> = loadAssetTemplates(context)
    private val learnedTemplates = mutableMapOf<String, FloatArray>()
    private var occupancyThreshold = 0.06f
    private var learnedReady = false
    private var learnedWhiteBottom = true

    companion object {
        private const val SIZE = 32
        private const val ASSET_THRESHOLD = 0.55f
        private const val LEARNED_THRESHOLD = 0.30f
    }

    private data class Template(val name: String, val sig: FloatArray)
    private data class CellData(val sig: FloatArray, val energy: Float, val lum: Float)

    fun isLearned(): Boolean = learnedReady
    fun learnedWhiteBottom(): Boolean = learnedWhiteBottom

    private fun loadAssetTemplates(ctx: Context): List<Template> {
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
                    out.add(Template(n, analyzeCell(bmp).sig))
                }
            } catch (_: Exception) {
            }
        }
        return out
    }

    fun learnFromBoard(board: Bitmap): Boolean {
        if (learnedReady) return true
        if (board.width < 64 || board.height < 64) return false

        val cells = extractCells(board)
        val data = Array(64) { analyzeCell(cells[it]) }
        val energies = FloatArray(64) { data[it].energy }

        fun avgRange(r: IntRange): Float {
            var s = 0f
            var n = 0
            for (i in r) {
                s += energies[i]
                n++
            }
            return if (n == 0) 0f else s / n
        }

        val top = avgRange(0..15)
        val bottom = avgRange(48..63)
        val middle = avgRange(16..47)

        // require a clean starting board: both back ranks populated, middle mostly empty
        if (top < middle * 1.25f || bottom < middle * 1.25f) return false

        var topLum = 0f
        var bottomLum = 0f
        for (i in 0..15) topLum += data[i].lum
        for (i in 48..63) bottomLum += data[i].lum
        topLum /= 16f
        bottomLum /= 16f

        // black pieces are darker -> lower luminance
        val topIsBlack = topLum < bottomLum
        val topColor = if (topIsBlack) "black" else "white"
        val bottomColor = if (topIsBlack) "white" else "black"
        learnedWhiteBottom = bottomColor == "white"

        val backRank = listOf("rook", "knight", "bishop", "queen", "king", "bishop", "knight", "rook")

        for (f in 0..7) {
            learnedTemplates["${topColor}_${backRank[f]}"] = data[f].sig
            learnedTemplates["${topColor}_pawn"] = data[8 + f].sig
            learnedTemplates["${bottomColor}_pawn"] = data[48 + f].sig
            learnedTemplates["${bottomColor}_${backRank[f]}"] = data[56 + f].sig
        }

        val meanOcc = (top + bottom) / 2f
        occupancyThreshold = middle + (meanOcc - middle) * 0.35f
        learnedReady = true
        return true
    }

    fun classifyBoard(boardBitmap: Bitmap): String {
        val sqSize = boardBitmap.width / 8
        val rows = Array(8) { CharArray(8) { ' ' } }

        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val square = Bitmap.createBitmap(boardBitmap, col * sqSize, row * sqSize, sqSize, sqSize)
                rows[row][col] = classifySquare(square)
            }
        }
        return buildFenFromRows(rows)
    }

    private fun classifySquare(square: Bitmap): Char {
        val scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        val cd = analyzeCell(scaled)
        if (cd.energy < occupancyThreshold) return ' '

        var bestScore = -1f
        var bestName = ""

        if (learnedReady) {
            for ((name, sig) in learnedTemplates) {
                val s = ncc(cd.sig, sig)
                if (s > bestScore) {
                    bestScore = s
                    bestName = name
                }
            }
            if (bestScore >= LEARNED_THRESHOLD) return nameToFen(bestName)
        }

        for (t in assetTemplates) {
            val s = ncc(cd.sig, t.sig)
            if (s > bestScore) {
                bestScore = s
                bestName = t.name
            }
        }
        if (bestScore >= ASSET_THRESHOLD) return nameToFen(bestName)
        return ' '
    }

    private fun nameToFen(name: String): Char {
        val white = name.startsWith("white")
        val piece = name.substringAfter("_")
        val ch = when (piece) {
            "pawn" -> 'p'
            "knight" -> 'n'
            "bishop" -> 'b'
            "rook" -> 'r'
            "queen" -> 'q'
            "king" -> 'k'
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
                else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(ch)
                }
            }
            if (empty > 0) sb.append(empty)
            if (r < 7) sb.append('/')
        }
        return sb.toString()
    }

    private fun extractCells(board: Bitmap): Array<Bitmap> {
        val sq = board.width / 8
        return Array(64) { idx ->
            val r = idx / 8
            val c = idx % 8
            Bitmap.createBitmap(board, c * sq, r * sq, sq, sq)
        }
    }

    private fun analyzeCell(src: Bitmap): CellData {
        val gray = FloatArray(SIZE * SIZE)
        var lumSum = 0f

        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val sx = (x.toFloat() * src.width / SIZE).toInt().coerceIn(0, src.width - 1)
            val sy = (y.toFloat() * src.height / SIZE).toInt().coerceIn(0, src.height - 1)
            val c = src.getPixel(sx, sy)
            val a = Color.alpha(c)
            val lum = Color.red(c) * 0.299f + Color.green(c) * 0.587f + Color.blue(c) * 0.114f
            lumSum += lum
            gray[y * SIZE + x] = if (a < 40) 0f else lum / 255f * (a / 255f)
        }

        val edge = FloatArray(SIZE * SIZE)
        var sumEdge = 0f

        for (y in 1 until SIZE - 1) for (x in 1 until SIZE - 1) {
            val gx = gray[(y - 1) * SIZE + (x - 1)] * -1 + gray[(y - 1) * SIZE + (x + 1)] * 1 +
                    gray[y * SIZE + (x - 1)] * -2 + gray[y * SIZE + (x + 1)] * 2 +
                    gray[(y + 1) * SIZE + (x - 1)] * -1 + gray[(y + 1) * SIZE + (x + 1)] * 1
            val gy = gray[(y - 1) * SIZE + (x - 1)] * -1 + gray[(y - 1) * SIZE + x] * -2 + gray[(y - 1) * SIZE + (x + 1)] * -1 +
                    gray[(y + 1) * SIZE + (x - 1)] * 1 + gray[(y + 1) * SIZE + x] * 2 + gray[(y + 1) * SIZE + (x + 1)] * 1
            val mag = sqrt(gx * gx + gy * gy)
            edge[y * SIZE + x] = mag
            sumEdge += mag
        }

        var max = 0f
        for (v in edge) if (v > max) max = v
        if (max > 0f) for (i in edge.indices) edge[i] = edge[i] / max

        val energy = sumEdge / (SIZE * SIZE)
        val lum = lumSum / (SIZE * SIZE) / 255f
        return CellData(edge, energy, lum)
    }

    private fun ncc(a: FloatArray, b: FloatArray): Float {
        var meanA = 0f
        var meanB = 0f
        for (i in a.indices) {
            meanA += a[i]
            meanB += b[i]
        }
        meanA /= a.size
        meanB /= b.size

        var num = 0f
        var da = 0f
        var db = 0f
        for (i in a.indices) {
            val xa = a[i] - meanA
            val xb = b[i] - meanB
            num += xa * xb
            da += xa * xa
            db += xb * xb
        }
        val denom = sqrt(da * db)
        return if (denom == 0f) 0f else num / denom
    }
}
