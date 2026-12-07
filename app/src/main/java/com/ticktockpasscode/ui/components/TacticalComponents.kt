package com.ticktockpasscode.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.ticktockpasscode.R
import com.ticktockpasscode.model.Engineer
import com.ticktockpasscode.ui.theme.TacticalColors

@Composable
fun HazardStripeBar(
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(12.dp),
    stripeColor: Color = TacticalColors.HazardAmber,
    bgColor: Color = TacticalColors.ObsidianBg
) {
    Canvas(modifier = modifier) {
        drawRect(color = bgColor)
        val stripeWidth = 18.dp.toPx()
        val total = size.width + size.height
        var x = -size.height
        while (x < total) {
            val path = Path().apply {
                moveTo(x, size.height)
                lineTo(x + stripeWidth, size.height)
                lineTo(x + stripeWidth + size.height, 0f)
                lineTo(x + size.height, 0f)
                close()
            }
            drawPath(path = path, color = stripeColor)
            x += stripeWidth * 2f
        }
    }
}

@Composable
fun PulsingBombCore(
    secondsRemaining: Int,
    isFinalCountdown: Boolean,
    size: Dp = 156.dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "bombCore")
    val pulseDuration = if (isFinalCountdown) 340 else 950
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(pulseDuration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val coreColor = if (isFinalCountdown) TacticalColors.DangerRed else Color(0xFFFF3D57)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Outer pulsing danger halo behind the cartoon bomb
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxR = this.size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreColor.copy(alpha = if (isFinalCountdown) 0.60f else 0.30f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR * pulse
                ),
                radius = maxR * pulse,
                center = center
            )
        }

        // Cartoon bomb device graphic behind the countdown clock
        Image(
            painter = painterResource(id = R.drawable.cartoon_bomb),
            contentDescription = "Cartoon Bomb",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
        )

        // Centered glowing countdown dial overlay for razor-sharp readability
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val dialR = this.size.minDimension * 0.31f

            drawCircle(
                color = Color(0xD90A0D12),
                radius = dialR,
                center = center
            )
            drawCircle(
                color = if (isFinalCountdown) TacticalColors.DangerRed else TacticalColors.HazardAmber,
                radius = dialR,
                center = center,
                style = Stroke(width = 3.5.dp.toPx())
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = String.format("%02d", secondsRemaining.coerceAtLeast(0)),
                color = if (isFinalCountdown) Color(0xFFFF6B6B) else Color.White,
                fontSize = 36.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = if (isFinalCountdown) "CRITICAL" else "SEC",
                color = if (isFinalCountdown) TacticalColors.DangerRed else TacticalColors.HazardAmber,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.5.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LcdPasscodeBoard(
    phrase: String,
    revealedLetters: Set<Char>,
    lastRevealedLetter: Char? = null,
    overrideColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val words = phrase.split(" ").filter { it.isNotEmpty() }
    val totalChars = phrase.length
    val slotWidth = when {
        totalChars <= 12 -> 56.dp
        totalChars <= 20 -> 46.dp
        else -> 38.dp
    }
    val slotHeight = when {
        totalChars <= 12 -> 72.dp
        totalChars <= 20 -> 60.dp
        else -> 50.dp
    }
    val fontSize = when {
        totalChars <= 12 -> 34.sp
        totalChars <= 20 -> 28.sp
        else -> 22.sp
    }

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(46.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        for (word in words) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (ch in word) {
                    val isLetter = ch in 'A'..'Z'
                    val isShown = !isLetter || ch in revealedLetters
                    val isFresh = isLetter && ch == lastRevealedLetter && overrideColor == null

                    val accent = overrideColor
                        ?: if (isFresh) TacticalColors.HazardAmber else TacticalColors.LcdCyan

                    val borderColor = when {
                        overrideColor != null -> overrideColor
                        isFresh -> TacticalColors.HazardAmber
                        isShown -> TacticalColors.LcdCyan.copy(alpha = 0.85f)
                        else -> TacticalColors.HudBorder
                    }

                    val bgColor = when {
                        overrideColor != null -> overrideColor.copy(alpha = 0.14f)
                        isFresh -> TacticalColors.HazardAmber.copy(alpha = 0.20f)
                        isShown -> Color(0xFF0E2230)
                        else -> Color(0xFF0C111A)
                    }

                    Box(
                        modifier = Modifier
                            .width(slotWidth)
                            .height(slotHeight)
                            .clip(RoundedCornerShape(8.dp))
                            .background(bgColor)
                            .border(
                                width = if (isFresh || overrideColor != null) 2.5.dp else 1.5.dp,
                                color = borderColor,
                                shape = RoundedCornerShape(8.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isShown) ch.toString() else "—",
                            color = if (isShown) accent else TacticalColors.HudBorder.copy(alpha = 0.9f),
                            fontSize = fontSize,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EngineerAvatar(
    engineer: Engineer,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    val color = engineer.composeColor
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val c = Offset(w / 2f, h / 2f)
        val r = minOf(w, h) / 2f

        drawCircle(color = Color(0xFF0E141E), radius = r * 0.96f, center = c)
        drawCircle(
            color = color,
            radius = r * 0.94f,
            center = c,
            style = Stroke(width = r * 0.10f)
        )

        val strokeW = r * 0.11f
        when (engineer) {
            Engineer.WYATT -> {
                // Wire-cutter X blades
                drawLine(color, Offset(w * 0.34f, h * 0.68f), Offset(w * 0.50f, h * 0.46f), strokeW, StrokeCap.Round)
                drawLine(color, Offset(w * 0.66f, h * 0.68f), Offset(w * 0.50f, h * 0.46f), strokeW, StrokeCap.Round)
                drawLine(color, Offset(w * 0.38f, h * 0.28f), Offset(w * 0.60f, h * 0.52f), strokeW, StrokeCap.Round)
                drawLine(color, Offset(w * 0.62f, h * 0.28f), Offset(w * 0.40f, h * 0.52f), strokeW, StrokeCap.Round)
            }
            Engineer.MAYA -> {
                // Microchip square + pins
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.32f, h * 0.32f),
                    size = Size(w * 0.36f, h * 0.36f),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                    style = Stroke(width = strokeW)
                )
                val pins = listOf(0.39f, 0.50f, 0.61f)
                for (p in pins) {
                    drawLine(color, Offset(w * p, h * 0.21f), Offset(w * p, h * 0.32f), strokeW * 0.7f, StrokeCap.Round)
                    drawLine(color, Offset(w * p, h * 0.68f), Offset(w * p, h * 0.79f), strokeW * 0.7f, StrokeCap.Round)
                    drawLine(color, Offset(w * 0.21f, h * p), Offset(w * 0.32f, h * p), strokeW * 0.7f, StrokeCap.Round)
                    drawLine(color, Offset(w * 0.68f, h * p), Offset(w * 0.79f, h * p), strokeW * 0.7f, StrokeCap.Round)
                }
            }
            Engineer.CHLOE -> {
                // Circuit breaker toggle
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.34f, h * 0.24f),
                    size = Size(w * 0.32f, h * 0.52f),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                    style = Stroke(width = strokeW)
                )
                drawRect(
                    color = color,
                    topLeft = Offset(w * 0.41f, h * 0.33f),
                    size = Size(w * 0.18f, h * 0.18f)
                )
            }
            Engineer.VINCE -> {
                // Lightning bolt
                val bolt = Path().apply {
                    moveTo(w * 0.55f, h * 0.20f)
                    lineTo(w * 0.30f, h * 0.53f)
                    lineTo(w * 0.48f, h * 0.53f)
                    lineTo(w * 0.43f, h * 0.80f)
                    lineTo(w * 0.70f, h * 0.46f)
                    lineTo(w * 0.52f, h * 0.46f)
                    close()
                }
                drawPath(bolt, color = color)
            }
            Engineer.FELIX -> {
                // Fuse flame
                val flame = Path().apply {
                    moveTo(w * 0.50f, h * 0.22f)
                    cubicTo(w * 0.68f, h * 0.40f, w * 0.72f, h * 0.68f, w * 0.50f, h * 0.78f)
                    cubicTo(w * 0.28f, h * 0.68f, w * 0.32f, h * 0.40f, w * 0.50f, h * 0.22f)
                    close()
                }
                drawPath(flame, color = color)
                drawCircle(color = Color(0xFF0E141E), radius = r * 0.18f, center = Offset(w * 0.50f, h * 0.60f))
            }
            Engineer.HANNAH -> {
                // Hazmat tactical shield
                val shield = Path().apply {
                    moveTo(w * 0.50f, h * 0.22f)
                    lineTo(w * 0.73f, h * 0.32f)
                    lineTo(w * 0.73f, h * 0.53f)
                    cubicTo(w * 0.73f, h * 0.68f, w * 0.60f, h * 0.76f, w * 0.50f, h * 0.80f)
                    cubicTo(w * 0.40f, h * 0.76f, w * 0.27f, h * 0.68f, w * 0.27f, h * 0.53f)
                    lineTo(w * 0.27f, h * 0.32f)
                    close()
                }
                drawPath(shield, color = color, style = Stroke(width = strokeW))
                drawCircle(color = color, radius = r * 0.18f, center = Offset(w * 0.50f, h * 0.51f))
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TacticalTvButton(
    text: String,
    onClick: () -> Unit,
    accentColor: Color = TacticalColors.LcdCyan,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = ButtonDefaults.colors(
            containerColor = accentColor.copy(alpha = 0.20f),
            contentColor = TacticalColors.TextPrimary,
            focusedContainerColor = accentColor,
            focusedContentColor = TacticalColors.ObsidianBg,
            disabledContainerColor = TacticalColors.HudPanel,
            disabledContentColor = TacticalColors.TextMuted.copy(alpha = 0.45f)
        ),
        border = ButtonDefaults.border(
            border = androidx.tv.material3.Border(
                border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(10.dp)
            ),
            focusedBorder = androidx.tv.material3.Border(
                border = BorderStroke(3.dp, Color.White),
                shape = RoundedCornerShape(10.dp)
            )
        ),
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp))
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Black,
            fontSize = 15.sp,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
