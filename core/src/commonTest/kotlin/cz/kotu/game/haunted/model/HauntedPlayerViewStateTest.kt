package cz.kotu.game.haunted.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HauntedPlayerViewStateTest {

    private val roomA = GridCoord(0, 0)
    private val roomB = GridCoord(1, 0)

    /** Player 1 reveals [roomA]; player 2 reveals [roomB] from a different hallway. */
    private fun revealedState(): Pair<HauntedGameState, Pair<HauntedPlayerId, HauntedPlayerId>> {
        val state = HauntedGameState.create(playerCount = 2, random = Random(42))
        val (player1, player2) = state.players
        val afterP1 = state.inspectRoom(
            player1, "H_0_0", roomA, state.piecesFor(player1, listOf(PieceStrength.TWO)),
        )
        val afterP2 = afterP1.inspectRoom(
            player2, "H_1_0", roomB, afterP1.piecesFor(player2, listOf(PieceStrength.ONE)),
        )
        return afterP2 to (player1 to player2)
    }

    @Test
    fun viewIsBoundToPlayerAndShowsOwnRevealOnly() {
        val (state, players) = revealedState()
        val (player1, player2) = players

        val view1 = state.toPlayerViewState(player1)
        assertEquals(player1, view1.playerId)
        assertEquals(state.revealedRoomCard(player1, roomA), view1.revealedRoomCard(roomA))
        // Player 2's reveal and unrevealed rooms stay hidden from player 1.
        assertNull(view1.revealedRoomCard(roomB))
        assertTrue(view1.revealedRoomCards.size == 1)

        val view2 = state.toPlayerViewState(player2)
        assertEquals(state.revealedRoomCard(player2, roomB), view2.revealedRoomCard(roomB))
        assertNull(view2.revealedRoomCard(roomA))
    }

    @Test
    fun viewHidesOtherPlayersFinds() {
        val (state, players) = revealedState()
        val (player1, player2) = players

        val view1 = state.toPlayerViewState(player1)
        val view2 = state.toPlayerViewState(player2)

        // Each view's finds are derived strictly from that player's own reveals.
        for (room in state.rooms) {
            assertEquals(state.knownRoomFinds(player1, room), view1.knownRoomFinds(room))
            assertEquals(state.knownRoomFinds(player2, room), view2.knownRoomFinds(room))
        }
    }

    @Test
    fun viewCarriesPublicBoardAndSuppliesUnchanged() {
        val (state, players) = revealedState()
        val (player1, player2) = players

        val view1 = state.toPlayerViewState(player1)
        assertEquals(state.players, view1.players)
        assertEquals(state.rooms, view1.rooms)
        assertEquals(state.hallways, view1.hallways)
        assertEquals(state.pieceSupplies, view1.pieceSupplies)

        // Supply helpers: own supply excludes the placed TWO; others' supply is public.
        // Supplies carry the same PlacedPiece objects as the hallways.
        assertEquals(state.pieceSupplies.getValue(player1), view1.mySupply)
        assertEquals(state.pieceSupplies.getValue(player2), view1.supplyOf(player2))
        assertEquals(emptyList(), view1.supplyOf(HauntedPlayerId("absent")))
    }

    @Test
    fun viewMarksOnlyTheActivePlayerAsOnTurn() {
        val initial = HauntedGameState.create(playerCount = 2, random = Random(42))
        val (player1, player2) = initial.players
        assertEquals(player1, initial.activePlayerId)
        assertTrue(initial.toPlayerViewState(player1).isMyTurn)
        assertEquals(player1, initial.toPlayerViewState(player2).activePlayerId)

        val (state, players) = revealedState()
        val (first, second) = players
        // Both players have inspected once, so the turn is back with player 1.
        assertEquals(first, state.activePlayerId)
        assertTrue(state.toPlayerViewState(first).isMyTurn)
        assertEquals(false, state.toPlayerViewState(second).isMyTurn)
    }

    @Test
    fun viewRejectsPlayerOutsideGame() {
        val state = HauntedGameState.create(playerCount = 2, random = Random(42))
        assertFailsWith<IllegalArgumentException> {
            state.toPlayerViewState(HauntedPlayerId("outsider"))
        }
    }

    @Test
    fun viewMarksGameOverAndDisablesTurnForAllPlayers() {
        val state = HauntedGameState.create(playerCount = 2, random = Random(42))
        val (first, second) = state.players
        assertNull(state.toPlayerViewState(first).scores)

        val ended = state.passTurn(first).passTurn(second)
        assertTrue(ended.isGameOver)

        val view1 = ended.toPlayerViewState(first)
        val view2 = ended.toPlayerViewState(second)
        assertTrue(view1.isGameOver)
        assertTrue(view2.isGameOver)
        assertFalse(view1.isMyTurn)
        assertFalse(view2.isMyTurn)
        assertEquals(ended.scores(), view1.scores)
        assertEquals(ended.scores(), view2.scores)
    }
}
