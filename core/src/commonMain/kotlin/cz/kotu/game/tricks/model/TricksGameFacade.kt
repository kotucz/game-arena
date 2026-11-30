package cz.kotu.game.tricks.model

import kotlinx.coroutines.flow.StateFlow

interface TricksGameFacade {
    val gameState: StateFlow<TricksGameState>
    suspend fun chooseGoal(player: TricksPlayerId, goal: TricksGoal): Result<Unit>
    suspend fun playCard(player: TricksPlayerId, card: Card): Result<Unit>
}
