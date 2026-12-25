package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V185"

    val whatsNew: List<String> = listOf(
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
