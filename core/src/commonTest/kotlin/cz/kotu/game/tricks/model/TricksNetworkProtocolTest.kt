package cz.kotu.game.tricks.model

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class TricksNetworkProtocolTest {
    private val json = Json { classDiscriminator = "type" }

    @Test
    fun chooseGoalActionRoundTripsThroughJson() {
        val action = TricksNetworkAction.ChooseGoal(
            TricksGoal.CaptureCard(Card(Suit.Green, Rank(4))),
        )

        val encoded = json.encodeToString(TricksNetworkAction.serializer(), action)
        val decoded = json.decodeFromString(TricksNetworkAction.serializer(), encoded)

        assertEquals(action, decoded)
    }

    @Test
    fun playCardActionRoundTripsThroughJson() {
        val action = TricksNetworkAction.PlayCard(Card(Suit.Trump, Rank(2)))

        val encoded = json.encodeToString(TricksNetworkAction.serializer(), action)
        val decoded = json.decodeFromString(TricksNetworkAction.serializer(), encoded)

        assertEquals(action, decoded)
    }
}
