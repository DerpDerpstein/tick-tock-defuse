package com.ticktockpasscode.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ticktockpasscode.model.Engineer
import com.ticktockpasscode.model.GameState
import com.ticktockpasscode.server.NetworkUtils
import com.ticktockpasscode.ui.components.EngineerAvatar
import com.ticktockpasscode.ui.components.HazardStripeBar
import com.ticktockpasscode.ui.components.TacticalTvButton
import com.ticktockpasscode.ui.theme.TacticalColors

@Composable
fun LobbyScreen(
    state: GameState,
    onSelectRounds: (Int) -> Unit,
    onStartGame: () -> Unit
) {
    val qrBitmap = remember(state.serverUrl) {
        if (state.serverUrl.isNotBlank()) {
            NetworkUtils.generateQrBitmap(state.serverUrl, 480)?.asImageBitmap()
        } else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalColors.ObsidianBg)
    ) {
        HazardStripeBar()

        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 36.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "TICK TOCK DEFUSE",
                    color = TacticalColors.LcdCyan,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 3.sp
                )
                Text(
                    text = "TACTICAL BOMB DEFUSAL PARTY PROTOCOL • 2–6 ENGINEERS",
                    color = TacticalColors.TextMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.5.sp
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(TacticalColors.HudPanel)
                    .border(1.5.dp, TacticalColors.HazardAmber, RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "${state.players.count { it.connected }} / 6 JOINED",
                    color = TacticalColors.HazardAmber,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Main Split: Left QR + URL, Right 6 Engineers Roster
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 36.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            // Left QR Panel
            Column(
                modifier = Modifier
                    .weight(0.41f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(TacticalColors.HudPanel)
                    .border(2.dp, TacticalColors.LcdCyan.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "SCAN TO JOIN ON WI-FI",
                    color = TacticalColors.LcdCyan,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.5.sp
                )
                Spacer(Modifier.height(12.dp))

                if (qrBitmap != null) {
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "Join QR Code",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                val displayUrl = state.serverUrl.ifBlank { "Starting server..." }
                val urlFontSize = when {
                    displayUrl.length >= 26 -> 13.5.sp
                    displayUrl.length >= 22 -> 15.sp
                    else -> 16.5.sp
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(TacticalColors.ObsidianBg)
                        .border(1.5.dp, TacticalColors.HazardAmber, RoundedCornerShape(8.dp))
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = displayUrl,
                        color = TacticalColors.HazardAmber,
                        fontSize = urlFontSize,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "No app install needed • Open in phone browser",
                    color = TacticalColors.TextMuted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }

            // Right 6 Engineers Roster (2 rows of 3)
            Column(
                modifier = Modifier
                    .weight(0.59f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val rows = Engineer.entries.chunked(3)
                for (rowEngineers in rows) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        for (eng in rowEngineers) {
                            val player = state.players.firstOrNull { it.connected && it.engineer == eng }
                            val isJoined = player != null
                            val borderColor = if (isJoined) eng.composeColor else TacticalColors.HudBorder
                            val bg = if (isJoined) {
                                eng.composeColor.copy(alpha = 0.14f)
                            } else {
                                TacticalColors.HudPanel
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(bg)
                                    .border(
                                        width = if (isJoined) 2.5.dp else 1.dp,
                                        color = borderColor,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                EngineerAvatar(engineer = eng, size = 56.dp)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = eng.displayName,
                                    color = if (isJoined) Color.White else TacticalColors.TextMuted,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = when {
                                        player?.isHost == true -> "HOST • READY"
                                        isJoined -> "LOCKED IN"
                                        else -> "OPEN SLOT"
                                    },
                                    color = if (isJoined) eng.composeColor else TacticalColors.TextMuted.copy(alpha = 0.6f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 1.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Controls Bar (TV Remote D-pad focusable)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TacticalColors.HudPanel)
                .padding(horizontal = 36.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "BOMBS:",
                    color = TacticalColors.TextMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                for (r in listOf(5, 10, 15, 20)) {
                    TacticalTvButton(
                        text = "$r",
                        onClick = { onSelectRounds(r) },
                        accentColor = if (state.totalRounds == r) TacticalColors.HazardAmber else TacticalColors.HudBorder
                    )
                }
            }

            TacticalTvButton(
                text = if (state.canStartGame) {
                    "START MISSION (${state.totalRounds} BOMBS)"
                } else {
                    "NEED 2+ ENGINEERS TO START"
                },
                onClick = onStartGame,
                enabled = state.canStartGame,
                accentColor = TacticalColors.DefusedGreen
            )
        }

        HazardStripeBar()
    }
}
