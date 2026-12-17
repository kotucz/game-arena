package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HauntedGameFacadeImplTest {

    @Test
    fun inspectPlacesSelectedPiecesInHallwayAndUpdatesState() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()
        val selectedPieces = facade.gameState.value
            .piecesFor(player, listOf(PieceStrength.FOUR, PieceStrength.ONE, PieceStrength.ONE))

        assertTrue(facade.inspectRoom(player, "H_0_0", GridCoord(0, 0), selectedPieces).isSuccess)

        val state = facade.gameState.value
        // The exact supply pieces were placed, unchanged.
        assertEquals(selectedPieces, state.hallways.first { it.id == "H_0_0" }.pieces)
        assertEquals(6, state.pieceSupplies.getValue(player).size)
        assertNotNull(state.revealedRoomCard(player, GridCoord(0, 0)))
    }

    @Test
    fun inspectWithNoSelectionPlacesFirstSupplyPiece() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()

        assertTrue(facade.inspectRoom(player, "H_0_0", GridCoord(0, 0), emptyList()).isSuccess)

        assertEquals(
            listOf(PieceStrength.ONE),
            facade.gameState.value.hallways.first { it.id == "H_0_0" }.pieces.map(PlacedPiece::strength),
        )
    }

    @Test
    fun invalidSelectionFailsWithoutMutatingState() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()
        val before = facade.gameState.value

        // Another player's piece is not in this player's supply.
        val foreignPiece = before.pieceSupplies.getValue(before.players.last())
            .first { it.strength == PieceStrength.FOUR }
        val result = facade.inspectRoom(player, "H_0_0", GridCoord(0, 0), listOf(foreignPiece))

        assertTrue(result.isFailure)
        assertEquals(before, facade.gameState.value)
    }

    @Test
    fun outOfTurnInspectFailsWithoutMutatingState() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val (first, second) = facade.gameState.value.players
        val before = facade.gameState.value

        // The second player is not active yet.
        assertTrue(facade.inspectRoom(second, "H_0_0", GridCoord(0, 0), emptyList()).isFailure)
        assertEquals(before, facade.gameState.value)

        // After the first player inspects, the turn passes to the second.
        assertTrue(facade.inspectRoom(first, "H_0_0", GridCoord(0, 0), emptyList()).isSuccess)
        assertEquals(second, facade.gameState.value.activePlayerId)
        assertTrue(facade.inspectRoom(first, "H_0_0", GridCoord(0, 0), emptyList()).isFailure)
    }

    @Test
    fun passTurnAdvancesWithoutMutatingSuppliesOrHallways() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val (first, second) = facade.gameState.value.players
        val before = facade.gameState.value

        // The second player is not active yet.
        assertTrue(facade.passTurn(second).isFailure)
        assertEquals(before, facade.gameState.value)

        assertTrue(facade.passTurn(first).isSuccess)
        val afterPass = facade.gameState.value
        assertEquals(second, afterPass.activePlayerId)
        assertEquals(before.pieceSupplies, afterPass.pieceSupplies)
        assertEquals(before.hallways, afterPass.hallways)
        assertTrue(facade.passTurn(first).isFailure)

        // The player adapter passes for its bound player only; when all players
        // consecutively pass, the game ends immediately.
        val adapter = HauntedPlayerGameAdapter(second, facade)
        assertTrue(adapter.passTurn().isSuccess)
        assertTrue(facade.gameState.value.isGameOver)
        assertTrue(facade.passTurn(facade.gameState.value.activePlayerId).isFailure)
    }

    @Test
    fun replacingOpponentHallwayNeedsDoubleStrengthAndReturnsPiecesToSupply() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val (first, second) = facade.gameState.value.players
        val startingSupply = facade.gameState.value.pieceSupplies.getValue(first)

        // The first player holds H_0_0 with a TWO; the second's TWO is not double.
        assertTrue(
            facade.inspectRoom(
                first, "H_0_0", GridCoord(0, 0),
                facade.gameState.value.piecesFor(first, listOf(PieceStrength.TWO)),
            ).isSuccess,
        )
        val beforeReplacement = facade.gameState.value
        assertTrue(
            facade.inspectRoom(
                second, "H_0_0", GridCoord(1, 0),
                facade.gameState.value.piecesFor(second, listOf(PieceStrength.TWO)),
            ).isFailure,
        )
        assertEquals(beforeReplacement, facade.gameState.value)

        // A FOUR is exactly double: it replaces, and the TWO returns to supply.
        assertTrue(
            facade.inspectRoom(
                second, "H_0_0", GridCoord(1, 0),
                facade.gameState.value.piecesFor(second, listOf(PieceStrength.FOUR)),
            ).isSuccess,
        )
        val state = facade.gameState.value
        assertEquals(
            listOf(PieceStrength.FOUR),
            state.hallways.first { it.id == "H_0_0" }.pieces.map(PlacedPiece::strength),
        )
        assertEquals(startingSupply, state.pieceSupplies.getValue(first))

        // A player may not enter a hallway already holding their own pieces:
        // the first player now holds H_0_1, so retrying it fails unchanged.
        assertTrue(
            facade.inspectRoom(
                first, "H_0_1", GridCoord(0, 1),
                facade.gameState.value.piecesFor(first, listOf(PieceStrength.ONE)),
            ).isSuccess,
        )
        assertTrue(facade.passTurn(second).isSuccess)
        val beforeOwnHallwayRetry = facade.gameState.value
        assertTrue(
            facade.inspectRoom(
                first, "H_0_1", GridCoord(1, 1),
                facade.gameState.value.piecesFor(first, listOf(PieceStrength.FOUR)),
            ).isFailure,
        )
        assertEquals(beforeOwnHallwayRetry, facade.gameState.value)
    }

    @Test
    fun unknownPlayerOrHallwayFails() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()
        val before = facade.gameState.value

        assertTrue(facade.inspectRoom(HauntedPlayerId("unknown"), "H_0_0", GridCoord(0, 0), emptyList()).isFailure)
        assertTrue(facade.inspectRoom(player, "unknown", GridCoord(0, 0), emptyList()).isFailure)
        assertTrue(facade.inspectRoom(player, "H_0_0", GridCoord(0, 1), emptyList()).isFailure)
        assertEquals(before, facade.gameState.value)
    }

    @Test
    fun playerAdapterBindsPlayerId() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()
        val adapter = HauntedPlayerGameAdapter(player, facade)

        // The adapter exposes only the sanitized per-player view, never the
        // full game state (which class carries the hidden room cards).
        val viewState = adapter.viewState.first()
        assertEquals(player, viewState.playerId)
        assertEquals(facade.gameState.value.toPlayerViewState(player), viewState)
        val two = facade.gameState.value.piecesFor(player, listOf(PieceStrength.TWO))
        assertTrue(adapter.inspectRoom("H_0_0", GridCoord(0, 0), two).isSuccess)

        assertEquals(
            listOf(PieceStrength.TWO),
            facade.gameState.value.hallways.first { it.id == "H_0_0" }.pieces.map(PlacedPiece::strength),
        )
    }
}
