package cz.kotu.game.tricks.model

import kotlinx.serialization.Serializable

@Serializable
data class OpponentPlayerView(
    val player: TricksPlayer,
    val cardCount: Int,
    val tricksWon: Int,
)

@Serializable
data class PlayerGoalStatus(
    val goal: TricksGoal,
    val achieved: Boolean?,
)

@Serializable
data class PlayerGoalsView(
    val player: TricksPlayer,
    val goals: List<PlayerGoalStatus>,
)

@Serializable
data class TricksPlayerViewState(
    val myPlayer: TricksPlayer,
    val myHand: List<Card>,
    val opponents: List<OpponentPlayerView>,
    val playerOrder: List<TricksPlayerId>,
    val currentTrick: Trick,
    val completedTricks: List<CompletedTrick>,
    val trumpSuit: Suit?,
    val phase: TricksGamePhase,
    val legalPlays: Set<Card>,
    val availableGoals: List<TricksGoal> = emptyList(),
    val playerGoals: List<PlayerGoalsView> = emptyList(),
) {
    val isMyTurn: Boolean
        get() = phase is TricksGamePhase.PlayerTurn && phase.activePlayer == myPlayer.id
}
