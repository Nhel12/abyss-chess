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
    fun configureLimitStrength(elo: Int, skill: Int) {
        if (elo >= 1320) {
            send("setoption name UCI_LimitStrength value true")
            send("setoption name UCI_Elo value ${elo.coerceIn(1320, 3190)}")
            send("setoption name Skill Level value 20")
        } else {
            send("setoption name UCI_LimitStrength value false")
            send("setoption name Skill Level value ${skill.coerceIn(0, 20)}")
        }
        send("isready")
        waitFor("readyok", 1500)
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
