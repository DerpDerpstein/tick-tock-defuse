package com.ticktockpasscode

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import com.ticktockpasscode.game.GameController
import com.ticktockpasscode.model.GamePhase
import com.ticktockpasscode.ui.screens.ActiveRoundScreen
import com.ticktockpasscode.ui.screens.BuzzOverlay
import com.ticktockpasscode.ui.screens.LobbyScreen
import com.ticktockpasscode.ui.screens.PodiumScreen
import com.ticktockpasscode.ui.screens.RoundResultScreen
import com.ticktockpasscode.ui.theme.TacticalColors
import com.ticktockpasscode.ui.theme.TickTockTheme
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private lateinit var gameController: GameController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Prevent Chromecast Ambient Mode / screensaver while playing
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        gameController = GameController(applicationContext)
        gameController.start()

        setContent {
            TickTockTheme {
                TickTockApp(controller = gameController)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::gameController.isInitialized) {
            gameController.stop()
        }
    }
}

@Composable
private fun TickTockApp(controller: GameController) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val state by controller.state.collectAsState()

    val shakeX = remember { Animatable(0f) }
    val shakeY = remember { Animatable(0f) }
    val redFlashAlpha = remember { Animatable(0f) }

    // Damped high-impact screen shake + red flash on every explosion
    LaunchedEffect(state.explosionTriggerCount) {
        if (state.explosionTriggerCount > 0) {
            redFlashAlpha.snapTo(0.75f)
            val offsets = listOf(
                36f to -22f,
                -34f to 20f,
                28f to 18f,
                -24f to -16f,
                18f to 12f,
                -14f to -8f,
                8f to 6f,
                -4f to -3f,
                0f to 0f
            )
            for ((dx, dy) in offsets) {
                shakeX.animateTo(dx, animationSpec = tween(durationMillis = 48))
                shakeY.snapTo(dy)
            }
            redFlashAlpha.animateTo(0f, animationSpec = tween(durationMillis = 420))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TacticalColors.ObsidianBg)
            .offset { IntOffset(shakeX.value.roundToInt(), shakeY.value.roundToInt()) }
    ) {
        when (state.phase) {
            GamePhase.LOBBY -> LobbyScreen(
                state = state,
                onSelectRounds = { controller.setTotalRounds(it) },
                onStartGame = { controller.startMatch() }
            )
            GamePhase.ACTIVE_ROUND -> ActiveRoundScreen(state = state)
            GamePhase.BUZZ_LOCK -> BuzzOverlay(state = state)
            GamePhase.ROUND_RESULT -> RoundResultScreen(state = state)
            GamePhase.PODIUM -> PodiumScreen(
                state = state,
                onPlayAgain = { controller.startMatch() },
                onReturnLobby = { controller.returnToLobby() }
            )
        }

        if (redFlashAlpha.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(TacticalColors.DangerRed.copy(alpha = redFlashAlpha.value))
            )
        }
    }
}
