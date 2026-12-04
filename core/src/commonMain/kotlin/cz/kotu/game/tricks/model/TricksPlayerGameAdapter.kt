package cz.kotu.game.tricks.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TricksPlayerGameAdapter(
    override val player: TricksPlayer,
    private val gameFacade: TricksGameFacade,
    private val gamePlayers: List<TricksPlayer>,
) : TricksPlayerFacade {

    override val viewState: Flow<TricksPlayerViewState>
        get() = gameFacade.gameState.map { state ->
            TricksGameRules.toPlayerViewState(state, player.id, gamePlayers)
        }

    override suspend fun chooseGoal(goal: TricksGoal): Result<Unit> =
        gameFacade.chooseGoal(player.id, goal)

    override suspend fun playCard(card: Card): Result<Unit> {
        return gameFacade.playCard(player.id, card)
    }
}
