package com.abyss.chess

import com.github.bhlangonijr.chesslib.Board
import kotlin.random.Random

object EloManager {

    fun configure(engine: ChessEngine, elo: Int) {
        val skill = skillFromElo(elo)
        engine.configureLimitStrength(elo, skill)
    }

    fun pickMove(engine: ChessEngine, fen: String, elo: Int, depth: Int, thinkMs: Int): String {
        configure(engine, elo)
        val best = try {
            engine.getBestMove(fen, depth, thinkMs)
        } catch (_: Throwable) {
            ""
        }
        if (elo >= 1320 || best.length < 4) return best

        val blunderRate = when {
            elo >= 1100 -> 0.10
            elo >= 900 -> 0.22
            elo >= 700 -> 0.38
            elo >= 500 -> 0.55
            elo >= 300 -> 0.70
            else -> 0.82
        }
        if (Random.nextDouble() >= blunderRate) return best

        return try {
            val b = Board()
            b.loadFromFen(fen)
            val legal = b.legalMoves()
            if (legal.isEmpty()) best else {
                val mv = legal[Random.nextInt(legal.size)]
                mv.from.value().lowercase() + mv.to.value().lowercase()
            }
        } catch (_: Throwable) {
            best
        }
    }

    private fun skillFromElo(elo: Int): Int = when {
        elo >= 1200 -> 20
        elo >= 1000 -> 14
        elo >= 800 -> 10
        elo >= 600 -> 6
        elo >= 400 -> 3
        else -> 0
    }
}
