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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ticktockpasscode.model.GameState
import com.ticktockpasscode.model.RoundOutcome
import com.ticktockpasscode.ui.components.EngineerAvatar
import com.ticktockpasscode.ui.components.HazardStripeBar
import com.ticktockpasscode.ui.components.LcdPasscodeBoard
import com.ticktockpasscode.ui.theme.TacticalColors

@Composable
fun RoundResultScreen(state: GameState) {
    val result = state.roundResult ?: return
    val isDefused = result.outcome == RoundOutcome.DEFUSED
    val accent = if (isDefused) TacticalColors.DefusedGreen else TacticalColors.DangerRed

    val headline = if (isDefused) "BOMB DEFUSED!" else "KABOOM! DETONATED!"
    val detail = when (result.outcome) {
        RoundOutcome.DEFUSED ->
            "${result.actingPlayer?.engineer?.displayName} cracked it with ${result.unrevealedUniqueCount} hidden letters!"
        RoundOutcome.EXPLODED_WRONG_GUESS ->
            "${result.actingPlayer?.engineer?.displayName} guessed \"${result.submittedGuess.orEmpty()}\" — WRONG WIRE!"
        RoundOutcome.EXPLODED_TIMEOUT ->
            "${result.actingPlayer?.engineer?.displayName} ran out of time in the 10-second window!"
        RoundOutcome.EXPLODED_AUTO_DETONATE ->
            "Time expired! Final unique letter never reveals — ALL ENGINEERS -200 PTS!"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalColors.ObsidianBg)
    ) {
        HazardStripeBar(stripeColor = accent)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(accent.copy(alpha = 0.12f))
                .padding(horizontal = 42.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            Text(
                text = headline,
                color = accent,
                fontSize = 52.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 4.sp
            )

            // Acting Engineer + Points Badge
            if (result.actingPlayer != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(TacticalColors.HudPanel)
                        .border(2.5.dp, accent, RoundedCornerShape(16.dp))
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EngineerAvatar(engineer = result.actingPlayer.engineer, size = 64.dp)
                    Spacer(Modifier.width(18.dp))
                    Column {
                        Text(
                            text = detail,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        val deltaStr = if (result.pointsDelta >= 0) "+${result.pointsDelta} PTS" else "${result.pointsDelta} PTS"
                        Text(
                            text = "$deltaStr   •   TOTAL: ${result.actingPlayer.score} PTS",
                            color = accent,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(TacticalColors.HudPanel)
                        .border(2.5.dp, accent, RoundedCornerShape(16.dp))
                        .padding(horizontal = 28.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = detail,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${result.pointsDelta} PTS  •  ALL PLAYERS",
                        color = accent,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Full Phrase Revealed in Green (defused) or Red (exploded)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(TacticalColors.HudPanel)
                    .border(2.5.dp, accent, RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                contentAlignment = Alignment.Center
            ) {
                LcdPasscodeBoard(
                    phrase = result.phrase,
                    revealedLetters = result.phrase.filter { it in 'A'..'Z' }.toSet(),
                    overrideColor = accent
                )
            }

            Text(
                text = if (state.currentRound < state.totalRounds) {
                    "ARMING NEXT BOMB (${state.currentRound + 1} / ${state.totalRounds})..."
                } else {
                    "COMPUTING FINAL PODIUM..."
                },
                color = TacticalColors.TextMuted,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp
            )
        }

        HazardStripeBar(stripeColor = accent)
    }
}
