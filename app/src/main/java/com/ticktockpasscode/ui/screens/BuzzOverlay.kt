package com.ticktockpasscode.ui.screens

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
import com.ticktockpasscode.ui.components.EngineerAvatar
import com.ticktockpasscode.ui.components.HazardStripeBar
import com.ticktockpasscode.ui.components.LcdPasscodeBoard
import com.ticktockpasscode.ui.theme.TacticalColors

@Composable
fun BuzzOverlay(state: GameState) {
    val player = state.buzzedPlayer ?: return
    val engColor = player.engineer.composeColor
    val fraction = (state.buzzRemainingMs.toFloat() / state.buzzTotalMs.toFloat()).coerceIn(0f, 1f)
    val secFormatted = String.format("%.1fs", state.buzzRemainingMs / 1000f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalColors.ObsidianBg)
    ) {
        HazardStripeBar(stripeColor = engColor)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(engColor.copy(alpha = 0.12f))
                .padding(horizontal = 44.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            // Top Engineer Flash Banner
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(TacticalColors.HudPanel)
                    .border(3.dp, engColor, RoundedCornerShape(18.dp))
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EngineerAvatar(engineer = player.engineer, size = 84.dp)
                Spacer(Modifier.width(22.dp))
                Column {
                    Text(
                        text = "AUDIO MUTED • TIMER FROZEN",
                        color = engColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = player.engineer.displayName.uppercase(),
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "SPEAK OR ENTER THE PASSCODE NOW!",
                        color = TacticalColors.TextMuted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Shrinking 6-Second Progress Bar
            Column(
                modifier = Modifier.fillMaxWidth(0.82f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "10-SECOND VOICE WINDOW",
                        color = TacticalColors.TextMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = secFormatted,
                        color = if (fraction < 0.35f) TacticalColors.DangerRed else engColor,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TacticalColors.HudPanel)
                        .border(2.dp, engColor.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .background(if (fraction < 0.30f) TacticalColors.DangerRed else engColor)
                    )
                }
            }

            // Keep Passcode Visible while Buzzing
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(TacticalColors.HudPanel.copy(alpha = 0.92f))
                    .border(1.5.dp, engColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                LcdPasscodeBoard(
                    phrase = state.currentPhrase,
                    revealedLetters = state.revealedLetters,
                    lastRevealedLetter = null
                )
            }
        }

        HazardStripeBar(stripeColor = engColor)
    }
}
