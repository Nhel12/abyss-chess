package com.abyss.chess

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.util.Log
import kotlin.math.abs

object BoardDetector {

    private const val TAG = "AbyssChess"
    private const val MIN_SCORE = 0.22f

    fun detect(screen: Bitmap): Rect? {
        val W = screen.width
        val H = screen.height
        val baseSide = minOf(W, H)
        val minSide = (baseSide * 0.85f).toInt().coerceAtLeast(8)
        if (baseSide <= 0) return null

        var bestScore = -1f
        var bestRect: Rect? = null
        var bestSide = baseSide

        var side = baseSide
        while (side >= minSide) {
            val r = scanAtSide(screen, side, W, H)
            if (r != null && r.first > bestScore) {
                bestScore = r.first
                bestRect = r.second
                bestSide = side
            }
            side -= 8
        }

        if (bestRect == null || bestScore < MIN_SCORE) {
            Log.d(TAG, "detect: none (best=$bestScore)")
            return null
        }
        Log.d(TAG, "detect: rect=$bestRect side=$bestSide score=$bestScore")
        return bestRect
    }

    private fun scanAtSide(screen: Bitmap, side: Int, W: Int, H: Int): Pair<Float, Rect>? {
        val maxLeft = W - side
        val maxTop = H - side
        if (maxLeft < 0 || maxTop < 0) return null

        var coarseScore = -1f
        var coarseLeft = 0
        var coarseTop = 0
        val step = 12
        var l = 0
        while (l <= maxLeft) {
            var t = 0
            while (t <= maxTop) {
                val s = scoreAt(screen, l, t, side)
                if (s > coarseScore) {
                    coarseScore = s
                    coarseLeft = l
                    coarseTop = t
                }
                t += step
            }
            l += step
        }

        var bestScore = coarseScore
        var bestLeft = coarseLeft
        var bestTop = coarseTop
        val l0 = (coarseLeft - step).coerceAtLeast(0)
        val l1 = (coarseLeft + step).coerceAtMost(maxLeft)
        val t0 = (coarseTop - step).coerceAtLeast(0)
        val t1 = (coarseTop + step).coerceAtMost(maxTop)
        var ll = l0
        while (ll <= l1) {
            var tt = t0
            while (tt <= t1) {
                val s = scoreAt(screen, ll, tt, side)
                if (s > bestScore) {
                    bestScore = s
                    bestLeft = ll
                    bestTop = tt
                }
                tt++
            }
            ll++
        }

        return bestScore to Rect(bestLeft, bestTop, bestLeft + side, bestTop + side)
    }

    private fun scoreAt(bmp: Bitmap, left: Int, top: Int, side: Int): Float {
        val cell = side / 8f
        val means = FloatArray(64)
        var evenSum = 0f
        var oddSum = 0f
        var evenCnt = 0
        var oddCnt = 0

        val fx = floatArrayOf(0.72f, 0.72f, 0.30f)
        val fy = floatArrayOf(0.25f, 0.75f, 0.30f)

        for (r in 0 until 8) {
            for (c in 0 until 8) {
                var sum = 0f
                var n = 0
                for (k in fx.indices) {
                    val x = (left + (c + fx[k]) * cell).toInt().coerceIn(0, bmp.width - 1)
                    val y = (top + (r + fy[k]) * cell).toInt().coerceIn(0, bmp.height - 1)
                    val p = bmp.getPixel(x, y)
                    sum += Color.red(p) * 0.299f + Color.green(p) * 0.587f + Color.blue(p) * 0.114f
                    n++
                }
                val mean = sum / n
                val idx = r * 8 + c
                means[idx] = mean
                if ((r + c) % 2 == 0) {
                    evenSum += mean
                    evenCnt++
                } else {
                    oddSum += mean
                    oddCnt++
                }
            }
        }

        if (evenCnt == 0 || oddCnt == 0) return 0f
        val evenAvg = evenSum / evenCnt
        val oddAvg = oddSum / oddCnt
        val diff = abs(evenAvg - oddAvg) / 255f
        val evenBrighter = evenAvg > oddAvg
        val threshold = (evenAvg + oddAvg) / 2f

        var matches = 0
        for (i in 0 until 64) {
            val r = i / 8
            val c = i % 8
            val isEven = (r + c) % 2 == 0
            val brighter = means[i] > threshold
            val expectedBright = if (isEven) evenBrighter else !evenBrighter
            if (expectedBright == brighter) matches++
        }
        val consistency = matches / 64f
        return diff * 2.2f + (consistency - 0.5f) * 0.45f
    }
}
