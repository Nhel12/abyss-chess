package com.abyss.chess

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlin.math.abs

object BoardDetector {

    fun detect(screen: Bitmap): Rect {
        val W = screen.width
        val H = screen.height
        val maxSide = minOf(W, H)
        val smallW = 160
        val scale = smallW.toFloat() / W
        val smallH = (H * scale).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(screen, smallW, smallH, true)

        var bestScore = -1e9f
        var best = Rect(0, 0, smallW, minOf(smallW, smallH))

        val minSide = (smallW * 0.50f).toInt()
        val sideStep = 4
        val posStep = 4

        for (side in minSide..smallW step sideStep) {
            val maxTop = smallH - side
            if (maxTop < 0) continue
            val maxLeft = smallW - side
            if (maxLeft < 0) continue
            for (top in 0..maxTop step posStep) {
                for (left in 0..maxLeft step posStep) {
                    val score = checkerScore(small, left, top, side)
                    if (score > bestScore) {
                        bestScore = score
                        best = Rect(left, top, left + side, top + side)
                    }
                }
            }
        }

        if (bestScore < 0.12f) {
            val side = minOf(maxSide, W)
            val left = (W - side) / 2
            val top = (H - side) / 2
            return Rect(left, top, left + side, top + side)
        }

        val inv = 1f / scale
        return Rect(
            (best.left * inv).toInt().coerceIn(0, W),
            (best.top * inv).toInt().coerceIn(0, H),
            (best.right * inv).toInt().coerceIn(0, W),
            (best.bottom * inv).toInt().coerceIn(0, H)
        )
    }

    private fun checkerScore(bmp: Bitmap, left: Int, top: Int, side: Int): Float {
        val cell = side / 8f
        var minLum = 255f
        var maxLum = 0f
        var sumSign = 0f
        var inside = 0

        for (r in 0 until 8) {
            for (c in 0 until 8) {
                val cx = (left + (c + 0.5f) * cell).toInt().coerceIn(0, bmp.width - 1)
                val cy = (top + (r + 0.5f) * cell).toInt().coerceIn(0, bmp.height - 1)
                var sum = 0f
                var cnt = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val x = (cx + dx).coerceIn(0, bmp.width - 1)
                    val y = (cy + dy).coerceIn(0, bmp.height - 1)
                    val p = bmp.getPixel(x, y)
                    val lum = Color.red(p) * 0.299f + Color.green(p) * 0.587f + Color.blue(p) * 0.114f
                    sum += lum
                    cnt++
                }
                val mean = sum / cnt
                if (mean < minLum) minLum = mean
                if (mean > maxLum) maxLum = mean
                val sign = if ((r + c) % 2 == 0) 1f else -1f
                sumSign += sign * mean
                inside++
            }
        }

        val contrast = (maxLum - minLum) / 255f
        val corr = abs(sumSign) / (inside * 255f)

        // edge check: square should have visible border contrast against surroundings
        var borderScore = 0f
        val l = left.coerceAtLeast(0)
        val t = top.coerceAtLeast(0)
        val rgt = (left + side - 1).coerceAtMost(bmp.width - 1)
        val btm = (top + side - 1).coerceAtMost(bmp.height - 1)
        val borderPts = listOf(
            l to (t + side / 2), rgt to (t + side / 2),
            (left + side / 2) to t, (left + side / 2) to btm
        )
        for ((x, y) in borderPts) {
            val p = bmp.getPixel(x.coerceIn(0, bmp.width - 1), y.coerceIn(0, bmp.height - 1))
            val lum = Color.red(p) * 0.299f + Color.green(p) * 0.587f + Color.blue(p) * 0.114f
            borderScore += abs(lum - ((minLum + maxLum) / 2f)) / 255f
        }
        borderScore /= borderPts.size

        return corr * 1.4f + contrast * 0.6f + borderScore * 0.4f
    }
}
