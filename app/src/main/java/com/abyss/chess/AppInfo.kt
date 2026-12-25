package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V172"

    val whatsNew: List<String> = listOf(
        "Turn gate — no arrow on opponent's turn; no ghost arrow when playing Black",
        "Certain mode — same position always gives the same arrow; no wavering",
        "Faster arrow clear — removed the 1-2s delay after your move",
        "Elo/Depth/Think sliders no longer reset the panel, arrow, or scroll position",
        "Turn memory fix — 'Sync turn...' no longer freezes for the rest of the turn",
        "Preserved v160 color lock, scrollable panel, and arrow geometry"
    )
}
