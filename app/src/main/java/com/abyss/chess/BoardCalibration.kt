package com.abyss.chess

import android.content.Context
import android.graphics.Rect

object BoardCalibration {

    private const val PREFS = "abyss_chess_prefs"
    private const val KEY_X0 = "board_x0"
    private const val KEY_Y0 = "board_y0"
    private const val KEY_X1 = "board_x1"
    private const val KEY_Y1 = "board_y1"

    fun save(context: Context, rect: Rect) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_X0, rect.left).putInt(KEY_Y0, rect.top)
            .putInt(KEY_X1, rect.right).putInt(KEY_Y1, rect.bottom)
            .apply()
    }

    fun load(context: Context): Rect? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains(KEY_X0)) return null
        return Rect(
            p.getInt(KEY_X0, 0), p.getInt(KEY_Y0, 0),
            p.getInt(KEY_X1, 0), p.getInt(KEY_Y1, 0)
        )
    }
}