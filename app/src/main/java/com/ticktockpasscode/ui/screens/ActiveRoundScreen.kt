package com.ticktockpasscode.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ticktockpasscode.model.GameState
import com.ticktockpasscode.ui.components.EngineerAvatar
import com.ticktockpasscode.ui.components.HazardStripeBar
import com.ticktockpasscode.ui.components.LcdPasscodeBoard
import com.ticktockpasscode.ui.components.PulsingBombCore
import com.ticktockpasscode.ui.theme.TacticalColors

@Composable
fun ActiveRoundScreen(state: GameState) {
    val potentialPoints = state.unrevealedUniqueCount * 200
    val dangerBorder by animateColorAsState(
        targetValue = if (state.isFinalCountdown) TacticalColors.DangerRed else TacticalColors.HudBorder,
        label = "dangerBorder"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalColors.ObsidianBg)
    ) {
        HazardStripeBar(
            stripeColor = if (state.isFinalCountdown) TacticalColors.DangerRed else TacticalColors.HazardAmber
        )

        // Top Tactical HUD Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TacticalColors.HudPanel)
                .padding(horizontal = 32.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                HudTag(
                    label = "BOMB",
                    value = "${state.currentRound} / ${state.totalRounds}",
                    accent = TacticalColors.LcdCyan
                )
                HudTag(
                    label = "SECTOR",
                    value = state.currentCategory.uppercase(),
                    accent = TacticalColors.HazardAmber
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                HudTag(
                    label = "HIDDEN LETTERS",
                    value = "${state.unrevealedUniqueCount}",
                    accent = if (state.isFinalCountdown) TacticalColors.DangerRed else TacticalColors.TextPrimary
                )
                HudTag(
                    label = "DEFUSAL BOUNTY",
                    value = "+$potentialPoints PTS",
                    accent = TacticalColors.DefusedGreen
                )
            }
        }

        // Center Bomb Core + LCD Passcode Display
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 36.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                PulsingBombCore(
                    secondsRemaining = state.totalSecondsRemaining,
                    isFinalCountdown = state.isFinalCountdown,
                    size = 172.dp
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (state.isFinalCountdown) {
                            "FINAL COUNTDOWN — AUTO-DETONATION IMMINENT!"
                        } else {
                            "NEXT LETTER REVEAL IN ${state.secondsUntilNextReveal}s"
                        },
                        color = if (state.isFinalCountdown) TacticalColors.DangerRed else TacticalColors.HazardAmber,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = "Last unique letter NEVER reveals • Buzz in on your phone to solve!",
                        color = TacticalColors.TextMuted,
                        fontSize = 14.sp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(TacticalColors.HudPanel)
                    .border(2.dp, dangerBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                contentAlignment = Alignment.Center
            ) {
                LcdPasscodeBoard(
                    phrase = state.currentPhrase,
                    revealedLetters = state.revealedLetters,
                    lastRevealedLetter = state.lastRevealedLetter
                )
            }
        }

        // Bottom Live Scoreboard Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TacticalColors.HudPanel)
                .padding(horizontal = 28.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val sorted = state.players.sortedByDescending { it.score }
            for (p in sorted) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(TacticalColors.ObsidianBg)
                        .border(1.5.dp, p.engineer.composeColor.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EngineerAvatar(engineer = p.engineer, size = 30.dp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = p.engineer.shortName.uppercase(),
                            color = p.engineer.composeColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "${p.score} PTS",
                            color = if (p.score >= 0) Color.White else TacticalColors.DangerRed,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        HazardStripeBar(
            stripeColor = if (state.isFinalCountdown) TacticalColors.DangerRed else TacticalColors.HazardAmber
        )
    }
}

@Composable
private fun HudTag(label: String, value: String, accent: Color) {
    Column {
        Text(
            text = label,
            color = TacticalColors.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.2.sp
        )
        Text(
            text = value,
            color = accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
    }
}
