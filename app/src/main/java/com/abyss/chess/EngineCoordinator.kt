package com.abyss.chess

import android.content.Context
import android.content.Intent
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import com.github.bhlangonijr.chesslib.Board
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object EngineCoordinator {
    private val engine = ChessEngine()
    private val engineReady = AtomicBoolean(false)
    private val engineStarting = AtomicBoolean(false)
    private val busy = AtomicBoolean(false)
    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())

    @Volatile var targetElo: Int = 2000
    @Volatile var depth: Int = 14
    @Volatile var thinkMs: Int = 500
    @Volatile var userIsWhite: Boolean = true
    @Volatile var autoColor: Boolean = true
    @Volatile var autoAnalysis: Boolean = true
    @Volatile var paused: Boolean = false
    @Volatile var captureActive: Boolean = false
    @Volatile var panelExpanded: Boolean = true
    @Volatile var statusText: String = "Idle"

    @Volatile private var colorLocked: Boolean = false
    @Volatile private var lastFen: String? = null
    @Volatile private var lastMove: String? = null

    @Volatile private var acceptedPlacement: Map<String, Char>? = null
    @Volatile private var acceptedSideToMove: Boolean? = null

    @Volatile private var lastProcessedSignature: String? = null
    @Volatile private var pendingState: BoardState? = null
    @Volatile private var queuedState: BoardState? = null
    @Volatile private var queuedContext: Context? = null
    @Volatile private var lastState: BoardState? = null
    @Volatile private var appCtx: Context? = null
    @Volatile private var arrowCleared = true
    @Volatile private var arrowInvalidated = false
    @Volatile private var arrowSignature: String? = null
    @Volatile private var latestSeenSignature: String? = null
    @Volatile private var analysisGeneration: Long = 0L
    @Volatile private var failedSignature: String? = null
    @Volatile private var pendingClearSig: String? = null

    private val fenMoveCache = HashMap<String, String>()

    @Volatile var boardLastSeenMs: Long = 0L
        private set

    private val clearRunnable = Runnable { runPendingClear() }

    private val START_PLACEMENT: Map<String, Char> = buildStartPlacement()

    private fun buildStartPlacement(): Map<String, Char> {
        val m = mutableMapOf<String, Char>()
        val back = "rnbqkbnr"
        for (i in 0 until 8) {
            val f = 'a' + i
            m["${f}1"] = back[i].uppercaseChar()
            m["${f}2"] = 'P'
            m["${f}7"] = 'p'
            m["${f}8"] = back[i]
        }
        return m
    }

    private fun isStartPosition(p: Map<String, Char>): Boolean =
        p.size == 32 && p == START_PLACEMENT

    private fun promoLabel(move: String): String {
        if (move.length < 5) return ""
        return when (move[4].uppercaseChar()) {
            'Q' -> "=Q"
            'R' -> "=R"
            'B' -> "=B"
            'N' -> "=N"
            else -> ""
        }
    }

    private data class TurnInfer(
        val sideWhite: Boolean,
        val changed: Boolean,
        val confident: Boolean,
        val samePlacement: Boolean
    )

    private data class TurnRes(val sideWhite: Boolean, val accepted: Boolean)

    fun noteChessEvent() {
        boardLastSeenMs = System.currentTimeMillis()
    }

    fun noteBoardSeen() {
        noteChessEvent()
    }

    fun applyEloScaling() {
        val e = targetElo
        depth = when {
            e >= 3200 -> 22
            e >= 2800 -> 20
            e >= 2400 -> 18
            e >= 2000 -> 16
            e >= 1600 -> 14
            e >= 1200 -> 12
            e >= 800 -> 10
            e >= 400 -> 8
            else -> 6
        }
        thinkMs = when {
            e >= 3200 -> 1600
            e >= 2800 -> 1400
            e >= 2400 -> 1200
            e >= 2000 -> 1000
            e >= 1600 -> 800
            e >= 1200 -> 600
            e >= 800 -> 450
            e >= 400 -> 300
            else -> 200
        }
    }

    fun onEloChanged() {
        applyEloScaling()
        failedSignature = null
        fenMoveCache.clear()
    }

    fun onBoardStale() {
        if (arrowCleared && lastMove == null) return
        ArrowOverlayRenderer.clear()
        arrowCleared = true
        arrowInvalidated = false
        arrowSignature = null
        latestSeenSignature = null
        pendingClearSig = null
        main.removeCallbacks(clearRunnable)
        lastMove = null
        lastFen = null
        failedSignature = null
        statusText = "No board"
    }

    fun onBoardInvalid() {
        if (arrowCleared && arrowInvalidated) return
        ArrowOverlayRenderer.clear()
        arrowCleared = true
        arrowInvalidated = true
        arrowSignature = null
        latestSeenSignature = null
        pendingClearSig = null
        main.removeCallbacks(clearRunnable)
        analysisGeneration++
        statusText = "Sync..."
    }

    fun ensureStarted(context: Context): Boolean {
        val app = context.applicationContext
        appCtx = app
        runCatching { app.stopService(Intent(app, ScreenCaptureService::class.java)) }
        captureActive = false
        startOverlayService(app)
        ArrowOverlayRenderer.ensureReady(app)

        if (engineReady.get()) {
            ChessAccessibilityService.instance?.setActive(true)
            return true
        }

        if (!engineStarting.compareAndSet(false, true)) return false
        paused = false
        statusText = "Starting engine..."

        CoroutineScope(Dispatchers.IO).launch {
            var started = false
            try {
                engine.start(app.applicationInfo.nativeLibraryDir)
                engineReady.set(true)
                started = true
                ChessAccessibilityService.instance?.setActive(true)
                statusText = if (ChessAccessibilityService.isEnabled(app)) {
                    "Accessibility ready"
                } else {
                    "Enable Accessibility"
                }
            } catch (t: Throwable) {
                engineReady.set(false)
                statusText = "Engine failed: ${t.message}"
            } finally {
                engineStarting.set(false)
            }
            if (started) {
                val ps = pendingState
                pendingState = null
                if (ps != null) {
                    main.post { onBoardState(ps, app, force = true) }
                }
            }
        }
        return false
    }

    private fun startOverlayService(context: Context) {
        val app = context.applicationContext
        val intent = Intent(app, ArrowOverlayService::class.java)
        runCatching { app.startForegroundService(intent) }
            .recoverCatching { app.startService(intent) }
    }

    fun stop() {
        runCatching { engine.stop() }
        engineReady.set(false)
        engineStarting.set(false)
        ChessAccessibilityService.instance?.setActive(false)
        captureActive = false
        lastFen = null
        lastMove = null
        acceptedPlacement = null
        acceptedSideToMove = null
        lastProcessedSignature = null
        pendingState = null
        queuedState = null
        queuedContext = null
        lastState = null
        failedSignature = null
        fenMoveCache.clear()
        pendingClearSig = null
        main.removeCallbacks(clearRunnable)
        ArrowOverlayRenderer.clear()
        arrowCleared = true
        arrowInvalidated = false
        arrowSignature = null
        latestSeenSignature = null
        analysisGeneration++
        boardLastSeenMs = 0L
        colorLocked = false
        statusText = "Stopped"
    }

    fun resetLearning() {
        lastFen = null
        lastMove = null
        acceptedPlacement = null
        acceptedSideToMove = null
        lastProcessedSignature = null
        queuedState = null
        queuedContext = null
        failedSignature = null
        fenMoveCache.clear()
        pendingClearSig = null
        main.removeCallbacks(clearRunnable)
        ArrowOverlayRenderer.clear()
        arrowCleared = true
        arrowInvalidated = false
        arrowSignature = null
        latestSeenSignature = null
        analysisGeneration++
        colorLocked = false
        statusText = "Reset"
    }

    fun onSettingsChanged() {
        failedSignature = null
        fenMoveCache.clear()
    }

    fun toggleColor() {
        userIsWhite = !userIsWhite
        autoColor = false
        colorLocked = true
        fenMoveCache.clear()
        statusText = "Color manual: ${if (userIsWhite) "W" else "B"}"
    }

    fun toggleArrow(context: Context) {
        ArrowOverlayRenderer.setEnabled(
            context.applicationContext,
            !ArrowOverlayRenderer.enabled
        )
        ArrowOverlayRenderer.ensureReady(context.applicationContext)
        statusText = "Arrow: ${if (ArrowOverlayRenderer.enabled) "ON" else "OFF"}"
    }

    fun toggleAntiBlunder() {
        EloManager.antiBlunder = !EloManager.antiBlunder
        statusText = "AntiBlunder: ${if (EloManager.antiBlunder) "ON" else "OFF"}"
    }

    fun toggleAntiMiss() {
        EloManager.antiMiss = !EloManager.antiMiss
        statusText = "AntiMiss: ${if (EloManager.antiMiss) "ON" else "OFF"}"
    }

    fun toggleHumanizer() {
        EloManager.humanizer = !EloManager.humanizer
        statusText = "Humanizer: ${if (EloManager.humanizer) "ON" else "OFF"}"
    }

    fun isStarted(): Boolean = engineReady.get()
    fun isLearned(): Boolean = true
    fun isBusy(): Boolean = busy.get()

    fun onBoardSignatureSeen(signature: String) {
        if (signature.startsWith("diag|")) {
            onBoardInvalid()
            return
        }
        latestSeenSignature = signature
        if (signature == lastProcessedSignature) {
            pendingClearSig = null
            main.removeCallbacks(clearRunnable)
            if (arrowInvalidated) {
                restoreArrowIfUnchanged(signature)
            }
            return
        }
        if (arrowCleared) {
            pendingClearSig = null
            return
        }
        if (pendingClearSig == signature) return
        pendingClearSig = signature
        main.removeCallbacks(clearRunnable)
        main.postDelayed(clearRunnable, 120L)
    }

    private fun runPendingClear() {
        val p = pendingClearSig ?: return
        pendingClearSig = null
        if (p == lastProcessedSignature) return
        if (latestSeenSignature != p) return
        if (arrowCleared) return
        ArrowOverlayRenderer.clear()
        arrowCleared = true
        arrowInvalidated = true
        arrowSignature = null
        statusText = "Sync..."
    }

    fun restoreArrowIfUnchanged(signature: String): Boolean {
        if (!arrowInvalidated) return true
        if (signature != lastProcessedSignature) return false
        val st = lastState ?: return false
        if (st.signature != signature) return false
        val mv = lastMove
        if (mv == null || mv.length < 4) return false
        val ctx = appCtx ?: return false
        val fromSq = mv.substring(0, 2)
        val toSq = mv.substring(2, 4)
        val fromRect = st.squareRects[fromSq] ?: return false
        val toRect = st.squareRects[toSq] ?: return false
        arrowInvalidated = false
        if (!arrowCleared) return true
        val fromPt = PointF(fromRect.exactCenterX(), fromRect.exactCenterY())
        val toPt = PointF(toRect.exactCenterX(), toRect.exactCenterY())
        ArrowOverlayRenderer.setArrow(ctx, fromPt, toPt, fromRect.width().toFloat())
        arrowCleared = false
        arrowSignature = signature
        statusText = "Play $fromSq → $toSq${promoLabel(mv)}"
        return true
    }

    fun onBoardState(state: BoardState, context: Context, force: Boolean = false) {
        if (state.signature.startsWith("diag|")) {
            onBoardInvalid()
            return
        }
        noteBoardSeen()

        val app = context.applicationContext
        appCtx = app
        ArrowOverlayRenderer.ensureReady(app)

        if (!engineReady.get()) {
            pendingState = state
            ensureStarted(app)
            return
        }

        val sig = state.signature

        if (sig == failedSignature) {
            val myTurnLbl = if (userIsWhite == state.sideToMove) "YOU" else "OPP"
            statusText = "Engine timeout | color=${if (userIsWhite) "W" else "B"} | turn=$myTurnLbl | pieces=${state.placement.size}"
            return
        }
        if (failedSignature != null) failedSignature = null

        var doForce = force

        if (sig == lastProcessedSignature) {
            if (arrowInvalidated) {
                if (restoreArrowIfUnchanged(sig)) return
                doForce = true
            } else {
                return
            }
        } else {
            pendingClearSig = null
            main.removeCallbacks(clearRunnable)
            if (!arrowCleared) {
                ArrowOverlayRenderer.clear()
                arrowCleared = true
                arrowSignature = null
                statusText = "Sync..."
            }
            arrowInvalidated = true
            lastMove = null
            lastFen = null
        }

        if (isStartPosition(state.placement)) {
            colorLocked = false
        }

        if (!colorLocked && (state.orientationKnown || state.placement.size >= 16)) {
            userIsWhite = state.playerIsWhite
            colorLocked = true
        }
        val playerWhite = userIsWhite
        val prevPlacement = acceptedPlacement

        var gen = 0L
        var sideWhite: Boolean = state.sideToMove
        synchronized(lock) {
            if (!doForce && sig == lastProcessedSignature) return
            val ti = inferTurn(state)
            val tr = resolveTurn(state, ti)
            sideWhite = tr.sideWhite
            if (tr.accepted) {
                acceptedPlacement = state.placement
                acceptedSideToMove = sideWhite
            }
            if (busy.get()) {
                if (sig != lastProcessedSignature) {
                    queuedState = state
                    queuedContext = app
                }
                return
            }
            analysisGeneration++
            gen = analysisGeneration
            busy.set(true)
            lastProcessedSignature = sig
            lastState = state
        }

        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (gen != analysisGeneration) return@launch
                val myTurn = sideWhite == playerWhite
                val arr = if (ArrowOverlayRenderer.isReady()) "yes" else "no"
                val base2 =
                    "color=${if (playerWhite) "W" else "B"} | " +
                    "turn=${if (myTurn) "YOU" else "OPP"} | " +
                    "pieces=${state.placement.size} | arr=$arr"

                if (!myTurn) {
                    if (gen != analysisGeneration) return@launch
                    statusText = "Opponent's turn | $base2"
                    if (!arrowCleared) {
                        ArrowOverlayRenderer.clear()
                        arrowCleared = true
                    }
                    arrowInvalidated = false
                    arrowSignature = null
                    lastMove = null
                    return@launch
                }

                val fen = BoardState.fenFor(state.placement, sideWhite, prevPlacement)

                var move = lastMove

                if (fen != lastFen || move == null) {
                    val cached = fenMoveCache[fen]
                    if (cached != null && isLegalUci(fen, cached)) {
                        lastFen = fen
                        lastMove = cached
                        move = cached
                    } else {
                        statusText = "Thinking... | $base2"
                        val computed = EloManager.pickMove(
                            engine,
                            fen,
                            targetElo,
                            depth,
                            thinkMs,
                            certain = true
                        )

                        if (gen != analysisGeneration) return@launch
                        if (!isLegalUci(fen, computed)) {
                            failedSignature = sig
                            statusText = "Engine timeout | $base2"
                            ArrowOverlayRenderer.clear()
                            arrowCleared = true
                            arrowInvalidated = true
                            arrowSignature = null
                            lastMove = null
                            lastFen = null
                            return@launch
                        }

                        fenMoveCache[fen] = computed
                        lastFen = fen
                        lastMove = computed
                        move = computed
                    }
                }

                val fromSq = move.substring(0, 2)
                val toSq = move.substring(2, 4)
                val fromRect = state.squareRects[fromSq]
                val toRect = state.squareRects[toSq]

                if (fromRect == null || toRect == null) {
                    statusText = "No rect $fromSq/$toSq | $base2"
                    return@launch
                }

                if (gen != analysisGeneration) return@launch
                val seen = latestSeenSignature
                if (seen != null && seen != state.signature) {
                    ArrowOverlayRenderer.clear()
                    arrowCleared = true
                    arrowInvalidated = true
                    arrowSignature = null
                    statusText = "Sync..."
                    return@launch
                }

                val fromPt = PointF(fromRect.exactCenterX(), fromRect.exactCenterY())
                val toPt = PointF(toRect.exactCenterX(), toRect.exactCenterY())
                val sqSize = fromRect.width().toFloat()

                ArrowOverlayRenderer.ensureReady(app)
                ArrowOverlayRenderer.setArrow(app, fromPt, toPt, sqSize)
                arrowCleared = false
                arrowInvalidated = false
                arrowSignature = state.signature
                statusText = "Play $fromSq → $toSq${promoLabel(move)} | $base2"
            } catch (t: Throwable) {
                failedSignature = sig
                statusText = "Err: ${t.message}"
                arrowInvalidated = true
                lastMove = null
                lastFen = null
            } finally {
                var q: BoardState? = null
                var qc: Context? = null
                synchronized(lock) {
                    busy.set(false)
                    q = queuedState
                    qc = queuedContext
                    queuedState = null
                    queuedContext = null
                }
                val qs = q
                if (qs != null && qs.signature != lastProcessedSignature) {
                    onBoardState(qs, qc ?: app, force = true)
                }
            }
        }
    }

    private fun resolveTurn(state: BoardState, ti: TurnInfer): TurnRes {
        val accSide = acceptedSideToMove

        if (ti.samePlacement && accSide != null) {
            return TurnRes(accSide, true)
        }

        if (isStartPosition(state.placement)) return TurnRes(true, true)
        if (state.turnKnown) return TurnRes(state.sideToMove, true)

        if (ti.changed && ti.confident) {
            return TurnRes(ti.sideWhite, true)
        }

        if (acceptedPlacement == null) {
            return TurnRes(state.sideToMove, true)
        }

        return TurnRes(accSide ?: ti.sideWhite, true)
    }

    private fun isLegalUci(fen: String, uci: String): Boolean {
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

    private fun inferTurn(state: BoardState): TurnInfer {
        val prev = acceptedPlacement
        val prevSide = acceptedSideToMove

        if (prev == null || prev == state.placement) {
            val s = if (state.turnKnown) state.sideToMove
            else (prevSide ?: state.sideToMove)
            return TurnInfer(s, false, false, true)
        }

        var movedWhite = false
        var movedBlack = false
        val allKeys = prev.keys + state.placement.keys

        for (sq in allKeys) {
            val old = prev[sq]
            val new = state.placement[sq]
            if (old != new && new != null) {
                if (new.isUpperCase()) movedWhite = true else movedBlack = true
            }
        }

        val confident = movedWhite != movedBlack
        val side = when {
            movedWhite && !movedBlack -> false
            movedBlack && !movedWhite -> true
            else -> if (state.turnKnown) state.sideToMove else (prevSide ?: state.sideToMove)
        }
        return TurnInfer(side, true, confident, false)
    }

    fun onFrame(context: Context, screen: android.graphics.Bitmap) {}
}
