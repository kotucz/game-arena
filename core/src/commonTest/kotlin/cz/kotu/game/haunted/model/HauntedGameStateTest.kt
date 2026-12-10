package cz.kotu.game.haunted.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HauntedGameStateTest {
    @Test
    fun createSupportsTwoToFourPlayers() {
        (HauntedGameState.MIN_PLAYER_COUNT..HauntedGameState.MAX_PLAYER_COUNT).forEach { playerCount ->
            val gameState = HauntedGameState.create(playerCount)

            assertEquals(playerCount, gameState.players.size)
            assertEquals(playerCount, gameState.players.toSet().size)
            assertEquals(16, gameState.rooms.size)
            assertEquals((0..15).toList(), gameState.rooms.map(GridCoord::index))
            assertEquals(24, gameState.hallways.size)
        }
    }

    @Test
    fun gridCoordinatesRejectPositionsOutsideTheBoard() {
        assertFailsWith<IllegalArgumentException> { GridCoord(-1, 0) }
        assertFailsWith<IllegalArgumentException> { GridCoord(0, 4) }
    }

    @Test
    fun hallwaySlotsCoverEveryOrthogonalConnectionExactlyOnce() {
        val hallways = HallwaySlot.all()
        val horizontal = hallways.filter { it.orientation == HallwayOrientation.HORIZONTAL }
        val vertical = hallways.filter { it.orientation == HallwayOrientation.VERTICAL }

        assertEquals(12, horizontal.size)
        assertEquals(12, vertical.size)
        assertEquals(24, hallways.map(HallwaySlot::id).distinct().size)
        assertEquals(
            (0..2).flatMap { row -> (0..3).map { col -> "H_${row}_$col" } }.toSet(),
            horizontal.map(HallwaySlot::id).toSet(),
        )
        assertEquals(
            (0..3).flatMap { row -> (0..2).map { col -> "V_${row}_$col" } }.toSet(),
            vertical.map(HallwaySlot::id).toSet(),
        )
        assertEquals(
            listOf(GridCoord(0, 2), GridCoord(1, 2)),
            horizontal.first { it.id == "H_0_2" }.adjacentRooms.toList(),
        )
        assertEquals(
            listOf(GridCoord(3, 1), GridCoord(3, 2)),
            vertical.first { it.id == "V_3_1" }.adjacentRooms.toList(),
        )
    }

    @Test
    fun hallwaySlotValidatesItsPositionAndId() {
        assertFailsWith<IllegalArgumentException> {
            HallwaySlot("H_3_0", HallwayOrientation.HORIZONTAL, row = 3, col = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            HallwaySlot("V_0_3", HallwayOrientation.VERTICAL, row = 0, col = 3)
        }
        assertFailsWith<IllegalArgumentException> {
            HallwaySlot("H_0_1", HallwayOrientation.VERTICAL, row = 0, col = 1)
        }
    }

    @Test
    fun hallwayStrengthSumsPiecesByOwnerAndAcrossAllOwners() {
        val alice = HauntedPlayerId("alice")
        val bob = HauntedPlayerId("bob")
        val hallway = HallwaySlot(
            id = "H_1_2",
            orientation = HallwayOrientation.HORIZONTAL,
            row = 1,
            col = 2,
            pieces = listOf(
                PlacedPiece(alice, PieceStrength(2)),
                PlacedPiece(bob, PieceStrength(3)),
                PlacedPiece(alice, PieceStrength(4)),
            ),
        )

        assertEquals(6, hallway.strengthOf(alice))
        assertEquals(3, hallway.strengthOf(bob))
        assertEquals(9, hallway.totalStrength())
    }

    @Test
    fun createRejectsUnsupportedPlayerCounts() {
        assertFailsWith<IllegalArgumentException> {
            HauntedGameState.create(HauntedGameState.MIN_PLAYER_COUNT - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            HauntedGameState.create(HauntedGameState.MAX_PLAYER_COUNT + 1)
        }
    }
}