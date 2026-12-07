package com.ticktockpasscode.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ticktockpasscode.model.GameState
import com.ticktockpasscode.model.PlayerState
import com.ticktockpasscode.ui.components.EngineerAvatar
import com.ticktockpasscode.ui.components.HazardStripeBar
import com.ticktockpasscode.ui.components.TacticalTvButton
import com.ticktockpasscode.ui.theme.TacticalColors

@Composable
fun PodiumScreen(
    state: GameState,
    onPlayAgain: () -> Unit,
    onReturnLobby: () -> Unit
) {
    val ranked = state.players.sortedByDescending { it.score }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalColors.ObsidianBg)
    ) {
        HazardStripeBar(stripeColor = TacticalColors.HazardAmber)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 40.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "MISSION COMPLETE",
                    color = TacticalColors.HazardAmber,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 4.sp
                )
                Text(
                    text = "FINAL BOMB SQUAD LEADERBOARD",
                    color = TacticalColors.TextMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp
                )
            }

            // Podium for top 3 (2nd - 1st - 3rd visual layout)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.Bottom
            ) {
                if (ranked.size >= 2) {
                    PodiumPillar(
                        rank = 2,
                        player = ranked[1],
                        pillarHeight = 128.dp,
                        medalColor = Color(0xFFC0C8D4)
                    )
                }
                if (ranked.isNotEmpty()) {
                    PodiumPillar(
                        rank = 1,
                        player = ranked[0],
                        pillarHeight = 166.dp,
                        medalColor = TacticalColors.HazardAmber
                    )
                }
                if (ranked.size >= 3) {
                    PodiumPillar(
                        rank = 3,
                        player = ranked[2],
                        pillarHeight = 104.dp,
                        medalColor = Color(0xFFCD7F32)
                    )
                }
            }

            // Remaining Engineers (4th - 6th)
            if (ranked.size > 3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)
                ) {
                    for (idx in 3 until ranked.size) {
                        val p = ranked[idx]
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(TacticalColors.HudPanel)
                                .border(1.5.dp, p.engineer.composeColor.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "#${idx + 1}",
                                color = TacticalColors.TextMuted,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(Modifier.width(8.dp))
                            EngineerAvatar(engineer = p.engineer, size = 32.dp)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = p.engineer.shortName.uppercase(),
                                    color = p.engineer.composeColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${p.score} PTS (${p.defusals}D / ${p.explosions}E)",
                                    color = if (p.score >= 0) Color.White else TacticalColors.DangerRed,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }

            // Action Buttons (TV D-pad focusable)
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TacticalTvButton(
                    text = "PLAY AGAIN",
                    onClick = onPlayAgain,
                    accentColor = TacticalColors.DefusedGreen
                )
                TacticalTvButton(
                    text = "RETURN TO LOBBY",
                    onClick = onReturnLobby,
                    accentColor = TacticalColors.LcdCyan
                )
            }
        }

        HazardStripeBar(stripeColor = TacticalColors.HazardAmber)
    }
}

@Composable
private fun PodiumPillar(
    rank: Int,
    player: PlayerState,
    pillarHeight: Dp,
    medalColor: Color
) {
    val engColor = player.engineer.composeColor
    Column(
        modifier = Modifier.width(220.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        EngineerAvatar(engineer = player.engineer, size = if (rank == 1) 76.dp else 62.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = player.engineer.displayName,
            color = Color.White,
            fontSize = if (rank == 1) 17.sp else 14.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pillarHeight)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(engColor.copy(alpha = 0.18f))
                .border(
                    width = 2.5.dp,
                    color = medalColor,
                    shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
                )
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "#$rank",
                    color = medalColor,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "${player.score} PTS",
                    color = if (player.score >= 0) Color.White else TacticalColors.DangerRed,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "${player.defusals} DEFUSED • ${player.explosions} BLOWN",
                    color = TacticalColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}
