package com.abyss.chess

import com.github.bhlangonijr.chesslib.Board
import kotlin.random.Random

object EloManager {

    @Volatile var antiBlunder: Boolean = true
    @Volatile var antiMiss: Boolean = true
    @Volatile var humanizer: Boolean = true

    fun configure(engine: ChessEngine, elo: Int) {
        engine.configureStrength(elo, skillFromElo(elo), 1)
    }

    fun pickMove(engine: ChessEngine, fen: String, elo: Int, depth: Int): String {
        return pickMove(engine, fen, elo, depth, 500)
    }

    private fun skillFromElo(elo: Int): Int = when {
        elo >= 2600 -> 20
        elo >= 2200 -> 18
        elo >= 1800 -> 15
        elo >= 1400 -> 12
        elo >= 1000 -> 8
        elo >= 700 -> 5
        elo >= 400 -> 2
        else -> 0
    }

    fun pickMove(
        engine: ChessEngine,
        fen: String,
        elo: Int,
        depth: Int,
        thinkMs: Int
    ): String = pickMove(engine, fen, elo, depth, thinkMs, false)

    fun pickMove(
        engine: ChessEngine,
        fen: String,
        elo: Int,
        depth: Int,
        thinkMs: Int,
        certain: Boolean
    ): String {
        if (certain) {
            val effDepth = maxOf(depth, 16)
            val effThink = maxOf(thinkMs, 600)
            val skill = skillFromElo(elo).coerceAtLeast(15)
            engine.configureStrength(elo, skill, 1)
            val cands = try {
                engine.getCandidates(fen, effDepth, effThink, 1)
            } catch (_: Throwable) {
                emptyList()
            }
            if (cands.isNotEmpty()) {
                val mate = cands.firstOrNull { it.scoreCp >= 8000 }
                if (mate != null) return mate.uci
                val top = cands[0].uci
                if (isLegal(fen, top)) return top
            }
            return try {
                engine.getBestMove(fen, effDepth, effThink)
            } catch (_: Throwable) {
                ""
            }
        }

        val seed = fen.hashCode() * 31 + elo
        val rng = Random(seed)

        val n = if (humanizer || antiBlunder || antiMiss) 4 else 1
        engine.configureStrength(elo, skillFromElo(elo), n)

        val jitter = if (humanizer && thinkMs > 0) {
            val factor = 0.75 + rng.nextDouble() * 0.50
            (thinkMs * factor).toInt().coerceIn(80, 4000)
        } else thinkMs

        val candidates = try {
            engine.getCandidates(fen, depth, jitter, n)
        } catch (_: Throwable) {
            emptyList()
        }

        if (candidates.isEmpty()) {
            return try {
                engine.getBestMove(fen, depth, jitter)
            } catch (_: Throwable) {
                ""
            }
        }

        val top = candidates[0]
        val bestCp = top.scoreCp

        val mateLine = candidates.firstOrNull { it.scoreCp >= 8000 }
        if (antiMiss && mateLine != null) return mateLine.uci

        val winning = bestCp >= 600
        val eloFactor = ((3000 - elo).coerceIn(0, 3000)) / 3000.0

        var blunderChance = when {
            elo >= 2400 -> 0.00
            elo >= 2000 -> 0.01 * eloFactor
            elo >= 1600 -> 0.03 * eloFactor
            elo >= 1200 -> 0.07 * eloFactor
            elo >= 800 -> 0.14 * eloFactor
            else -> 0.25 * eloFactor
        }

        if (antiBlunder || winning) blunderChance = 0.0

        val pick = when {
            blunderChance > 0 && rng.nextDouble() < blunderChance -> {
                if (candidates.size > 2) {
                    candidates[1 + rng.nextInt(candidates.size - 1)].uci
                } else {
                    randomLegal(fen, rng) ?: top.uci
                }
            }

            humanizer && candidates.size >= 2 &&
                    rng.nextDouble() < (0.06 + 0.18 * eloFactor) -> {
                candidates[1].uci
            }

            else -> top.uci
        }

        return if (isLegal(fen, pick)) pick else top.uci
    }

    private fun randomLegal(fen: String, rng: Random): String? {
        return try {
            val b = Board()
            b.loadFromFen(fen)
            val legal = b.legalMoves()
            if (legal.isEmpty()) {
                null
            } else {
                val mv = legal[rng.nextInt(legal.size)]
                mv.from.value().lowercase() + mv.to.value().lowercase()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun isLegal(fen: String, uci: String): Boolean {
        if (uci.length < 4) return false
        return try {
            val b = Board()
            b.loadFromFen(fen)
            val want = uci.substring(0, 4).lowercase()
            b.legalMoves().any {
                it.from.value().lowercase() + it.to.value().lowercase() == want
            }
        } catch (_: Throwable) {
            false
        }
    }
}
