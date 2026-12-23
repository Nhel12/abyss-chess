package com.abyss.chess

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

data class Candidate(val move: String, val eval: Int)

class ChessEngine {

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    fun start(nativeLibDir: String) {
        val bin = File(nativeLibDir, "libstockfish.so")
        check(bin.exists()) { "Stockfish binary missing: ${bin.absolutePath}" }
        process = ProcessBuilder(bin.absolutePath)
            .redirectErrorStream(true)
            .start()
        writer = BufferedWriter(OutputStreamWriter(process!!.outputStream))
        reader = BufferedReader(InputStreamReader(process!!.inputStream))
        send("uci")
        waitFor("uciok")
        send("isready")
        waitFor("readyok")
    }

    fun send(cmd: String) {
        writer?.apply { write(cmd); newLine(); flush() }
    }

    private fun waitFor(prefix: String): List<String> {
        val out = mutableListOf<String>()
        val r = reader ?: return out
        while (true) {
            val line = r.readLine() ?: break
            out.add(line)
            if (line.startsWith(prefix)) break
        }
        return out
    }

    fun getBestMove(fen: String, depth: Int): String {
        send("position fen $fen")
        send("go depth $depth")
        val lines = waitFor("bestmove")
        val bm = lines.lastOrNull { it.startsWith("bestmove") } ?: return ""
        return bm.split(" ").getOrNull(1) ?: ""
    }

    fun getCandidates(fen: String, depth: Int, multiPv: Int): List<Candidate> {
        send("setoption name MultiPV value $multiPv")
        send("position fen $fen")
        send("go depth $depth")
        val lines = waitFor("bestmove")
        val candidates = mutableMapOf<Int, Candidate>()
        for (line in lines) {
            if (!line.startsWith("info") || !line.contains(" multipv ")) continue
            val mp = Regex("multipv (\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val cp = Regex("score cp (-?\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val pv = Regex(" pv (\\S+)").find(line)?.groupValues?.get(1) ?: continue
            candidates[mp] = Candidate(pv, cp)
        }
        return candidates.values.sortedByDescending { it.eval }
    }

    fun stop() {
        try { send("quit") } catch (_: Exception) {}
        try { process?.destroy() } catch (_: Exception) {}
    }
}