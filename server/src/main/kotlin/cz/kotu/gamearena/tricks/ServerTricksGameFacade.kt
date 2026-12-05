package cz.kotu.gamearena.tricks

import cz.kotu.game.tricks.model.TricksNetworkAction
import cz.kotu.game.tricks.model.TricksPlayerFacade

class ServerTricksGameFacade(
    private val delegate: TricksPlayerFacade,
) {
    val viewState = delegate.viewState

    suspend fun handleAction(action: TricksNetworkAction): Result<Unit> =
        when (action) {
            is TricksNetworkAction.ChooseGoal -> delegate.chooseGoal(action.goal)
            is TricksNetworkAction.PlayCard -> delegate.playCard(action.card)
        }
}
