package com.abyss.chess

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.sqrt

class PieceClassifier(context: Context) {

    private val appContext = context.applicationContext
    private val assetTemplates: List<Template> = loadAssetTemplates(appContext)
    private val learnedTemplates = mutableMapOf<String, FloatArray>()
    private var emptyLightSig: FloatArray? = null
    private var emptyDarkSig: FloatArray? = null
    private var learnedReady = false

    companion object {
        private const val SIZE = 32
        private const val EMPTY_SIM_THRESHOLD = 0.70f
        private const val PIECE_MATCH_THRESHOLD = 0.45f
        private const val ASSET_THRESHOLD = 0.55f
        private const val CALIBRATION_ASSET = "calibration_board.png"
    }

    private data class Template(val name: String, val sig: FloatArray)
    private data class CellData(val sig: FloatArray, val lum: Float)

    fun isLearned(): Boolean = learnedReady

    fun reset() {
        learnedReady = false
        learnedTemplates.clear()
        emptyLightSig = null
        emptyDarkSig = null
    }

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

    fun loadCalibration(context: Context): Boolean {
        if (learnedReady) return true
        return try {
            context.assets.open(CALIBRATION_ASSET).use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                learnFromCalibration(bmp)
            }
        } catch (t: Throwable) {
            false
        }
    }

    private fun learnFromCalibration(board: Bitmap): Boolean {
        if (board.width < 64 || board.height < 64) return false

        val side = minOf(board.width, board.height)
        val square = if (board.width == side && board.height == side) board
        else Bitmap.createScaledBitmap(board, side, side, true)

        val cells = extractCells(square)
        val data = Array(64) { analyzeCell(cells[it]) }

        var topLum = 0f
        var botLum = 0f
        for (i in 0..15) topLum += data[i].lum
        for (i in 48..63) botLum += data[i].lum
        topLum /= 16f
        botLum /= 16f

        if (abs(topLum - botLum) < 0.05f) return false

        val topIsBlack = topLum < botLum
        val topColor = if (topIsBlack) "black" else "white"
        val botColor = if (topIsBlack) "white" else "black"

        val backRank = listOf("rook", "knight", "bishop", "queen", "king", "bishop", "knight", "rook")

        learnedTemplates.clear()
        for (f in 0..7) {
            learnedTemplates["${topColor}_${backRank[f]}"] = data[f].sig
            learnedTemplates["${topColor}_pawn"] = data[8 + f].sig
            learnedTemplates["${botColor}_pawn"] = data[48 + f].sig
            learnedTemplates["${botColor}_${backRank[f]}"] = data[56 + f].sig
        }

        val lightList = mutableListOf<FloatArray>()
        val darkList = mutableListOf<FloatArray>()
        for (r in 2..5) for (c in 0..7) {
            val idx = r * 8 + c
            if ((r + c) % 2 == 0) lightList.add(data[idx].sig) else darkList.add(data[idx].sig)
        }
        if (lightList.isEmpty() || darkList.isEmpty()) return false

        emptyLightSig = average(lightList)
        emptyDarkSig = average(darkList)

        learnedReady = true
        return true
    }

    fun learnFromBoard(board: Bitmap): Boolean {
        return loadCalibration(appContext)
    }

    fun classifyBoard(boardBitmap: Bitmap): String {
        val sqSize = boardBitmap.width / 8
        val rows = Array(8) { CharArray(8) { ' ' } }

        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val square = Bitmap.createBitmap(boardBitmap, col * sqSize, row * sqSize, sqSize, sqSize)
                val data = analyzeCell(square)
                rows[row][col] = classifyFromData(data, row, col)
            }
        }
        return buildFenFromRows(rows)
    }

    private fun classifyFromData(cd: CellData, row: Int, col: Int): Char {
        val emptySig = if ((row + col) % 2 == 0) emptyLightSig else emptyDarkSig
        if (emptySig != null) {
            val emptySim = ncc(cd.sig, emptySig)
            if (emptySim > EMPTY_SIM_THRESHOLD) return ' '
        }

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
            if (bestScore >= PIECE_MATCH_THRESHOLD) return nameToFen(bestName)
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

    private fun average(list: List<FloatArray>): FloatArray {
        val out = FloatArray(list[0].size)
        for (arr in list) for (i in arr.indices) out[i] += arr[i]
        val n = list.size.toFloat()
        for (i in out.indices) out[i] /= n
        return out
    }

    private fun analyzeCell(src: Bitmap): CellData {
        val gray = FloatArray(SIZE * SIZE)
        var lumSum = 0f

        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val sx = (x.toFloat() * src.width / SIZE).toInt().coerceIn(0, src.width - 1)
            val sy = (y.toFloat() * src.height / SIZE).toInt().coerceIn(0, src.height - 1)
            val c = src.getPixel(sx, sy)
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            val a = Color.alpha(c)

            val isArrow = a > 40 && r < 100 && (g > 200 || b > 200)
            if (isArrow) {
                gray[y * SIZE + x] = -1f
            } else {
                val lum = r * 0.299f + g * 0.587f + b * 0.114f
                lumSum += lum
                gray[y * SIZE + x] = if (a < 40) 0f else lum / 255f * (a / 255f)
            }
        }

        var validCount = 0
        var validSum = 0f
        for (v in gray) if (v >= 0f) { validSum += v; validCount++ }
        val fill = if (validCount > 0) validSum / validCount else 0f
        for (i in gray.indices) if (gray[i] < 0f) gray[i] = fill

        val edge = FloatArray(SIZE * SIZE)
        for (y in 1 until SIZE - 1) for (x in 1 until SIZE - 1) {
            val gx = gray[(y - 1) * SIZE + (x - 1)] * -1 + gray[(y - 1) * SIZE + (x + 1)] * 1 +
                    gray[y * SIZE + (x - 1)] * -2 + gray[y * SIZE + (x + 1)] * 2 +
                    gray[(y + 1) * SIZE + (x - 1)] * -1 + gray[(y + 1) * SIZE + (x + 1)] * 1
            val gy = gray[(y - 1) * SIZE + (x - 1)] * -1 + gray[(y - 1) * SIZE + x] * -2 + gray[(y - 1) * SIZE + (x + 1)] * -1 +
                    gray[(y + 1) * SIZE + (x - 1)] * 1 + gray[(y + 1) * SIZE + x] * 2 + gray[(y + 1) * SIZE + (x + 1)] * 1
            edge[y * SIZE + x] = sqrt(gx * gx + gy * gy)
        }

        var max = 0f
        for (v in edge) if (v > max) max = v
        if (max > 0f) for (i in edge.indices) edge[i] = edge[i] / max

        val lum = if (validCount > 0) validSum / validCount else 0f
        return CellData(edge, lum)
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
