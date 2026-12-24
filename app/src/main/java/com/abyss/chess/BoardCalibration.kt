package com.abyss.chess

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlin.math.abs

object BoardDetector {

    fun detect(screen: Bitmap): Rect? {
        val W = screen.width
        val H = screen.height
        val side = minOf(W, H)
        return if (side == W) scanVertical(screen, side) else scanHorizontal(screen, side)
    }

    private fun scanVertical(screen: Bitmap, side: Int): Rect? {
        val H = screen.height
        val maxTop = H - side
        if (maxTop < 0 || side <= 0) return null

        var bestTop = -1
        var bestScore = -1f
        val coarse = 6
        var t = 0
        while (t <= maxTop) {
            val s = scoreAt(screen, 0, t, side)
            if (s > bestScore) {
                bestScore = s
                bestTop = t
            }
            t += coarse
        }
        if (bestScore < 0.22f) return null

        var bt = bestTop
        var bs = bestScore
        var tt = (bestTop - coarse).coerceAtLeast(0)
        val end = (bestTop + coarse).coerceAtMost(maxTop)
        while (tt <= end) {
            val s = scoreAt(screen, 0, tt, side)
            if (s > bs) {
                bs = s
                bt = tt
            }
            tt++
        }
        if (bs < 0.22f) return null
        return Rect(0, bt, side, bt + side)
    }

    private fun scanHorizontal(screen: Bitmap, side: Int): Rect? {
        val W = screen.width
        val maxLeft = W - side
        if (maxLeft < 0 || side <= 0) return null

        var bestLeft = -1
        var bestScore = -1f
        val coarse = 6
        var l = 0
        while (l <= maxLeft) {
            val s = scoreAt(screen, l, 0, side)
            if (s > bestScore) {
                bestScore = s
                bestLeft = l
            }
            l += coarse
        }
        if (bestScore < 0.22f) return null

        var bl = bestLeft
        var bs = bestScore
        var ll = (bestLeft - coarse).coerceAtLeast(0)
        val end = (bestLeft + coarse).coerceAtMost(maxLeft)
        while (ll <= end) {
            val s = scoreAt(screen, ll, 0, side)
            if (s > bs) {
                bs = s
                bl = ll
            }
            ll++
        }
        if (bs < 0.22f) return null
        return Rect(bl, 0, bl + side, side)
    }

    private fun scoreAt(bmp: Bitmap, left: Int, top: Int, side: Int): Float {
        val cell = side / 8f
        val means = FloatArray(64)
        var evenSum = 0f
        var oddSum = 0f
        var evenCnt = 0
        var oddCnt = 0

        // Sample points away from bottom-left rank/file labels and square borders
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
            if ((isEven && evenBrighter && brighter) || (!isEven && !evenBrighter && !brighter)) {
                matches++
            }
        }
        val consistency = matches / 64f
        return diff * 2.2f + (consistency - 0.5f) * 0.45f
    }
}
