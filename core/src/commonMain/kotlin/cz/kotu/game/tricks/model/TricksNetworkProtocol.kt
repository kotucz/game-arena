package cz.kotu.game.tricks.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed class TricksNetworkAction {
    @Serializable
    @SerialName("chooseGoal")
    data class ChooseGoal(val goal: TricksGoal) : TricksNetworkAction()

    @Serializable
    @SerialName("playCard")
    data class PlayCard(val card: Card) : TricksNetworkAction()
}
