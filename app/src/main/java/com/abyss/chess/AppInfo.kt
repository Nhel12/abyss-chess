package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V269"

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
        "Arrow now clears on the accessibility event itself — before the tree walk starts",
        "Piece-move event filter: clears on piece name or square notation, ignores clock text",
        "tryRestoreArrow brings the arrow back if the event didn't result in a move",
        "Arrow flicker fixed — diag frames no longer flip status; arrow held through animation",
        "Tree walk budget 300ms→800ms, 600→1200 nodes, depth 20→28 — mid-animation diag now rare",
        "Diag frames hold last valid board up to 2s before dropping to Sync",
        "Poll 100→80ms, stability gate 150→120ms — ~100ms off arrow arrival",
        "Accessibility auto-activates on first event if engine is running",
        "Engine log records AX connect/active, package mismatches, diag frames",
        "Status no longer sticks on stale 'Capture active — waiting for board'",
        "Arrow clears once on accepted new placement — no debounce timer",
        "2500 Elo now depth 14 / think 600 — new arrow arrives ~700ms after opponent's move",
        "Elo scaling recalibrated across the full 100-3200 range",
        "Build fix — restored onStartTrackingTouch on Elo slider listener",
        "Elo hard-capped at 3200 — anything above clamps down to 3200",
        "Promotion piece shown in panel — Play e7 → e8=Q (or =R/=B/=N)",
        "Strength config cached — no re-send every move",
        "FEN includes castling rights (KQkq) and en passant square",
        "Stockfish bestmove is authoritative — no wavering",
        "Thinking... loop fixed — generation no longer increments while busy",
        "Candidate scores no longer mix depths — cleared per depth and overwritten",
        "Mate scores parsed and converted to cp so antiMiss sees forced mates",
        "Engine Log popup added — Logs button opens overlay with Copy, Clear, Close",
        "In-memory log ring buffer (300 lines) — no file permission needed",
        "Manual Elo focus fixed — overlay releases focus after Set/Done",
        "First-move cold-start fix — pending board no longer dispatches before engine boot",
        "Engine hang fixed — UCI reader is non-blocking with real timeouts and auto-restart",
        "Overlay readiness fix — arr=yes instead of arr=no",
        "Home screen fonts enlarged for readability",
        "Build fix — Gradle heap 4g, JitPack for chesslib, useAndroidX, include(:app)"
    )
}
