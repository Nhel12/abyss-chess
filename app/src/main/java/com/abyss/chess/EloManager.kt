package com.abyss.chess

object EloManager {

    data class Profile(
        val useUciElo: Boolean,
        val skill: Int,
        val multiPv: Int,
        val blunderRate: Double
    )

    fun profileFor(elo: Int): Profile = when {
        elo >= 1320 -> Profile(true, 20, 1, 0.0)
        elo >= 1000 -> Profile(false, 6, 3, 0.15)
        elo >= 700  -> Profile(false, 3, 5, 0.35)
        elo >= 400  -> Profile(false, 1, 5, 0.55)
        else        -> Profile(false, 0, 5, 0.75)
    }

    fun configure(engine: ChessEngine, elo: Int) {
        val p = profileFor(elo)
        if (p.useUciElo) {
            engine.send("setoption name UCI_LimitStrength value true")
            engine.send("setoption name UCI_Elo value $elo")
            engine.send("setoption name Skill Level value 20")
        } else {
            engine.send("setoption name UCI_LimitStrength value false")
            engine.send("setoption name Skill Level value ${p.skill}")
        }
        engine.send("setoption name MultiPV value ${p.multiPv}")
    }

    fun pickMove(engine: ChessEngine, fen: String, elo: Int, depth: Int): String {
        val p = profileFor(elo)
        if (p.useUciElo || p.multiPv == 1) {
            return engine.getBestMove(fen, depth)
        }
        val candidates = engine.getCandidates(fen, depth, p.multiPv)
        if (candidates.isEmpty()) return engine.getBestMove(fen, depth)
        if (Math.random() > p.blunderRate) return candidates[0].move
        val start = candidates.size / 2
        val pool = candidates.subList(start, candidates.size)
        return pool.random().move
    }
}