package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V190"

    val instructionsText: String = """
ABYSS CHESS — SETUP INSTRUCTIONS

1. Enable Accessibility
Settings > Accessibility > Abyss Chess > ON

2. Enable Display over other apps
Settings > Apps > Abyss Chess > Display over other apps > Allow

3. Open Abyss Chess and tap START ENGINE

4. Tap SHOW FLOATING PANEL
Allow overlay permission if asked.

5. Open Chess.com, start your game

6. Set your color
Use the COLOR button in the panel if auto color is wrong.
Wait for status to show Play X → Y.

7. Make the suggested move
The arrow clears automatically after the board changes.

8. Settings
Elo/Depth/Think sliders adjust engine strength.
Drag the panel by the title bar. Tap – to minimize.
Tap RESET to start a new game state.
Tap STOP EVERYTHING to shut down all services.
""".trimIndent()

    val whatsNew: List<String> = listOf(
        "Build fix — manual Elo focus check corrected (isFocused)",
        "Setup instructions added at the bottom of the main app screen",
        "Arrow clears immediately on invalid/animation board states — no lingering or duplicate arrows",
        "Engine now evaluates multiple plans (MultiPV 4) at deeper search for a more decisive best move",
        "Manual Elo entry added — type the exact rating instead of slider overshoot",
        "Service now notifies coordinator on ghost positions so the arrow can never be orphaned",
        "Status line shows real board source (Src:AX) instead of hardcoded Cap:OFF",
        "Turn gate can no longer freeze — every position resolves to a side",
        "Certain mode — same position always gives the same arrow; no wavering",
        "Faster arrow clear — removed the 1-2s delay after your move",
        "Elo/Depth/Think sliders no longer reset the panel, arrow, or scroll position",
        "Preserved v160 color lock, scrollable panel, and arrow geometry"
    )
}
