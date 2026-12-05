package cz.kotu.gamearena

import cz.kotu.game.tricks.model.Card
import cz.kotu.game.tricks.model.Rank
import cz.kotu.game.tricks.model.Suit
import cz.kotu.game.tricks.model.TricksGoal
import cz.kotu.game.tricks.model.TricksNetworkAction
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerFacade
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.game.tricks.model.TricksPlayerViewState
import cz.kotu.gamearena.tricks.ServerTricksGameFacade
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ServerTricksGameFacadeTest {
    private val player = TricksPlayer(TricksPlayerId("player-1"), "Alice")

    @Test
    fun routesChooseGoalActionToPlayerFacade() = runTest {
        val goal = TricksGoal.CaptureCard(Card(Suit.Green, Rank(4)))
        val delegate = RecordingTricksPlayerFacade(player)
        val facade = ServerTricksGameFacade(delegate)

        facade.handleAction(TricksNetworkAction.ChooseGoal(goal))

        assertEquals(goal, delegate.chosenGoal)
    }

    @Test
    fun routesPlayCardActionToPlayerFacade() = runTest {
        val card = Card(Suit.Trump, Rank(2))
        val delegate = RecordingTricksPlayerFacade(player)
        val facade = ServerTricksGameFacade(delegate)

        facade.handleAction(TricksNetworkAction.PlayCard(card))

        assertEquals(card, delegate.playedCard)
    }

    @Test
    fun propagatesRejectedPlayerAction() = runTest {
        val delegate = RecordingTricksPlayerFacade(player).apply {
            actionFailure = IllegalStateException("Not your turn")
        }
        val facade = ServerTricksGameFacade(delegate)

        val result = facade.handleAction(TricksNetworkAction.PlayCard(Card(Suit.Blue, Rank(1))))

        assertTrue(result.isFailure)
        assertEquals("Not your turn", result.exceptionOrNull()?.message)
    }

    private class RecordingTricksPlayerFacade(
        override val player: TricksPlayer,
    ) : TricksPlayerFacade {
        override val viewState: Flow<TricksPlayerViewState> = emptyFlow()
        var chosenGoal: TricksGoal? = null
        var playedCard: Card? = null
        var actionFailure: Throwable? = null

        override suspend fun chooseGoal(goal: TricksGoal): Result<Unit> {
            actionFailure?.let { return Result.failure(it) }
            chosenGoal = goal
            return Result.success(Unit)
        }

        override suspend fun playCard(card: Card): Result<Unit> {
            actionFailure?.let { return Result.failure(it) }
            playedCard = card
            return Result.success(Unit)
        }
    }
}
