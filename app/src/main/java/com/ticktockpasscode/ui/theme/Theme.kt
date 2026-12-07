package com.ticktockpasscode.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object TacticalColors {
    val ObsidianBg = Color(0xFF0A0D12)
    val HudPanel = Color(0xFF121822)
    val HudPanelElevated = Color(0xFF1A2332)
    val HudBorder = Color(0xFF283548)
    val TextPrimary = Color(0xFFF0F6FC)
    val TextMuted = Color(0xFF8B9BB4)
    val LcdCyan = Color(0xFF00E5FF)
    val HazardAmber = Color(0xFFFFB300)
    val DangerRed = Color(0xFFFF1744)
    val DefusedGreen = Color(0xFF00E676)
}

private val TacticalDarkScheme = darkColorScheme(
    primary = TacticalColors.LcdCyan,
    secondary = TacticalColors.HazardAmber,
    tertiary = TacticalColors.DefusedGreen,
    background = TacticalColors.ObsidianBg,
    surface = TacticalColors.HudPanel,
    error = TacticalColors.DangerRed,
    onPrimary = TacticalColors.ObsidianBg,
    onBackground = TacticalColors.TextPrimary,
    onSurface = TacticalColors.TextPrimary
)

@Composable
fun TickTockTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TacticalDarkScheme,
        content = content
    )
}
