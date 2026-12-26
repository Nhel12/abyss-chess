package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V240"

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
        "Arrow no longer replays the old move on the new board — lastMove/lastFen cleared on new signature",
        "Stockfish bestmove is now authoritative — fixes wrong/indecisive arrow when MultiPV cutoffs are unsorted",
        "Stable-gate raised to 250ms — animation flicker no longer clears/redraws the arrow",
        "Thinking... loop fixed — generation no longer increments while busy; running search is not killed",
        "Candidate scores no longer mix depths — cleared per depth and overwritten",
        "Mate scores parsed and converted to cp so antiMiss sees forced mates",
        "Accessibility service no longer spams force re-analysis while engine is busy",
        "Engine Log popup added — Logs button opens overlay with Copy, Clear, Close",
        "In-memory log ring buffer (300 lines) — no file permission needed to read it",
        "Arrow wavering fixed — side-to-move locked to placement; flickering turn label can't flip the FEN",
        "Move cached per FEN — same position always shows the same arrow",
        "Manual Elo focus fixed — overlay releases focus after Set/Done, Chess.com stays active window",
        "Duplicate arrow fixed — overlay renderer drops stale setArrow posts with a generation token",
        "First-move cold-start fix — pending board no longer dispatches before engine boot completes",
        "Engine hang fixed — UCI reader is non-blocking with real timeouts and auto-restart",
        "Overlay readiness fix — arrow overlay is added proactively, arr=yes instead of arr=no",
        "Home screen fonts enlarged for readability",
        "Build fix — raised Gradle heap to 4g to stop APK packager OOM on native libs",
        "Build fix — added JitPack repository for chesslib dependency",
        "Build fix — added android.useAndroidX=true to gradle.properties",
        "Build fix — restored include(\":app\") so assembleDebug resolves the app module",
        "Sync freeze fixed — arrow restores or re-analyzes when ghost/animation frames end",
        "Status line shows real board source (Src:AX) instead of hardcoded Cap:OFF",
        "Turn gate can no longer freeze — every position resolves to a side"
    )
}
