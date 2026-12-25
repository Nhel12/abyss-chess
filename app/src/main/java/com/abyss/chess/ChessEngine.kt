package com.abyss.chess

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ChessEngine {
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var readerThread: Thread? = null
    private var nativeDir: String? = null

    private val lines = LinkedBlockingQueue<String>(4096)

    @Volatile private var running = false
    @Volatile var lastError: String = ""
        private set

    @Synchronized
    fun start(nativeLibraryDir: String) {
        if (process?.isAlive == true && running) return
        nativeDir = nativeLibraryDir
        stopInternal()

        val bin = File(nativeLibraryDir, "libstockfish.so")
        if (!bin.exists() || !bin.canExecute()) {
            lastError = "libstockfish.so missing or not executable"
            throw IllegalStateException(lastError)
        }

        val pb = ProcessBuilder(bin.absolutePath)
        pb.redirectErrorStream(true)
        val p = pb.start()
        process = p
        writer = BufferedWriter(OutputStreamWriter(p.outputStream))
        lines.clear()
        running = true

        val r = BufferedReader(InputStreamReader(p.inputStream))
        readerThread = Thread {
            try {
                while (running) {
                    val line = r.readLine() ?: break
                    if (!lines.offer(line)) {
                        lines.poll()
                        lines.offer(line)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                running = false
            }
        }.apply {
            isDaemon = true
            name = "stockfish-reader"
            start()
        }

        send("uci")
        if (!waitFor("uciok", 3000)) lastError = "uciok timeout"
        send("isready")
        if (!waitFor("readyok", 3000)) lastError = "readyok timeout"
    }

    private fun ensureRunning(): Boolean {
        if (process?.isAlive == true && running) return true
        val dir = nativeDir ?: return false
        return try {
            start(dir)
            true
        } catch (t: Throwable) {
            lastError = t.message ?: "restart failed"
            false
        }
    }

    @Synchronized
    fun send(cmd: String) {
        try {
            writer?.write(cmd)
            writer?.write("\n")
            writer?.flush()
        } catch (_: Throwable) {}
    }

    private fun waitFor(token: String, timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            val remaining = end - System.currentTimeMillis()
            if (remaining <= 0) return false
            val line = try {
                lines.poll(remaining, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                return false
            } ?: return false
            if (line.contains(token)) return true
        }
    }

    private fun drain(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (true) {
            val remaining = end - System.currentTimeMillis()
            if (remaining <= 0) return
            try {
                lines.poll(remaining, TimeUnit.MILLISECONDS) ?: return
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    private fun killProcess() {
        running = false
        runCatching { writer?.close() }
        runCatching { process?.destroyForcibly() }
        readerThread?.interrupt()
        writer = null
        process = null
        readerThread = null
    }

    private fun stopInternal() {
        running = false
        runCatching { send("quit") }
        runCatching { writer?.close() }
        runCatching { process?.destroy() }
        readerThread?.interrupt()
        writer = null
        process = null
        readerThread = null
        lines.clear()
    }

    @Synchronized
    fun setOption(name: String, value: String) {
        send("setoption name $name value $value")
    }

    @Synchronized
    fun configureStrength(elo: Int, skill: Int, multiPv: Int) {
        if (!ensureRunning()) return
        setOption("MultiPV", multiPv.coerceIn(1, 8).toString())

        if (elo >= 1320) {
            setOption("Skill Level", "20")
            setOption("UCI_LimitStrength", "true")
            setOption("UCI_Elo", elo.coerceIn(1320, 3190).toString())
        } else {
            setOption("UCI_LimitStrength", "false")
            setOption("Skill Level", skill.coerceIn(0, 20).toString())
        }

        send("isready")
        if (!waitFor("readyok", 1500)) lastError = "readyok timeout in configureStrength"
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
        if (!ensureRunning()) return ""
        send("stop")
        drain(40)
        lines.clear()
        send("position fen $fen")
        val d = depth.coerceIn(2, 24)
        val goCmd = if (movetimeMs > 0) "go depth $d movetime $movetimeMs" else "go depth $d"
        send(goCmd)

        val deadline = System.currentTimeMillis() +
            (if (movetimeMs > 0) movetimeMs.toLong() + 5000L else 20000L)

        while (true) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break
            val line = try {
                lines.poll(remaining, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            } ?: break
            if (line.startsWith("bestmove")) {
                val parts = line.split(" ")
                val mv = parts.getOrNull(1)?.trim()?.lowercase() ?: ""
                if (mv.isNotEmpty() && mv != "(none)") return mv
                return ""
            }
        }

        send("stop")
        lastError = "getBestMove timeout"
        killProcess()
        return ""
    }

    @Synchronized
    fun getCandidates(fen: String, depth: Int, movetimeMs: Int, multiPv: Int): List<Candidate> {
        if (!ensureRunning()) return emptyList()
        val n = multiPv.coerceIn(1, 8)
        setOption("MultiPV", n.toString())
        send("isready")
        if (!waitFor("readyok", 1000)) lastError = "readyok timeout in getCandidates"
        send("stop")
        drain(40)
        lines.clear()
        send("position fen $fen")
        val d = depth.coerceIn(2, 24)
        val goCmd = if (movetimeMs > 0) "go depth $d movetime $movetimeMs" else "go depth $d"
        send(goCmd)

        val best = LinkedHashMap<String, Int>()
        val deadline = System.currentTimeMillis() +
            (if (movetimeMs > 0) movetimeMs.toLong() + 6000L else 20000L)
        val mpv = Regex(
            """multipv\s+(\d+).*?score\s+cp\s+(-?\d+).*?\bpv\s+([a-h][1-8][a-h][1-8][qrbn]?)""",
            RegexOption.IGNORE_CASE
        )

        var sawBestmove = false
        var bestMoveUci: String? = null
        while (true) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break
            val line = try {
                lines.poll(remaining, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            } ?: break
            if (line.startsWith("bestmove")) {
                sawBestmove = true
                val parts = line.split(" ")
                val mv = parts.getOrNull(1)?.trim()?.lowercase()
                if (!mv.isNullOrEmpty() && mv != "(none)") bestMoveUci = mv
                break
            }
            val m = mpv.find(line) ?: continue
            val idx = m.groupValues[1].toIntOrNull() ?: continue
            val cp = m.groupValues[2].toIntOrNull() ?: continue
            val uci = m.groupValues[3].lowercase()
            if (idx <= n) best.putIfAbsent(uci, cp)
        }

        if (best.isEmpty() && bestMoveUci != null) {
            best[bestMoveUci] = 0
        }

        if (!sawBestmove && best.isEmpty()) {
            send("stop")
            lastError = "getCandidates timeout"
            killProcess()
            return emptyList()
        }

        return best.entries
            .map { Candidate(it.key, it.value) }
            .sortedByDescending { it.scoreCp }
    }

    @Synchronized
    fun stop() {
        lastError = ""
        stopInternal()
    }
}
