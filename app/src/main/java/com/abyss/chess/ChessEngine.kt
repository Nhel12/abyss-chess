package com.abyss.chess

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class ChessEngine {
    private var process: Process? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null

    @Synchronized
    fun start(nativeLibraryDir: String) {
        if (process != null && process!!.isAlive) return
        val bin = File(nativeLibraryDir, "libstockfish.so")
        val pb = ProcessBuilder(bin.absolutePath)
        pb.redirectErrorStream(true)
        val p = pb.start()
        process = p
        reader = BufferedReader(InputStreamReader(p.inputStream))
        writer = BufferedWriter(OutputStreamWriter(p.outputStream))
        send("uci")
        waitFor("uciok", 3000)
        send("isready")
        waitFor("readyok", 3000)
    }

    @Synchronized
    fun send(cmd: String) {
        try {
            writer?.write(cmd)
            writer?.write("\n")
            writer?.flush()
        } catch (_: Throwable) {}
    }

    private fun waitFor(token: String, timeoutMs: Long) {
        val r = reader ?: return
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val line = try { r.readLine() } catch (_: Throwable) { null } ?: break
            if (line.contains(token)) return
        }
    }

    @Synchronized
    fun setOption(name: String, value: String) {
        send("setoption name $name value $value")
    }

    @Synchronized
    fun configureStrength(elo: Int, skill: Int, multiPv: Int) {
        setOption("MultiPV", multiPv.coerceIn(1, 8).toString())

        if (elo >= 1320) {
            // Important: do NOT send Skill Level here — Stockfish cancels UCI_LimitStrength when Skill is set.
            setOption("Skill Level", "20")
            setOption("UCI_LimitStrength", "true")
            setOption("UCI_Elo", elo.coerceIn(1320, 3190).toString())
        } else {
            setOption("UCI_LimitStrength", "false")
            setOption("Skill Level", skill.coerceIn(0, 20).toString())
        }

        send("isready")
        waitFor("readyok", 1500)
    }

    @Synchronized
    fun configureLimitStrength(elo: Int, skill: Int) {
        configureStrength(elo, skill, 1)
    }

    data class Candidate(val uci: String, val scoreCp: Int)

    @Synchronized
    fun getBestMove(fen: String, depth: Int): String {
        return getBestMove(fen, depth, 0)
    }

    @Synchronized
    fun getBestMove(fen: String, depth: Int, movetimeMs: Int): String {
        val r = reader
        val p = process
        if (r == null || p == null || !p.isAlive) return ""
        send("stop")
        send("position fen $fen")
        val d = depth.coerceIn(2, 24)
        val goCmd = if (movetimeMs > 0) "go depth $d movetime $movetimeMs" else "go depth $d"
        send(goCmd)
        val deadline = System.currentTimeMillis() + (if (movetimeMs > 0) movetimeMs.toLong() + 2500L else 15000L)
        while (System.currentTimeMillis() < deadline) {
            val line = try { r.readLine() } catch (_: Throwable) { null } ?: break
            if (line.startsWith("bestmove")) {
                val parts = line.split(" ")
                return parts.getOrNull(1)?.trim()?.lowercase() ?: ""
            }
        }
        send("stop")
        return ""
    }

    @Synchronized
    fun getCandidates(fen: String, depth: Int, movetimeMs: Int, multiPv: Int): List<Candidate> {
        val r = reader
        val p = process
        if (r == null || p == null || !p.isAlive) return emptyList()
        val n = multiPv.coerceIn(1, 8)
        setOption("MultiPV", n.toString())
        send("isready")
        waitFor("readyok", 1000)
        send("stop")
        send("position fen $fen")
        val d = depth.coerceIn(2, 24)
        val goCmd = if (movetimeMs > 0) "go depth $d movetime $movetimeMs" else "go depth $d"
        send(goCmd)

        val best = LinkedHashMap<String, Int>()
        val deadline = System.currentTimeMillis() + (if (movetimeMs > 0) movetimeMs.toLong() + 3000L else 15000L)
        val mpv = Regex(
            """multipv\s+(\d+).*?score\s+cp\s+(-?\d+).*?\bpv\s+([a-h][1-8][a-h][1-8][qrbn]?)""",
            RegexOption.IGNORE_CASE
        )

        while (System.currentTimeMillis() < deadline) {
            val line = try { r.readLine() } catch (_: Throwable) { null } ?: break
            if (line.startsWith("bestmove")) break
            val m = mpv.find(line) ?: continue
            val idx = m.groupValues[1].toIntOrNull() ?: continue
            val cp = m.groupValues[2].toIntOrNull() ?: continue
            val uci = m.groupValues[3].lowercase()
            if (idx <= n) best.putIfAbsent(uci, cp)
        }

        return best.entries
            .map { Candidate(it.key, it.value) }
            .sortedByDescending { it.scoreCp }
    }

    @Synchronized
    fun stop() {
        try { send("quit") } catch (_: Throwable) {}
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        runCatching { process?.destroy() }
        writer = null
        reader = null
        process = null
    }
}
