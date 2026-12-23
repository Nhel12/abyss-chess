package com.abyss.chess

object FenBuilder {

    fun build(placement: String, whiteToMove: Boolean): String {
        val turn = if (whiteToMove) "w" else "b"
        return "$placement $turn - - 0 1"
    }
}