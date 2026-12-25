package com.abyss.chess

object AppInfo {
    const val VERSION_NAME: String = "V180"

    val whatsNew: List<String> = listOf(
        "Turn gate can no longer freeze — 'Sync turn...' removed; every new position resolves to a side",
        "Coalesced moves handled — both colors moved between frames reuses last reliable side",
        "Animation artifacts rejected — impossible piece counts are ignored before analysis",
        "Status line now shows real board source (Src:AX) instead of hardcoded Cap:OFF",
        "Turn gate bootstrap fix — first board always establishes a baseline",
        "Turn memory only advances on accepted states; label blips reuse last reliable side",
        "Certain mode — same position always gives the same arrow; no wavering",
        "Faster arrow clear — removed the 1-2s delay after your move",
        "Elo/Depth/Think sliders no longer reset the panel, arrow, or scroll position",
        "Preserved v160 color lock, scrollable panel, and arrow geometry"
    )
}
