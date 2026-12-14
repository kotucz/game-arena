package cz.kotu.game.haunted.model

import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HauntedGameFacadeImplTest {

    @Test
    fun selectAndInspectPlacesSelectedPiecesAndUpdatesState() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()
        val selectedPieces = listOf(PieceStrength.FOUR, PieceStrength.ONE, PieceStrength.ONE)

        assertTrue(facade.selectHallway(player, "H_0_0").isSuccess)
        assertEquals(PendingRoomInspection(player, "H_0_0"), facade.gameState.value.pendingRoomInspection)

        assertTrue(facade.inspectRoom(player, GridCoord(0, 0), selectedPieces).isSuccess)

        val state = facade.gameState.value
        assertEquals(
            selectedPieces,
            state.hallways.first { it.id == "H_0_0" }.pieces.map(PlacedPiece::strength),
        )
        assertEquals(6, state.pieceSupplies.getValue(player).size)
        assertNull(state.pendingRoomInspection)
        assertNotNull(state.revealedRoomCard(player, GridCoord(0, 0)))
    }

    @Test
    fun inspectWithNoSelectionPlacesFirstSupplyPiece() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()

        facade.selectHallway(player, "H_0_0")
        assertTrue(facade.inspectRoom(player, GridCoord(0, 0), emptyList()).isSuccess)

        assertEquals(
            listOf(PieceStrength.ONE),
            facade.gameState.value.hallways.first { it.id == "H_0_0" }.pieces.map(PlacedPiece::strength),
        )
    }

    @Test
    fun invalidSelectionFailsWithoutMutatingState() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()
        facade.selectHallway(player, "H_0_0")
        val before = facade.gameState.value

        // Only two FOUR pieces exist in the starting supply.
        val result = facade.inspectRoom(
            player,
            GridCoord(0, 0),
            listOf(PieceStrength.FOUR, PieceStrength.FOUR, PieceStrength.FOUR),
        )

        assertTrue(result.isFailure)
        assertEquals(before, facade.gameState.value)
    }

    @Test
    fun unknownPlayerOrHallwayFails() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()

        assertTrue(facade.selectHallway(HauntedPlayerId("unknown"), "H_0_0").isFailure)
        assertTrue(facade.selectHallway(player, "unknown").isFailure)
        assertNull(facade.gameState.value.pendingRoomInspection)
    }

    @Test
    fun playerAdapterBindsPlayerId() = runTest {
        val facade = HauntedGameFacadeImpl(playerCount = 2, random = Random(42))
        val player = facade.gameState.value.players.first()
        val adapter = HauntedPlayerGameAdapter(player, facade)

        assertEquals(facade.gameState.value, adapter.gameState.value)
        assertTrue(adapter.selectHallway("H_0_0").isSuccess)
        assertTrue(adapter.inspectRoom(GridCoord(0, 0), listOf(PieceStrength.TWO)).isSuccess)

        assertEquals(
            listOf(PieceStrength.TWO),
            facade.gameState.value.hallways.first { it.id == "H_0_0" }.pieces.map(PlacedPiece::strength),
        )
        // Another player cannot inspect through their own adapter.
        val otherAdapter = HauntedPlayerGameAdapter(facade.gameState.value.players.last(), facade)
        assertTrue(otherAdapter.inspectRoom(GridCoord(0, 0), emptyList()).isFailure)
    }
}
