package com.ticktockpasscode.game

import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager
import com.ticktockpasscode.audio.SoundEngine
import com.ticktockpasscode.model.Engineer
import com.ticktockpasscode.model.FuzzyMatcher
import com.ticktockpasscode.model.GamePhase
import com.ticktockpasscode.model.GameState
import com.ticktockpasscode.model.OverridableGuess
import com.ticktockpasscode.model.PhraseBank
import com.ticktockpasscode.model.PhraseEntry
import com.ticktockpasscode.model.PlayerState
import com.ticktockpasscode.model.RoundOutcome
import com.ticktockpasscode.model.RoundResult
import com.ticktockpasscode.server.GameServer
import com.ticktockpasscode.server.GameServerListener
import com.ticktockpasscode.server.NetworkUtils
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class GameController(private val appContext: Context) : GameServerListener {

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> }
    )
    private val phraseBank = PhraseBank.loadFromAssets(appContext)
    private val soundEngine = SoundEngine(appContext)
    private val gameServer = GameServer(appContext, httpPort = 8080, httpsPort = 8444, listener = this)
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var keepaliveJob: Job? = null

    private val _state = MutableStateFlow(GameState())
    val state: StateFlow<GameState> = _state.asStateFlow()

    private val lock = Any()

    // Active round internals
    private var matchPhrases: List<PhraseEntry> = emptyList()
    private var remainingUniqueLetters: MutableList<Char> = mutableListOf()
    private var roundJob: Job? = null
    private var buzzJob: Job? = null
    private var transitionJob: Job? = null

    private fun broadcastAll(message: JSONObject) {
        gameServer.broadcast(message)
    }

    private fun sendToClient(clientId: String, message: JSONObject) {
        gameServer.sendTo(clientId, message)
    }

    private fun acquirePowerAndWifiLocks() {
        try {
            if (wifiLock == null) {
                val wm = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "TickTockDefuse:LanServer")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        } catch (_: Throwable) {
        }
        try {
            if (wakeLock == null) {
                val pm = appContext.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TickTockDefuse:ServerWake")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L) // 4h max safety timeout
            }
        } catch (_: Throwable) {
        }
    }

    private fun releasePowerAndWifiLocks() {
        try {
            wifiLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {
        }
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {
        }
    }

    private fun refreshLocalUrl() {
        val ip = NetworkUtils.getLocalIpv4Address(appContext)
        val url = "http://$ip:8080"
        synchronized(lock) {
            if (_state.value.serverUrl != url) {
                _state.value = _state.value.copy(serverUrl = url)
            }
        }
    }

    /**
     * Sends a 1-byte UDP keepalive to the router gateway every 2 seconds while foregrounded
     * so Chromecast's Wi-Fi chipset never enters 802.11 power-save sleep and drops inbound
     * TCP SYNs from phones, while also keeping the Lobby IP refreshed and server healthy.
     */
    private fun startNetworkKeepalive() {
        keepaliveJob?.cancel()
        keepaliveJob = scope.launch(Dispatchers.IO) {
            val payload = byteArrayOf(0x54)
            var tickCount = 0
            try {
                DatagramSocket().use { udp ->
                    while (isActive) {
                        try {
                            val gw = NetworkUtils.getGatewayIpv4Address(appContext)
                            if (!gw.isNullOrBlank()) {
                                val addr = InetAddress.getByName(gw)
                                udp.send(DatagramPacket(payload, payload.size, addr, 9))
                            }
                        } catch (_: Throwable) {
                        }

                        tickCount++
                        if (tickCount % 2 == 0) {
                            refreshLocalUrl()
                            if (!gameServer.isRunning) {
                                try {
                                    gameServer.startServer()
                                } catch (_: Throwable) {
                                }
                            }
                        }
                        delay(2000L)
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun start() {
        acquirePowerAndWifiLocks()
        refreshLocalUrl()
        scope.launch(Dispatchers.IO) {
            try {
                gameServer.startServer()
            } catch (_: Throwable) {
            }
            refreshLocalUrl()
        }
        startNetworkKeepalive()
        scope.launch {
            soundEngine.playLobbyMusic()
        }
    }

    fun stop() {
        keepaliveJob?.cancel()
        roundJob?.cancel()
        buzzJob?.cancel()
        transitionJob?.cancel()
        soundEngine.release()
        releasePowerAndWifiLocks()
        try {
            gameServer.stopServer()
        } catch (_: Throwable) {
        }
        scope.cancel()
    }

    fun onAppBackgrounded() {
        keepaliveJob?.cancel()
        releasePowerAndWifiLocks()
        soundEngine.muteAll()
    }

    fun onAppForegrounded() {
        acquirePowerAndWifiLocks()
        refreshLocalUrl()
        scope.launch(Dispatchers.IO) {
            if (!gameServer.isRunning) {
                try {
                    gameServer.startServer()
                } catch (_: Throwable) {
                }
            }
        }
        startNetworkKeepalive()

        val phase = synchronized(lock) { _state.value.phase }
        val paused = synchronized(lock) { _state.value.isPaused }
        if (paused) return
        soundEngine.unmute()
        when (phase) {
            GamePhase.LOBBY -> scope.launch { soundEngine.playLobbyMusic() }
            GamePhase.PODIUM -> scope.launch { soundEngine.playMissionCompleteMusic() }
            GamePhase.ACTIVE_ROUND -> {
                val secs = synchronized(lock) { _state.value.totalSecondsRemaining }
                scope.launch { soundEngine.startRoundMusic(secs, advanceTrack = false) }
            }
            else -> Unit
        }
    }

    // --- TV Remote or Host Phone Actions ---

    fun setTotalRounds(rounds: Int) {
        val clamped = rounds.coerceIn(3, 25)
        synchronized(lock) {
            if (_state.value.phase != GamePhase.LOBBY) return
            _state.value = _state.value.copy(totalRounds = clamped)
        }
        broadcastStateSync()
    }

    fun startMatch() {
        synchronized(lock) {
            val s = _state.value
            if (s.phase != GamePhase.LOBBY && s.phase != GamePhase.PODIUM) return
            val activePlayers = s.players.filter { it.connected }
            if (activePlayers.isEmpty()) return

            val resetPlayers = activePlayers.map {
                it.copy(score = 0, defusals = 0, explosions = 0)
            }
            matchPhrases = phraseBank.drawRandomSet(s.totalRounds)
            _state.value = s.copy(
                isPaused = false,
                players = resetPlayers,
                currentRound = 0,
                roundResult = null,
                buzzedPlayer = null,
                lastOverridableGuess = null
            )
        }
        startNextRound()
    }

    fun togglePause() {
        val paused = synchronized(lock) { _state.value.isPaused }
        if (paused) resumeGame() else pauseGame()
    }

    fun pauseGame() {
        var didPause = false
        synchronized(lock) {
            val s = _state.value
            val canPause = s.phase == GamePhase.ACTIVE_ROUND ||
                s.phase == GamePhase.BUZZ_LOCK ||
                s.phase == GamePhase.ROUND_RESULT
            if (!canPause || s.isPaused) return
            roundJob?.cancel()
            buzzJob?.cancel()
            transitionJob?.cancel()
            soundEngine.muteAll()
            _state.value = s.copy(isPaused = true)
            didPause = true
        }
        if (didPause) {
            broadcastStateSync()
        }
    }

    fun resumeGame() {
        val phaseToResume: GamePhase
        val activeBuzzed: PlayerState?
        val remainingBuzzMs: Long
        synchronized(lock) {
            val s = _state.value
            if (!s.isPaused) return
            phaseToResume = s.phase
            activeBuzzed = s.buzzedPlayer
            remainingBuzzMs = s.buzzRemainingMs
            _state.value = s.copy(isPaused = false)
        }
        broadcastStateSync()

        when (phaseToResume) {
            GamePhase.ACTIVE_ROUND -> {
                soundEngine.unmute()
                soundEngine.startRoundMusic(_state.value.totalSecondsRemaining, advanceTrack = false)
                launchRoundLoop()
            }
            GamePhase.BUZZ_LOCK -> {
                val p = activeBuzzed
                if (p != null && remainingBuzzMs > 200L) {
                    launchBuzzWindow(p, durationMs = remainingBuzzMs)
                } else {
                    restartCurrentRound()
                }
            }
            GamePhase.ROUND_RESULT -> {
                soundEngine.unmute()
                scheduleNextRoundTransition()
            }
            else -> Unit
        }
    }

    fun overrideLastGuessAsCorrect() {
        var wasRoundResult = false
        synchronized(lock) {
            val s = _state.value
            val override = s.lastOverridableGuess ?: return
            val refundAndAward = (-override.penaltyApplied) + (override.unrevealedUniqueCount * 200)
            val updatedPlayers = s.players.map { p ->
                if (p.playerId == override.playerId) {
                    p.copy(
                        score = p.score + refundAndAward,
                        defusals = p.defusals + 1,
                        explosions = (p.explosions - 1).coerceAtLeast(0)
                    )
                } else p
            }
            wasRoundResult = (s.phase == GamePhase.ROUND_RESULT)
            _state.value = s.copy(
                players = updatedPlayers,
                lastOverridableGuess = null,
                isPaused = false
            )
        }

        soundEngine.playDefusalChime()
        if (wasRoundResult) {
            // We paused while viewing the wrong-guess explosion screen -> advance cleanly to next round
            startNextRound()
        } else {
            // We paused during the interrupted round -> restart that round with a fresh phrase!
            restartCurrentRound()
        }
    }

    fun restartCurrentRound() {
        roundJob?.cancel()
        buzzJob?.cancel()
        transitionJob?.cancel()
        soundEngine.unmute()

        var roundSeconds = 0
        synchronized(lock) {
            val s = _state.value
            if (s.phase == GamePhase.LOBBY || s.phase == GamePhase.PODIUM) return

            val used = matchPhrases.take(s.currentRound).map { it.phrase }.toSet()
            val freshEntry = phraseBank.drawOne(exclude = used)

            val uniqueLetters = freshEntry.phrase
                .filter { it in 'A'..'Z' }
                .toSet()
                .shuffled()
                .toMutableList()
            remainingUniqueLetters = uniqueLetters

            val totalSec = uniqueLetters.size * 5
            roundSeconds = totalSec
            _state.value = s.copy(
                phase = GamePhase.ACTIVE_ROUND,
                isPaused = false,
                currentPhrase = freshEntry.phrase,
                currentCategory = freshEntry.category,
                revealedLetters = emptySet(),
                lastRevealedLetter = null,
                unrevealedUniqueCount = uniqueLetters.size,
                secondsUntilNextReveal = 5,
                totalSecondsRemaining = totalSec,
                isFinalCountdown = uniqueLetters.size <= 2,
                buzzedPlayer = null,
                roundResult = null
            )
        }

        broadcastStateSync()
        soundEngine.startRoundMusic(roundSeconds)
        launchRoundLoop()
    }

    fun returnToLobby() {
        roundJob?.cancel()
        buzzJob?.cancel()
        transitionJob?.cancel()
        soundEngine.unmute()
        synchronized(lock) {
            val s = _state.value
            val connectedPlayers = s.players.filter { it.connected }.mapIndexed { idx, p ->
                p.copy(score = 0, defusals = 0, explosions = 0, isHost = idx == 0)
            }
            _state.value = s.copy(
                phase = GamePhase.LOBBY,
                isPaused = false,
                players = connectedPlayers,
                currentRound = 0,
                currentPhrase = "",
                currentCategory = "",
                revealedLetters = emptySet(),
                lastRevealedLetter = null,
                unrevealedUniqueCount = 0,
                isFinalCountdown = false,
                buzzedPlayer = null,
                roundResult = null,
                lastOverridableGuess = null
            )
        }
        broadcastStateSync()
        soundEngine.playLobbyMusic()
    }

    // --- WebSocket Callbacks ---

    override fun onClientConnected(clientId: String) {
        sendStateSyncTo(clientId)
    }

    override fun onClientDisconnected(clientId: String) {
        var shouldBroadcast = false
        synchronized(lock) {
            val s = _state.value
            val idx = s.players.indexOfFirst { it.playerId == clientId }
            if (idx >= 0) {
                val updated = if (s.phase == GamePhase.LOBBY) {
                    // Release engineer immediately in lobby
                    s.players.filterNot { it.playerId == clientId }
                } else {
                    s.players.map {
                        if (it.playerId == clientId) it.copy(connected = false) else it
                    }
                }
                val withHost = ensureHost(updated)
                _state.value = s.copy(players = withHost)
                shouldBroadcast = true
            }
        }
        if (shouldBroadcast) {
            broadcastStateSync()
        }
    }

    override fun onClientMessage(clientId: String, type: String, payload: JSONObject) {
        when (type) {
            "HELLO" -> handleHello(
                clientId = clientId,
                token = payload.optString("token", ""),
                engineerId = payload.optString("engineerId", "")
            )
            "SELECT_ENGINEER" -> handleSelectEngineer(
                clientId = clientId,
                engineerId = payload.optString("engineerId"),
                token = payload.optString("token", "")
            )
            "START_GAME" -> startMatch()
            "SET_ROUNDS" -> setTotalRounds(payload.optInt("rounds", 10))
            "BUZZ" -> handleBuzz(clientId)
            "SUBMIT_GUESS" -> handleSubmitGuess(clientId, payload.optString("guess", ""))
            "PLAY_AGAIN" -> startMatch()
            "RETURN_LOBBY" -> returnToLobby()
        }
    }

    private fun handleHello(clientId: String, token: String, engineerId: String) {
        var rebound = false
        synchronized(lock) {
            val s = _state.value
            val existingByToken = if (token.isNotBlank()) {
                s.players.indexOfFirst { it.sessionToken == token }
            } else -1

            val targetIdx = if (existingByToken >= 0) {
                existingByToken
            } else if (s.phase != GamePhase.LOBBY && engineerId.isNotBlank()) {
                s.players.indexOfFirst { !it.connected && it.engineer.id.equals(engineerId, ignoreCase = true) }
            } else -1

            if (targetIdx >= 0) {
                val oldPlayer = s.players[targetIdx]
                val updatedPlayer = oldPlayer.copy(
                    playerId = clientId,
                    connected = true,
                    sessionToken = token.ifBlank { oldPlayer.sessionToken }
                )
                val updatedPlayers = s.players.toMutableList().apply {
                    set(targetIdx, updatedPlayer)
                }
                val updatedBuzzed = if (s.buzzedPlayer?.playerId == oldPlayer.playerId) {
                    updatedPlayer
                } else {
                    s.buzzedPlayer
                }
                _state.value = s.copy(
                    players = ensureHost(updatedPlayers),
                    buzzedPlayer = updatedBuzzed
                )
                rebound = true
            }
        }

        sendStateSyncTo(clientId)
        if (rebound) {
            broadcastStateSync()
        }
    }

    private fun handleSelectEngineer(clientId: String, engineerId: String, token: String = "") {
        val engineer = Engineer.fromId(engineerId) ?: return
        var accepted = false
        synchronized(lock) {
            val s = _state.value
            if (s.phase != GamePhase.LOBBY) {
                sendErrorTo(clientId, "Match already in progress")
                return
            }
            val alreadyTakenByOther = s.players.any {
                it.connected && it.engineer == engineer && it.playerId != clientId
            }
            if (alreadyTakenByOther) {
                sendErrorTo(clientId, "${engineer.displayName} is already taken!")
                return
            }

            val existing = s.players.firstOrNull { it.playerId == clientId }
            val updatedList = if (existing != null) {
                s.players.map {
                    if (it.playerId == clientId) {
                        it.copy(
                            engineer = engineer,
                            connected = true,
                            sessionToken = token.ifBlank { it.sessionToken }
                        )
                    } else it
                }
            } else {
                if (s.players.count { it.connected } >= 6) {
                    sendErrorTo(clientId, "Lobby is full (max 6 engineers)")
                    return
                }
                s.players + PlayerState(
                    playerId = clientId,
                    engineer = engineer,
                    isHost = s.players.none { it.connected },
                    sessionToken = token
                )
            }
            _state.value = s.copy(players = ensureHost(updatedList))
            accepted = true
        }

        if (accepted) {
            soundEngine.playLetterReveal()
            broadcastStateSync()
        }
    }

    // --- Core Round & Timer Logic ---

    private fun startNextRound() {
        roundJob?.cancel()
        buzzJob?.cancel()
        transitionJob?.cancel()
        soundEngine.unmute()

        var finishedMatch = false
        var roundSeconds = 0
        synchronized(lock) {
            val s = _state.value
            val nextRoundNum = s.currentRound + 1
            if (nextRoundNum > s.totalRounds || nextRoundNum > matchPhrases.size) {
                _state.value = s.copy(
                    phase = GamePhase.PODIUM,
                    buzzedPlayer = null,
                    isFinalCountdown = false
                )
                finishedMatch = true
            } else {
                val entry = matchPhrases[nextRoundNum - 1]
                val uniqueLetters = entry.phrase
                    .filter { it in 'A'..'Z' }
                    .toSet()
                    .shuffled()
                    .toMutableList()
                remainingUniqueLetters = uniqueLetters

                val totalSec = uniqueLetters.size * 5
                roundSeconds = totalSec
                _state.value = s.copy(
                    phase = GamePhase.ACTIVE_ROUND,
                    currentRound = nextRoundNum,
                    currentPhrase = entry.phrase,
                    currentCategory = entry.category,
                    revealedLetters = emptySet(),
                    lastRevealedLetter = null,
                    unrevealedUniqueCount = uniqueLetters.size,
                    secondsUntilNextReveal = 5,
                    totalSecondsRemaining = totalSec,
                    isFinalCountdown = uniqueLetters.size <= 2,
                    buzzedPlayer = null,
                    roundResult = null
                )
            }
        }

        broadcastStateSync()
        if (finishedMatch) {
            soundEngine.playMissionCompleteMusic()
            return
        }

        soundEngine.startRoundMusic(roundSeconds, advanceTrack = true)
        launchRoundLoop()
    }

    private fun launchRoundLoop() {
        roundJob?.cancel()
        roundJob = scope.launch {
            var playedFinalWarning = false
            while (true) {
                delay(1000L)

                var triggerAutoDetonate = false
                var broadcastFinalCountdownSec: Int? = null
                var broadcastReveal = false
                var playUrgentTick = false
                var playNormalTick = false
                var playFinalAlarm = false

                synchronized(lock) {
                    val s = _state.value
                    if (s.phase != GamePhase.ACTIVE_ROUND) return@launch

                    val nextSecInInterval = s.secondsUntilNextReveal - 1

                    if (nextSecInInterval <= 0) {
                        if (remainingUniqueLetters.size > 1) {
                            // Reveal 1 random unique letter (never the very last one!)
                            val nextLetter = remainingUniqueLetters.removeAt(0)
                            val newRevealed = s.revealedLetters + nextLetter
                            val unrevealed = remainingUniqueLetters.size
                            val totalRemaining = unrevealed * 5
                            val finalDanger = unrevealed <= 2

                            _state.value = s.copy(
                                revealedLetters = newRevealed,
                                lastRevealedLetter = nextLetter,
                                unrevealedUniqueCount = unrevealed,
                                secondsUntilNextReveal = 5,
                                totalSecondsRemaining = totalRemaining,
                                isFinalCountdown = finalDanger
                            )
                            broadcastReveal = true
                            if (finalDanger && !playedFinalWarning) {
                                playedFinalWarning = true
                                playFinalAlarm = true
                            }
                            if (finalDanger) {
                                broadcastFinalCountdownSec = totalRemaining
                            }
                        } else {
                            // 5 seconds elapsed since the second-to-last unique letter appeared: AUTO-DETONATE!
                            triggerAutoDetonate = true
                        }
                    } else {
                        val unrevealed = remainingUniqueLetters.size
                        val totalRemaining = (unrevealed - 1).coerceAtLeast(0) * 5 + nextSecInInterval
                        val finalDanger = unrevealed <= 2

                        _state.value = s.copy(
                            secondsUntilNextReveal = nextSecInInterval,
                            totalSecondsRemaining = totalRemaining,
                            isFinalCountdown = finalDanger
                        )
                        if (finalDanger) {
                            playUrgentTick = true
                            broadcastFinalCountdownSec = totalRemaining
                        } else {
                            playNormalTick = true
                        }
                    }
                }

                if (triggerAutoDetonate) {
                    triggerExplosion(
                        outcome = RoundOutcome.EXPLODED_AUTO_DETONATE,
                        actingPlayer = null,
                        submittedGuess = null
                    )
                    return@launch
                }

                if (playFinalAlarm) {
                    soundEngine.playBuzzAlarm()
                } else if (broadcastReveal) {
                    soundEngine.playLetterReveal()
                } else if (playUrgentTick) {
                    soundEngine.playTick(urgent = true)
                } else if (playNormalTick) {
                    soundEngine.playTick(urgent = false)
                }

                if (broadcastReveal) {
                    broadcastStateSync()
                }

                broadcastFinalCountdownSec?.let { secs ->
                    broadcastAll(
                        JSONObject()
                            .put("type", "FINAL_COUNTDOWN")
                            .put("secondsLeft", secs)
                    )
                }
            }
        }
    }

    // --- Buzz-In & Dead-Quiet 6-Second Voice Window ---

    private fun handleBuzz(clientId: String) {
        val buzzedPlayer: PlayerState
        synchronized(lock) {
            val s = _state.value
            if (s.phase != GamePhase.ACTIVE_ROUND || s.isPaused) return
            val player = s.players.firstOrNull { it.playerId == clientId && it.connected } ?: return
            buzzedPlayer = player

            // Immediately freeze bomb timer and lock out all other phones
            roundJob?.cancel()
            // Immediately mute all TV audio for dead-quiet voice capture
            soundEngine.muteAll()

            _state.value = s.copy(
                phase = GamePhase.BUZZ_LOCK,
                buzzedPlayer = player,
                buzzRemainingMs = 10000L,
                buzzTotalMs = 10000L
            )
        }

        // Broadcast BUZZ_LOCK so all phones immediately mute Web Audio, flash engineer color, and lock out
        broadcastAll(
            JSONObject()
                .put("type", "BUZZ_LOCK")
                .put("playerId", buzzedPlayer.playerId)
                .put("engineerId", buzzedPlayer.engineer.id)
                .put("engineerName", buzzedPlayer.engineer.displayName)
                .put("engineerColor", buzzedPlayer.engineer.hexColor)
                .put("durationMs", 10000)
        )
        broadcastStateSync()

        launchBuzzWindow(buzzedPlayer)
    }

    private fun launchBuzzWindow(player: PlayerState, durationMs: Long = 10000L) {
        buzzJob?.cancel()
        buzzJob = scope.launch {
            val totalMs = durationMs.coerceAtLeast(500L)
            val stepMs = 50L
            var elapsed = 0L
            var lastSecondNotified = ((totalMs + 999L) / 1000L).toInt()

            // Initial vibrate tick at start of window
            sendToClient(
                player.playerId,
                JSONObject().put("type", "BUZZ_TICK").put("secondsLeft", lastSecondNotified)
            )

            while (elapsed < totalMs) {
                delay(stepMs)
                elapsed += stepMs
                val remaining = (totalMs - elapsed).coerceAtLeast(0L)

                synchronized(lock) {
                    if (_state.value.phase != GamePhase.BUZZ_LOCK || _state.value.isPaused) return@launch
                    _state.value = _state.value.copy(buzzRemainingMs = remaining)
                }

                val secLeft = ((remaining + 999L) / 1000L).toInt()
                if (secLeft < lastSecondNotified && secLeft > 0) {
                    lastSecondNotified = secLeft
                    sendToClient(
                        player.playerId,
                        JSONObject().put("type", "BUZZ_TICK").put("secondsLeft", secLeft)
                    )
                }
            }

            // Timeout -> EXPLODE!
            triggerExplosion(
                outcome = RoundOutcome.EXPLODED_TIMEOUT,
                actingPlayer = player,
                submittedGuess = null
            )
        }
    }

    private fun handleSubmitGuess(clientId: String, rawGuess: String) {
        val player: PlayerState
        val phrase: String
        val unrevealedCount: Int

        synchronized(lock) {
            val s = _state.value
            if (s.phase != GamePhase.BUZZ_LOCK || s.isPaused) return
            val active = s.buzzedPlayer ?: return
            if (active.playerId != clientId) return

            buzzJob?.cancel()
            player = active
            phrase = s.currentPhrase
            unrevealedCount = s.unrevealedUniqueCount
        }

        val isCorrect = FuzzyMatcher.isMatch(phrase, rawGuess, maxDistance = 2)
        if (isCorrect) {
            triggerDefusal(player, rawGuess, unrevealedCount)
        } else {
            triggerExplosion(
                outcome = RoundOutcome.EXPLODED_WRONG_GUESS,
                actingPlayer = player,
                submittedGuess = rawGuess
            )
        }
    }

    private fun triggerDefusal(player: PlayerState, guess: String, unrevealedCount: Int) {
        val pointsEarned = unrevealedCount * 200
        val updatedPlayer: PlayerState
        val phrase: String

        synchronized(lock) {
            val s = _state.value
            phrase = s.currentPhrase
            val updatedPlayers = s.players.map {
                if (it.playerId == player.playerId) {
                    it.copy(score = it.score + pointsEarned, defusals = it.defusals + 1)
                } else it
            }
            updatedPlayer = updatedPlayers.first { it.playerId == player.playerId }

            _state.value = s.copy(
                phase = GamePhase.ROUND_RESULT,
                players = updatedPlayers,
                revealedLetters = phrase.filter { it in 'A'..'Z' }.toSet(),
                isFinalCountdown = false,
                lastOverridableGuess = null,
                roundResult = RoundResult(
                    outcome = RoundOutcome.DEFUSED,
                    phrase = phrase,
                    category = s.currentCategory,
                    actingPlayer = updatedPlayer,
                    submittedGuess = guess,
                    pointsDelta = pointsEarned,
                    unrevealedUniqueCount = unrevealedCount
                )
            )
        }

        soundEngine.playDefusedSequence()
        broadcastAll(
            JSONObject()
                .put("type", "DEFUSED")
                .put("phrase", phrase)
                .put("engineerName", updatedPlayer.engineer.displayName)
                .put("engineerColor", updatedPlayer.engineer.hexColor)
                .put("pointsDelta", pointsEarned)
        )
        broadcastStateSync()
        scheduleNextRoundTransition()
    }

    private fun triggerExplosion(
        outcome: RoundOutcome,
        actingPlayer: PlayerState?,
        submittedGuess: String?
    ) {
        val minScore = -400
        val penalty = if (actingPlayer != null) -600 else -200
        val phrase: String
        var appliedDelta = penalty

        synchronized(lock) {
            val s = _state.value
            phrase = s.currentPhrase
            val updatedPlayers = if (actingPlayer != null) {
                s.players.map {
                    if (it.playerId == actingPlayer.playerId) {
                        val clamped = (it.score + penalty).coerceAtLeast(minScore)
                        appliedDelta = clamped - it.score
                        it.copy(score = clamped, explosions = it.explosions + 1)
                    } else it
                }
            } else {
                // Auto-detonate: every player loses 200 points (floored at -400)
                s.players.map {
                    it.copy(score = (it.score + penalty).coerceAtLeast(minScore))
                }
            }
            val updatedActing = actingPlayer?.let { ap ->
                updatedPlayers.firstOrNull { it.playerId == ap.playerId }
            }

            val overridable = if (updatedActing != null && penalty < 0) {
                OverridableGuess(
                    playerId = updatedActing.playerId,
                    engineerName = updatedActing.engineer.displayName,
                    phrase = phrase,
                    unrevealedUniqueCount = s.unrevealedUniqueCount,
                    penaltyApplied = appliedDelta
                )
            } else {
                null
            }

            _state.value = s.copy(
                phase = GamePhase.ROUND_RESULT,
                players = updatedPlayers,
                revealedLetters = phrase.filter { it in 'A'..'Z' }.toSet(),
                isFinalCountdown = false,
                explosionTriggerCount = s.explosionTriggerCount + 1,
                lastOverridableGuess = overridable,
                roundResult = RoundResult(
                    outcome = outcome,
                    phrase = phrase,
                    category = s.currentCategory,
                    actingPlayer = updatedActing,
                    submittedGuess = submittedGuess,
                    pointsDelta = appliedDelta,
                    unrevealedUniqueCount = s.unrevealedUniqueCount
                )
            )
        }

        soundEngine.playExplosionBoom()
        broadcastAll(
            JSONObject()
                .put("type", "EXPLODE")
                .put("phrase", phrase)
                .put("outcome", outcome.name)
                .put("engineerName", actingPlayer?.engineer?.displayName ?: "")
                .put("pointsDelta", appliedDelta)
        )
        broadcastStateSync()
        scheduleNextRoundTransition()
    }

    private fun scheduleNextRoundTransition() {
        transitionJob?.cancel()
        transitionJob = scope.launch {
            delay(4600L)
            startNextRound()
        }
    }

    // --- Helpers & State Serialization ---

    private fun ensureHost(players: List<PlayerState>): List<PlayerState> {
        val hasConnectedHost = players.any { it.connected && it.isHost }
        if (hasConnectedHost) return players
        var assigned = false
        return players.map { p ->
            if (!assigned && p.connected) {
                assigned = true
                p.copy(isHost = true)
            } else {
                p.copy(isHost = false)
            }
        }
    }

    private fun buildStateSyncJson(forClientId: String? = null): JSONObject {
        val s = _state.value
        val playersArr = JSONArray()
        for (p in s.players) {
            playersArr.put(
                JSONObject()
                    .put("playerId", p.playerId)
                    .put("engineerId", p.engineer.id)
                    .put("engineerName", p.engineer.displayName)
                    .put("shortName", p.engineer.shortName)
                    .put("callsign", p.engineer.callsign)
                    .put("color", p.engineer.hexColor)
                    .put("score", p.score)
                    .put("defusals", p.defusals)
                    .put("explosions", p.explosions)
                    .put("connected", p.connected)
                    .put("isHost", p.isHost)
            )
        }

        val takenArr = JSONArray()
        s.takenEngineerIds.forEach { takenArr.put(it) }

        val maskedPhrase = buildString {
            for (c in s.currentPhrase) {
                when {
                    c == ' ' -> append("  ")
                    c in 'A'..'Z' -> append(if (c in s.revealedLetters) c else '_')
                    else -> append(c)
                }
            }
        }

        val json = JSONObject()
            .put("type", "STATE_SYNC")
            .put("phase", s.phase.name)
            .put("isPaused", s.isPaused)
            .put("totalRounds", s.totalRounds)
            .put("currentRound", s.currentRound)
            .put("category", s.currentCategory)
            .put("maskedPhrase", maskedPhrase)
            .put("unrevealedUniqueCount", s.unrevealedUniqueCount)
            .put("totalSecondsRemaining", s.totalSecondsRemaining)
            .put("isFinalCountdown", s.isFinalCountdown)
            .put("canStart", s.canStartGame)
            .put("takenEngineers", takenArr)
            .put("players", playersArr)

        forClientId?.let { json.put("yourClientId", it) }

        s.buzzedPlayer?.let { bp ->
            json.put(
                "buzzedPlayer",
                JSONObject()
                    .put("playerId", bp.playerId)
                    .put("engineerId", bp.engineer.id)
                    .put("engineerName", bp.engineer.displayName)
                    .put("color", bp.engineer.hexColor)
            )
        }

        s.roundResult?.let { rr ->
            json.put(
                "roundResult",
                JSONObject()
                    .put("outcome", rr.outcome.name)
                    .put("phrase", rr.phrase)
                    .put("pointsDelta", rr.pointsDelta)
                    .put("engineerName", rr.actingPlayer?.engineer?.displayName ?: "")
                    .put("engineerColor", rr.actingPlayer?.engineer?.hexColor ?: "#FF1744")
            )
        }

        return json
    }

    private fun broadcastStateSync() {
        // Send general state sync; clients already know their own clientId from initial welcome
        broadcastAll(buildStateSyncJson())
    }

    private fun sendStateSyncTo(clientId: String) {
        sendToClient(clientId, buildStateSyncJson(forClientId = clientId))
    }

    private fun sendErrorTo(clientId: String, message: String) {
        sendToClient(
            clientId,
            JSONObject()
                .put("type", "ERROR")
                .put("message", message)
        )
    }
}
