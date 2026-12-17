package cz.kotu.game.haunted

import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedGameState
import cz.kotu.game.haunted.model.HauntedPlayerFacade
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.HauntedPlayerViewState
import cz.kotu.game.haunted.model.PieceStrength
import cz.kotu.game.haunted.model.PlacedPiece
import cz.kotu.game.haunted.model.RoomCardSet
import cz.kotu.game.haunted.model.toPlayerViewState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

    @Test
    fun selectHallway_preselectsOnePieceForEmptyHallway() {
        val playerId = HauntedPlayerId("haunted-player-1")
        val state = HauntedGameState.create(playerCount = 2).toPlayerViewState(playerId)
        val viewModel = HauntedPlayerViewModel(FakeHauntedPlayerFacade.state(state, playerId))

        viewModel.selectHallway(state.hallways.first().id)

        val strongestPiece = state.mySupply.maxBy { it.strength.value }
        assertEquals(setOf(strongestPiece), viewModel.selectedPieces)
    }

    @Test
    fun selectHallway_preselectsEnoughStrengthToReplaceOpponentPieces() {
        val playerId = HauntedPlayerId("haunted-player-1")
        val opponentId = HauntedPlayerId("haunted-player-2")
        var gameState = HauntedGameState.create(playerCount = 2)
        val hallway = gameState.hallways.first()
        val opponentPiece = gameState.pieceSupplies.getValue(opponentId)
            .first { it.strength == PieceStrength.FOUR }

        gameState = gameState.passTurn(playerId)
        gameState = gameState.inspectRoom(
            opponentId,
            hallway.id,
            hallway.adjacentRooms.first,
            listOf(opponentPiece),
        )
        gameState = gameState.passTurn(opponentId)
        val state = gameState.toPlayerViewState(playerId)
        val viewModel = HauntedPlayerViewModel(FakeHauntedPlayerFacade.state(state, playerId))

        viewModel.selectHallway(hallway.id)

        assertEquals(8, viewModel.selectedPieces.sumOf { it.strength.value })
        assertTrue(viewModel.selectedPieces.all { it in state.mySupply })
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

        fun state(
            state: HauntedPlayerViewState,
            playerId: HauntedPlayerId,
        ): HauntedPlayerFacade = object : HauntedPlayerFacade {
            override val playerId = playerId
            override val viewState: Flow<HauntedPlayerViewState> = MutableStateFlow(state)

            override suspend fun inspectRoom(
                hallwayId: String,
                room: GridCoord,
                selectedPieces: List<PlacedPiece>,
            ): Result<Unit> = Result.success(Unit)

            override suspend fun passTurn(): Result<Unit> = Result.success(Unit)
        }
    }
}
