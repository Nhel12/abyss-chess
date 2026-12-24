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

        val found = if (side == W) scanVertical(screen, side) else scanHorizontal(screen, side)
        if (found != null) return found

        return fallback(screen)
    }

    private fun scanVertical(screen: Bitmap, side: Int): Rect? {
        val H = screen.height
        val maxTop = H - side
        if (maxTop < 0 || side <= 0) return null

        var bestTop = -1
        var bestScore = -1f
        val step = 4
        var t = 0
        while (t <= maxTop) {
            val s = checkerScore(screen, 0, t, side)
            if (s > bestScore) {
                bestScore = s
                bestTop = t
            }
            t += step
        }

        if (bestScore < 0.28f) return null

        var bt = bestTop
        var bs = bestScore
        var tt = (bestTop - step).coerceAtLeast(0)
        val end = (bestTop + step).coerceAtMost(maxTop)
        while (tt <= end) {
            val s = checkerScore(screen, 0, tt, side)
            if (s > bs) {
                bs = s
                bt = tt
            }
            tt++
        }
        if (bs < 0.28f) return null
        return Rect(0, bt, side, bt + side)
    }

    private fun scanHorizontal(screen: Bitmap, side: Int): Rect? {
        val W = screen.width
        val maxLeft = W - side
        if (maxLeft < 0 || side <= 0) return null

        var bestLeft = -1
        var bestScore = -1f
        val step = 4
        var l = 0
        while (l <= maxLeft) {
            val s = checkerScore(screen, l, 0, side)
            if (s > bestScore) {
                bestScore = s
                bestLeft = l
            }
            l += step
        }

        if (bestScore < 0.28f) return null

        var bl = bestLeft
        var bs = bestScore
        var ll = (bestLeft - step).coerceAtLeast(0)
        val end = (bestLeft + step).coerceAtMost(maxLeft)
        while (ll <= end) {
            val s = checkerScore(screen, ll, 0, side)
            if (s > bs) {
                bs = s
                bl = ll
            }
            ll++
        }
        if (bs < 0.28f) return null
        return Rect(bl, 0, bl + side, side)
    }

    private fun fallback(screen: Bitmap): Rect? {
        val W = screen.width
        val H = screen.height
        val smallW = 160
        val scale = smallW.toFloat() / W
        val smallH = (H * scale).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(screen, smallW, smallH, true)

        val maxSide = minOf(smallW, smallH)
        val minSide = (maxSide * 0.55f).toInt()

        var best = Rect(0, 0, maxSide, maxSide)
        var bestScore = -1f

        var side = maxSide
        while (side >= minSide) {
            val maxLeft = smallW - side
            val maxTop = smallH - side
            var top = 0
            while (top <= maxTop) {
                var left = 0
                while (left <= maxLeft) {
                    val s = checkerScore(small, left, top, side) +
                            0.12f * (side.toFloat() / maxSide)
                    if (s > bestScore) {
                        bestScore = s
                        best = Rect(left, top, left + side, top + side)
                    }
                    left += 4
                }
                top += 4
            }
            side -= 4
        }

        if (bestScore < 0.30f) return null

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
        var minL = 255f
        var maxL = 0f
        var sumSign = 0f

        for (r in 0 until 8) {
            for (c in 0 until 8) {
                var sum = 0f
                var cnt = 0
                val ys = floatArrayOf(0.18f, 0.82f)
                val xs = floatArrayOf(0.18f, 0.82f)
                for (fy in ys) for (fx in xs) {
                    val x = (left + (c + fx) * cell).toInt().coerceIn(0, bmp.width - 1)
                    val y = (top + (r + fy) * cell).toInt().coerceIn(0, bmp.height - 1)
                    val p = bmp.getPixel(x, y)
                    val lum = Color.red(p) * 0.299f +
                            Color.green(p) * 0.587f +
                            Color.blue(p) * 0.114f
                    sum += lum
                    cnt++
                }
                val mean = sum / cnt
                if (mean < minL) minL = mean
                if (mean > maxL) maxL = mean
                val sign = if ((r + c) % 2 == 0) 1f else -1f
                sumSign += sign * mean
            }
        }

        val contrast = (maxL - minL) / 255f
        val corr = abs(sumSign) / (64f * 255f)
        return corr * 1.5f + contrast * 0.5f
    }
}
