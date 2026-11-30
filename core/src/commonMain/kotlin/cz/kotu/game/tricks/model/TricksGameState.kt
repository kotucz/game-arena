package cz.kotu.game.tricks.model

import kotlinx.serialization.Serializable

@Serializable
data class TricksGameConfig(
    val maxRank: Int = 9,
    val includeTrumpSuit: Boolean = true,
    val trumpMaxRank: Int = 4,
    val trumpSuit: Suit? = Suit.Trump,
)

@Serializable
sealed class TricksGamePhase {
    @Serializable
    data class GoalSelection(
        val activePlayer: TricksPlayerId,
        val startingPlayer: TricksPlayerId,
    ) : TricksGamePhase()

    @Serializable
    data class PlayerTurn(val activePlayer: TricksPlayerId) : TricksGamePhase()

    @Serializable
    data class GameOver(val tricksWon: Map<TricksPlayerId, Int>) : TricksGamePhase()
}

@Serializable
data class TricksGameState(
    val players: List<TricksPlayer>,
    val hands: Map<TricksPlayerId, List<Card>>,
    val currentTrick: Trick = Trick(),
    val completedTricks: List<CompletedTrick> = emptyList(),
    val trumpSuit: Suit? = Suit.Trump,
    val phase: TricksGamePhase,
    val goals: Map<TricksPlayerId, List<TricksGoal>> = emptyMap(),
    val availableGoals: List<TricksGoal> = emptyList(),
) {
    fun tricksWon(playerId: TricksPlayerId): Int =
        completedTricks.count { it.winner == playerId }

    fun allTricksWon(): Map<TricksPlayerId, Int> =
        players.associate { it.id to tricksWon(it.id) }

    fun goalAchieved(playerId: TricksPlayerId, goal: TricksGoal): Boolean? {
        return when (goal) {
            is TricksGoal.CaptureCard -> {
                val capturedTrick = completedTricks.firstOrNull { completedTrick ->
                    completedTrick.trick.plays.any { it.card == goal.card }
                }
                when {
                    capturedTrick != null -> capturedTrick.winner == playerId
                    phase is TricksGamePhase.GameOver -> false
                    else -> null
                }
            }

            is TricksGoal.TricksWon -> {
                if (phase is TricksGamePhase.GoalSelection) return null
                val won = tricksWon(playerId)
                val handSize = hands[playerId]?.size ?: return null
                val currentTrickStillToWin = currentTrick.plays.any { it.player == playerId }
                val maximumPossible = won + handSize + if (currentTrickStillToWin) 1 else 0

                when (goal.comparison) {
                    TricksCountComparison.Exactly -> when {
                        goal.count !in won..maximumPossible -> false
                        phase is TricksGamePhase.GameOver -> true
                        else -> null
                    }

                    TricksCountComparison.FewerThan -> when {
                        won >= goal.count -> false
                        maximumPossible < goal.count -> true
                        phase is TricksGamePhase.GameOver -> goal.isAchievedBy(won)
                        else -> null
                    }

                    TricksCountComparison.MoreThan -> when {
                        won > goal.count -> true
                        maximumPossible <= goal.count -> false
                        phase is TricksGamePhase.GameOver -> goal.isAchievedBy(won)
                        else -> null
                    }
                }
            }
        }
    }
}
