package cz.kotu.gamearena

import cz.kotu.game.tricks.model.TricksNetworkAction
import cz.kotu.game.tricks.model.TricksPlayerFacade

class ServerTricksGameFacade(
    private val delegate: TricksPlayerFacade,
) {
    suspend fun handleAction(action: TricksNetworkAction) {
        when (action) {
            is TricksNetworkAction.ChooseGoal -> delegate.chooseGoal(action.goal).getOrThrow()
            is TricksNetworkAction.PlayCard -> delegate.playCard(action.card).getOrThrow()
        }
    }
}
