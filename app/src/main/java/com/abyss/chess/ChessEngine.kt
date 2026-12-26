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

    private var lastCfgElo: Int = -1
    private var lastCfgSkill: Int = -1
    private var lastCfgMultiPv: Int = -1

    companion object {
        private const val MAX_LOG = 300
        private val logLock = Any()
        private val logBuffer = ArrayDeque<String>(MAX_LOG + 1)

        @Volatile var logFile: File? = null

        fun log(msg: String) {
            val ts = System.currentTimeMillis()
            val line = "[$ts] $msg"
            synchronized(logLock) {
                if (logBuffer.size >= MAX_LOG) logBuffer.removeFirst()
                logBuffer.addLast(line)
            }
            val f = logFile ?: return
            try {
                f.parentFile?.mkdirs()
                f.appendText(line + "\n")
            } catch (_: Throwable) {
            }
        }

        fun recentLogs(maxLines: Int = MAX_LOG): String {
            val n = maxLines.coerceIn(1, MAX_LOG)
            synchronized(logLock) {
                val take = minOf(n, logBuffer.size)
                return logBuffer.toList()
                    .takeLast(take)
                    .joinToString("\n")
            }
        }

        fun clearLogs() {
            synchronized(logLock) { logBuffer.clear() }
        }
    }

    @Synchronized
    fun start(nativeLibraryDir: String) {
        if (process?.isAlive == true && running) return
        nativeDir = nativeLibraryDir
        stopInternal()

        log("start() dir=$nativeLibraryDir")
        val bin = File(nativeLibraryDir, "libstockfish.so")
        if (!bin.exists() || !bin.canExecute()) {
            lastError = "libstockfish.so missing or not executable"
            log("start() FAILED: $lastError exists=${bin.exists()} canExec=${bin.canExecute()}")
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
                    log("<< $line")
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
        if (!waitFor("uciok", 3000)) {
            lastError = "uciok timeout"
            log("start() uciok TIMEOUT")
        }
        send("isready")
        if (!waitFor("readyok", 3000)) {
            lastError = "readyok timeout"
            log("start() readyok TIMEOUT")
        }
        lastCfgElo = -1
        lastCfgSkill = -1
        lastCfgMultiPv = -1
        log("start() done alive=${p.isAlive} running=$running")
    }

    private fun ensureRunning(): Boolean {
        if (process?.isAlive == true && running) return true
        val dir = nativeDir ?: return false
        log("ensureRunning() restarting")
        return try {
            start(dir)
            true
        } catch (t: Throwable) {
            lastError = t.message ?: "restart failed"
            log("ensureRunning() FAILED: $lastError")
            false
        }
    }

    @Synchronized
    fun send(cmd: String) {
        try {
            log(">> $cmd")
            writer?.write(cmd)
            writer?.write("\n")
            writer?.flush()
        } catch (t: Throwable) {
            log("send() FAILED cmd=$cmd err=${t.message}")
        }
    }

    private fun waitFor(token: String, timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            val remaining = end - System.currentTimeMillis()
            if (remaining <= 0) {
                log("waitFor($token) TIMEOUT after ${timeoutMs}ms")
                return false
            }
            val line = try {
                lines.poll(remaining, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                return false
            } ?: run {
                log("waitFor($token) queue empty, timed out")
                return false
            }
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
        log("killProcess()")
        running = false
        runCatching { writer?.close() }
        runCatching { process?.destroyForcibly() }
        readerThread?.interrupt()
        writer = null
        process = null
        readerThread = null
        lastCfgElo = -1
        lastCfgSkill = -1
        lastCfgMultiPv = -1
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
        lastCfgElo = -1
        lastCfgSkill = -1
        lastCfgMultiPv = -1
    }

    @Synchronized
    fun setOption(name: String, value: String) {
        send("setoption name $name value $value")
    }

    @Synchronized
    fun configureStrength(elo: Int, skill: Int, multiPv: Int) {
        if (!ensureRunning()) return
        val mpv = multiPv.coerceIn(1, 8)
        val eloClamped = if (elo >= 1320) elo.coerceIn(1320, 3190) else elo
        val skillClamped = skill.coerceIn(0, 20)

        if (elo == lastCfgElo && skill == lastCfgSkill && mpv == lastCfgMultiPv) {
            return
        }
        log("configureStrength elo=$elo skill=$skill multiPv=$mpv")
        setOption("MultiPV", mpv.toString())

        if (elo >= 1320) {
            setOption("Skill Level", "20")
            setOption("UCI_LimitStrength", "true")
            setOption("UCI_Elo", eloClamped.toString())
        } else {
            setOption("UCI_LimitStrength", "false")
            setOption("Skill Level", skillClamped.toString())
        }

        send("isready")
        if (!waitFor("readyok", 1500)) {
            lastError = "readyok timeout in configureStrength"
            log("configureStrength readyok TIMEOUT")
            return
        }
        lastCfgElo = elo
        lastCfgSkill = skill
        lastCfgMultiPv = mpv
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
        log("getBestMove depth=$depth movetime=$movetimeMs fen=$fen")
        send("stop")
        drain(30)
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
                log("getBestMove got bestmove=$mv")
                if (mv.isNotEmpty() && mv != "(none)") return mv
                return ""
            }
        }

        send("stop")
        lastError = "getBestMove timeout"
        log("getBestMove TIMEOUT killing process")
        killProcess()
        return ""
    }

    @Synchronized
    fun getCandidates(fen: String, depth: Int, movetimeMs: Int, multiPv: Int): List<Candidate> {
        if (!ensureRunning()) return emptyList()
        val n = multiPv.coerceIn(1, 8)
        log("getCandidates depth=$depth movetime=$movetimeMs multiPv=$n fen=$fen")
        if (lastCfgMultiPv != n) {
            setOption("MultiPV", n.toString())
            send("isready")
            if (!waitFor("readyok", 1000)) {
                lastError = "readyok timeout in getCandidates"
                log("getCandidates readyok TIMEOUT")
            }
            lastCfgMultiPv = n
        }
        send("stop")
        drain(30)
        lines.clear()
        send("position fen $fen")
        val d = depth.coerceIn(2, 24)
        val goCmd = if (movetimeMs > 0) "go depth $d movetime $movetimeMs" else "go depth $d"
        send(goCmd)

        val best = LinkedHashMap<String, Int>()
        val deadline = System.currentTimeMillis() +
            (if (movetimeMs > 0) movetimeMs.toLong() + 6000L else 20000L)
        val mpv = Regex(
            """multipv\s+(\d+).*?score\s+(cp|mate)\s+(-?\d+).*?\bpv\s+([a-h][1-8][a-h][1-8][qrbn]?)""",
            RegexOption.IGNORE_CASE
        )
        val depthRe = Regex("""\bdepth\s+(\d+)\b""", RegexOption.IGNORE_CASE)

        var sawBestmove = false
        var bestMoveUci: String? = null
        var currentDepth = -1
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
                log("getCandidates got bestmove=$mv")
                break
            }
            if (line.startsWith("info depth")) {
                depthRe.find(line)?.let { dm ->
                    val dep = dm.groupValues[1].toIntOrNull() ?: 0
                    if (dep > currentDepth) {
                        currentDepth = dep
                        best.clear()
                    }
                }
            }
            val m = mpv.find(line) ?: continue
            val idx = m.groupValues[1].toIntOrNull() ?: continue
            val scoreType = m.groupValues[2].lowercase()
            val scoreVal = m.groupValues[3].toIntOrNull() ?: continue
            val cp = if (scoreType == "cp") scoreVal else {
                if (scoreVal > 0) 30000 - scoreVal * 100
                else -30000 - scoreVal * 100
            }
            val uci = m.groupValues[4].lowercase()
            if (idx <= n) best[uci] = cp
        }

        if (best.isEmpty() && bestMoveUci != null) {
            best[bestMoveUci] = 0
        }

        if (!sawBestmove && best.isEmpty()) {
            send("stop")
            lastError = "getCandidates timeout"
            log("getCandidates TIMEOUT killing process")
            killProcess()
            return emptyList()
        }

        val out = ArrayList<Candidate>()
        if (bestMoveUci != null) {
            val sc = best[bestMoveUci] ?: 0
            out.add(Candidate(bestMoveUci, sc))
        }
        best.entries
            .map { Candidate(it.key, it.value) }
            .sortedByDescending { it.scoreCp }
            .forEach { if (it.uci != bestMoveUci) out.add(it) }

        log("getCandidates result=${out.joinToString { "${it.uci}:${it.scoreCp}" }}")
        return out
    }

    @Synchronized
    fun stop() {
        log("stop() called")
        lastError = ""
        stopInternal()
    }
}
