package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V212"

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
        "Build fix — raised Gradle heap to 4g to stop APK packager OOM on native libs",
        "Build fix — added JitPack repository for chesslib dependency",
        "Build fix — added android.useAndroidX=true to gradle.properties",
        "Build fix — restored include(\":app\") so assembleDebug resolves the app module",
        "Build fix — removed rate-limited plugin portal, Google Maven mirror first, Gradle retries enabled",
        "Sync freeze fixed — arrow restores or re-analyzes when ghost/animation frames end",
        "Home screen: instructions pinned at bottom; options section no longer scrollable",
        "Arrow clears immediately on invalid/animation board states — no duplicate arrows",
        "Engine evaluates multiple plans (MultiPV 4) at deeper search for a decisive best move",
        "Manual Elo entry added — type the exact rating instead of slider overshoot",
        "Service notifies coordinator on ghost positions so arrows can never be orphaned",
        "Status line shows real board source (Src:AX) instead of hardcoded Cap:OFF",
        "Turn gate can no longer freeze — every position resolves to a side",
        "Certain mode — same position always gives the same arrow; no wavering",
        "Faster arrow clear — removed the 1-2s delay after your move",
        "Elo/Depth/Think sliders no longer reset the panel, arrow, or scroll position",
        "Preserved v160 color lock, scrollable panel, and arrow geometry"
    )
}
