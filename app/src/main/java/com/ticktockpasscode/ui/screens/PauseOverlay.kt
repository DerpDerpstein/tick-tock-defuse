package com.ticktockpasscode.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ticktockpasscode.model.GameState
import com.ticktockpasscode.ui.components.HazardStripeBar
import com.ticktockpasscode.ui.components.TacticalTvButton
import com.ticktockpasscode.ui.theme.TacticalColors

@Composable
fun PauseOverlay(
    state: GameState,
    onResume: () -> Unit,
    onCountLastGuessCorrect: () -> Unit,
    onRestartRound: () -> Unit,
    onReturnToMainMenu: () -> Unit
) {
    val firstButtonFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            firstButtonFocus.requestFocus()
        } catch (_: Throwable) {
        }
    }

    val overridable = state.lastOverridableGuess

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.84f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 500.dp, max = 660.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(TacticalColors.HudPanel)
                .border(2.5.dp, TacticalColors.HazardAmber, RoundedCornerShape(18.dp)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HazardStripeBar(stripeColor = TacticalColors.HazardAmber)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "MISSION PAUSED",
                    color = TacticalColors.HazardAmber,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 3.sp
                )
                Text(
                    text = "BOMB ${state.currentRound} / ${state.totalRounds}  •  TIMERS FROZEN",
                    color = TacticalColors.TextMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.5.sp
                )

                Spacer(Modifier.height(6.dp))

                TacticalTvButton(
                    text = "RESUME GAME",
                    onClick = onResume,
                    accentColor = TacticalColors.LcdCyan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstButtonFocus)
                )

                if (overridable != null) {
                    val refundAndAward = (-overridable.penaltyApplied) + (overridable.unrevealedUniqueCount * 200)
                    TacticalTvButton(
                        text = "COUNT LAST GUESS AS CORRECT (+$refundAndAward PTS)",
                        onClick = onCountLastGuessCorrect,
                        accentColor = TacticalColors.DefusedGreen,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Awards ${overridable.engineerName} for \"${overridable.phrase}\" & restarts interrupted round",
                        color = TacticalColors.DefusedGreen.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }

                TacticalTvButton(
                    text = "RESTART CURRENT ROUND (NEW PHRASE)",
                    onClick = onRestartRound,
                    accentColor = TacticalColors.HazardAmber,
                    modifier = Modifier.fillMaxWidth()
                )

                TacticalTvButton(
                    text = "MAIN MENU (LOBBY)",
                    onClick = onReturnToMainMenu,
                    accentColor = TacticalColors.DangerRed,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HazardStripeBar(stripeColor = TacticalColors.HazardAmber)
        }
    }
}
