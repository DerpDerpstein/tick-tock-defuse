package com.ticktockpasscode.model

enum class GamePhase {
    LOBBY,
    ACTIVE_ROUND,
    BUZZ_LOCK,
    ROUND_RESULT,
    PODIUM
}

enum class RoundOutcome {
    DEFUSED,
    EXPLODED_WRONG_GUESS,
    EXPLODED_TIMEOUT,
    EXPLODED_AUTO_DETONATE
}

data class PhraseEntry(
    val phrase: String,
    val category: String
)

data class PlayerState(
    val playerId: String,
    val engineer: Engineer,
    val score: Int = 0,
    val defusals: Int = 0,
    val explosions: Int = 0,
    val connected: Boolean = true,
    val isHost: Boolean = false,
    val sessionToken: String = ""
)

data class RoundResult(
    val outcome: RoundOutcome,
    val phrase: String,
    val category: String,
    val actingPlayer: PlayerState? = null,
    val submittedGuess: String? = null,
    val pointsDelta: Int = 0,
    val unrevealedUniqueCount: Int = 0
)

data class OverridableGuess(
    val playerId: String,
    val engineerName: String,
    val phrase: String,
    val unrevealedUniqueCount: Int,
    val penaltyApplied: Int
)

data class GameState(
    val phase: GamePhase = GamePhase.LOBBY,
    val isPaused: Boolean = false,
    val serverUrl: String = "",
    val players: List<PlayerState> = emptyList(),
    val totalRounds: Int = 10,
    val currentRound: Int = 0,
    val currentPhrase: String = "",
    val currentCategory: String = "",
    val revealedLetters: Set<Char> = emptySet(),
    val lastRevealedLetter: Char? = null,
    val unrevealedUniqueCount: Int = 0,
    val secondsUntilNextReveal: Int = 5,
    val totalSecondsRemaining: Int = 0,
    val isFinalCountdown: Boolean = false,
    val buzzedPlayer: PlayerState? = null,
    val buzzRemainingMs: Long = 10000L,
    val buzzTotalMs: Long = 10000L,
    val roundResult: RoundResult? = null,
    val lastOverridableGuess: OverridableGuess? = null,
    val explosionTriggerCount: Int = 0
) {
    val canStartGame: Boolean
        get() = players.count { it.connected } >= 2

    val takenEngineerIds: Set<String>
        get() = players.filter { it.connected }.map { it.engineer.id }.toSet()
}
