package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V174"

    val whatsNew: List<String> = listOf(
        "Turn gate bootstrap fix — 'Sync turn...' no longer freezes on first frame",
        "Turn memory only advances on accepted states; label blips reuse last reliable side",
        "Turn gate — no arrow on opponent's turn; no ghost arrow when playing Black",
        "Certain mode — same position always gives the same arrow; no wavering",
        "Faster arrow clear — removed the 1-2s delay after your move",
        "Elo/Depth/Think sliders no longer reset the panel, arrow, or scroll position",
        "Preserved v160 color lock, scrollable panel, and arrow geometry"
    )
}
