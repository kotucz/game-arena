package cz.kotu.game.haunted

import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedPlayerFacade
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.HauntedPlayerViewState
import cz.kotu.game.haunted.model.PlacedPiece
import cz.kotu.game.haunted.model.RoomCardSet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HauntedPlayerViewModelTest {

    @Test
    fun moveRoomCardRow_reordersOnlyTheClientView() {
        val viewModel = HauntedPlayerViewModel(FakeHauntedPlayerFacade)

        viewModel.moveRoomCardRow(RoomCardSet.C, targetIndex = 0)
        assertEquals(
            listOf(RoomCardSet.C, RoomCardSet.A, RoomCardSet.B, RoomCardSet.D),
            viewModel.roomCardRowOrder,
        )

        viewModel.moveRoomCardRow(RoomCardSet.C, targetIndex = 2)
        assertEquals(RoomCardSet.entries.toList(), viewModel.roomCardRowOrder)
    }

    @Test
    fun showFullBoardOnGameOver_defaultsToTrueAndToggles() {
        val viewModel = HauntedPlayerViewModel(FakeHauntedPlayerFacade)
        assertTrue(viewModel.showFullBoardOnGameOver)

        viewModel.updateShowFullBoardOnGameOver(false)
        assertFalse(viewModel.showFullBoardOnGameOver)

        viewModel.updateShowFullBoardOnGameOver(true)
        assertTrue(viewModel.showFullBoardOnGameOver)
    }

    private object FakeHauntedPlayerFacade : HauntedPlayerFacade {
        override val playerId = HauntedPlayerId("player")
        override val viewState: Flow<HauntedPlayerViewState> = emptyFlow()

        override suspend fun inspectRoom(
            hallwayId: String,
            room: GridCoord,
            selectedPieces: List<PlacedPiece>,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun passTurn(): Result<Unit> = Result.success(Unit)
    }
}
