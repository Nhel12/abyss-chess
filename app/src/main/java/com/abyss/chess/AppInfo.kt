package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V227"

    val instructionsText: String = """
ABYSS CHESS — SETUP

1) Settings > Accessibility > Abyss Chess > ON
2) Settings > Apps > Abyss Chess > Display over other apps > Allow
3) Open Abyss Chess > START ENGINE > SHOW FLOATING PANEL
4) Open Chess.com and start a game
5) Tap COLOR in the panel if auto color is wrong
6) Make the move shown by the arrow — it clears after the board changes
7) Drag panel title to move; – minimizes; RESET new game; STOP shuts down
""".trimIndent()

    val whatsNew: List<String> = listOf(
        "Manual Elo focus fixed — overlay releases focus after Set/Done, Chess.com stays active window",
        "Duplicate arrow fixed — overlay renderer now drops stale setArrow posts with a generation token",
        "Timeout loop fixed — failed position shows Engine timeout instead of retrying Thinking forever",
        "High-depth search deadline extended; bestmove fallback added to candidate parsing",
        "First-move cold-start fix — pending board no longer dispatches before engine boot completes",
        "Diagnostic engine log added — writes UCI traffic to engine.log for hang tracing",
        "Engine hang fixed — UCI reader is non-blocking with real timeouts and auto-restart",
        "Overlay readiness fix — arrow overlay is added proactively, arr=yes instead of arr=no",
        "Home screen fonts enlarged for readability",
        "Build fix — raised Gradle heap to 4g to stop APK packager OOM on native libs",
        "Build fix — added JitPack repository for chesslib dependency",
        "Build fix — added android.useAndroidX=true to gradle.properties",
        "Build fix — restored include(\":app\") so assembleDebug resolves the app module",
        "Sync freeze fixed — arrow restores or re-analyzes when ghost/animation frames end",
        "Arrow clears immediately on invalid/animation board states — no duplicate arrows",
        "Engine evaluates multiple plans (MultiPV 4) at deeper search for a decisive best move",
        "Status line shows real board source (Src:AX) instead of hardcoded Cap:OFF",
        "Turn gate can no longer freeze — every position resolves to a side",
        "Certain mode — same position always gives the same arrow; no wavering"
    )
}
