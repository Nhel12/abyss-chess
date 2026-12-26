package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V253"

    val instructionsText: String = """
ABYSS CHESS — SETUP

1) Settings > Accessibility > Abyss Chess > ON
2) Settings > Apps > Abyss Chess > Display over other apps > Allow
3) Open Abyss Chess > START ENGINE > SHOW FLOATING PANEL
4) Open Chess.com and start a game
5) Tap COLOR in the panel if auto color is wrong
6) Make the move shown by the arrow — it clears after the board changes
7) Drag panel title to move; – minimizes; RESET new game; STOP shuts down
8) Tap Logs in the panel to view engine UCI log, Copy shares it
""".trimIndent()

    val whatsNew: List<String> = listOf(
        "Build fix — restored onStartTrackingTouch on Elo slider listener",
        "Elo now drives depth and think automatically — 2500 sets depth 18 / think 1200",
        "Elo hard-capped at 3200 — anything above clamps down to 3200",
        "Arrow flicker fixed — clear is debounced 120ms; ghost animation frames no longer blink it",
        "Arrow clears within ~120ms of a real move, not on every transient frame",
        "Certain mode no longer forces depth 18 / think 800 — scales with Elo for a true 2500 feel",
        "Promotion piece shown in panel — status line reads Play e7 → e8=Q (or =R/=B/=N)",
        "Strength config cached — no re-send every move",
        "FEN includes castling rights (KQkq) and en passant square",
        "Stockfish bestmove is authoritative — no wavering when MultiPV cutoffs are unsorted",
        "Arrow no longer replays the old move on the new board",
        "Thinking... loop fixed — generation no longer increments while busy",
        "Candidate scores no longer mix depths — cleared per depth and overwritten",
        "Mate scores parsed and converted to cp so antiMiss sees forced mates",
        "Engine Log popup added — Logs button opens overlay with Copy, Clear, Close",
        "In-memory log ring buffer (300 lines) — no file permission needed",
        "Manual Elo focus fixed — overlay releases focus after Set/Done",
        "Duplicate arrow fixed — overlay renderer drops stale setArrow posts",
        "First-move cold-start fix — pending board no longer dispatches before engine boot",
        "Engine hang fixed — UCI reader is non-blocking with real timeouts and auto-restart",
        "Overlay readiness fix — arr=yes instead of arr=no",
        "Home screen fonts enlarged for readability",
        "Build fix — Gradle heap 4g, JitPack for chesslib, useAndroidX, include(:app)"
    )
}
