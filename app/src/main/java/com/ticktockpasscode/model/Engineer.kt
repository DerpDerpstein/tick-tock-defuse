package com.ticktockpasscode.model

import androidx.compose.ui.graphics.Color

enum class Engineer(
    val id: String,
    val displayName: String,
    val shortName: String,
    val callsign: String,
    val hexColor: String,
    val colorLong: Long,
    val badgeIcon: String
) {
    WYATT(
        id = "wyatt",
        displayName = "Wire-Cutter Wyatt",
        shortName = "Wyatt",
        callsign = "SNIP-01",
        hexColor = "#00E5FF",
        colorLong = 0xFF00E5FF,
        badgeIcon = "pliers"
    ),
    MAYA(
        id = "maya",
        displayName = "Microchip Maya",
        shortName = "Maya",
        callsign = "CHIP-02",
        hexColor = "#FFB300",
        colorLong = 0xFFFFB300,
        badgeIcon = "chip"
    ),
    CHLOE(
        id = "chloe",
        displayName = "Circuit-Breaker Chloe",
        shortName = "Chloe",
        callsign = "GRID-03",
        hexColor = "#00E676",
        colorLong = 0xFF00E676,
        badgeIcon = "breaker"
    ),
    VINCE(
        id = "vince",
        displayName = "Voltage Vince",
        shortName = "Vince",
        callsign = "VOLT-04",
        hexColor = "#D500F9",
        colorLong = 0xFFD500F9,
        badgeIcon = "bolt"
    ),
    FELIX(
        id = "felix",
        displayName = "Fuse-Master Felix",
        shortName = "Felix",
        callsign = "FUSE-05",
        hexColor = "#FF1744",
        colorLong = 0xFFFF1744,
        badgeIcon = "flame"
    ),
    HANNAH(
        id = "hannah",
        displayName = "Hazmat Hannah",
        shortName = "Hannah",
        callsign = "HAZM-06",
        hexColor = "#2979FF",
        colorLong = 0xFF2979FF,
        badgeIcon = "shield"
    );

    val composeColor: Color
        get() = Color(colorLong)

    companion object {
        fun fromId(id: String?): Engineer? = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}
