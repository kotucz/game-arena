package cz.kotu.game.haunted.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HauntedGameStateTest {
    @Test
    fun createSupportsTwoToFourPlayers() {
        (HauntedGameState.MIN_PLAYER_COUNT..HauntedGameState.MAX_PLAYER_COUNT).forEach { playerCount ->
            val gameState = HauntedGameState.create(playerCount)

            assertEquals(playerCount, gameState.players.size)
            assertEquals(playerCount, gameState.players.toSet().size)
            assertEquals(playerCount, gameState.pieceSupplies.size)
            gameState.pieceSupplies.values.forEach { supply ->
                assertEquals(9, supply.size)
                assertEquals(
                    mapOf(
                        PieceStrength.ONE to 4,
                        PieceStrength.TWO to 3,
                        PieceStrength.FOUR to 2,
                    ),
                    supply.groupingBy { it }.eachCount(),
                )
            }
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
                PlacedPiece("alice-1", alice, PieceStrength.TWO),
                PlacedPiece("bob-1", bob, PieceStrength.ONE),
                PlacedPiece("alice-2", alice, PieceStrength.FOUR),
            ),
        )

        assertEquals(6, hallway.strengthOf(alice))
        assertEquals(1, hallway.strengthOf(bob))
        assertEquals(7, hallway.totalStrength())
    }

    @Test
    fun roomSelectionUsesTheFirstAvailableStrengthAndUpdatesOnlyThatPlayer() {
        val initialState = HauntedGameState.create(2)
        val player = initialState.players.first()
        val otherPlayer = initialState.players.last()
        var state = initialState
        val placedStrengths = mutableListOf<PieceStrength>()

        // Turns alternate between the players, so the other player spends
        // their turns in a hallway of their own while [player] empties their
        // supply piece by piece in H_0_0.
        repeat(9) {
            state = state.inspectRoom(player, "H_0_0", GridCoord(0, 0))
            placedStrengths += state.hallways.first { it.id == "H_0_0" }.pieces.last().strength
            state = state.inspectRoom(otherPlayer, "H_0_1", GridCoord(0, 1))
        }

        assertEquals(
            listOf(
                PieceStrength.ONE,
                PieceStrength.ONE,
                PieceStrength.ONE,
                PieceStrength.ONE,
                PieceStrength.TWO,
                PieceStrength.TWO,
                PieceStrength.TWO,
                PieceStrength.FOUR,
                PieceStrength.FOUR,
            ),
            placedStrengths,
        )
        assertEquals(emptyList(), state.pieceSupplies.getValue(player))
        assertEquals(9, state.hallways.first { it.id == "H_0_0" }.pieces.size)
        assertEquals(18, state.hallways.flatMap { it.pieces }.map { it.id }.distinct().size)
        assertEquals(9, initialState.pieceSupplies.getValue(player).size)
        assertEquals(emptyList(), initialState.hallways.first { it.id == "H_0_0" }.pieces)
        assertEquals(emptyList(), state.pieceSupplies.getValue(otherPlayer))

        assertFailsWith<IllegalArgumentException> {
            state.inspectRoom(state.activePlayerId, "H_0_0", GridCoord(0, 0))
        }
    }

    @Test
    fun inspectRoomRejectsOutOfTurnPlayerAndAdvancesTheTurn() {
        val state = HauntedGameState.create(3)
        val (first, second, third) = state.players
        assertEquals(first, state.activePlayerId)

        // Only the active player may inspect; rejected turns do not pass play.
        assertFailsWith<IllegalArgumentException> {
            state.inspectRoom(second, "H_0_0", GridCoord(0, 0))
        }
        assertFailsWith<IllegalArgumentException> {
            state.inspectRoom(third, "H_0_0", GridCoord(0, 0))
        }

        val afterFirst = state.inspectRoom(first, "H_0_0", GridCoord(0, 0))
        assertEquals(second, afterFirst.activePlayerId)
        assertFailsWith<IllegalArgumentException> {
            afterFirst.inspectRoom(first, "H_0_1", GridCoord(0, 1))
        }

        val afterSecond = afterFirst.inspectRoom(second, "H_0_1", GridCoord(0, 1))
        assertEquals(third, afterSecond.activePlayerId)

        val afterThird = afterSecond.inspectRoom(third, "H_0_2", GridCoord(0, 2))
        assertEquals(first, afterThird.activePlayerId)
    }

    @Test
    fun passTurnAdvancesTheTurnWithoutPlacingPiecesOrRevealingACard() {
        val state = HauntedGameState.create(3)
        val (first, second, third) = state.players

        // Only the active player may pass.
        assertFailsWith<IllegalArgumentException> { state.passTurn(second) }
        assertFailsWith<IllegalArgumentException> { state.passTurn(HauntedPlayerId("unknown")) }

        val afterFirstPass = state.passTurn(first)
        assertEquals(second, afterFirstPass.activePlayerId)
        assertEquals(state.pieceSupplies, afterFirstPass.pieceSupplies)
        assertEquals(state.hallways, afterFirstPass.hallways)
        assertNull(afterFirstPass.revealedRoomCard(first, GridCoord(0, 0)))

        // Passing again (now out of turn for the first player) is rejected,
        // while successive passes cycle through every player.
        assertFailsWith<IllegalArgumentException> { afterFirstPass.passTurn(first) }
        val afterSecondPass = afterFirstPass.passTurn(second)
        assertEquals(third, afterSecondPass.activePlayerId)
        assertEquals(first, afterSecondPass.passTurn(third).activePlayerId)
    }

    @Test
    fun passTurnSkipsPlayersWhoHaveRunOutOfPieces() {
        var state = HauntedGameState.create(2)
        val (first, second) = state.players

        // The first player spends every piece while the second passes each
        // turn, so the turn keeps coming back to the first player.
        repeat(9) {
            state = state.inspectRoom(first, "H_0_0", GridCoord(0, 0))
            if (state.activePlayerId == second) {
                state = state.passTurn(second)
            }
        }

        assertEquals(emptyList(), state.pieceSupplies.getValue(first))
        // With only the second player left holding pieces, passing hands the
        // turn straight back to them instead of to the exhausted player.
        assertEquals(second, state.activePlayerId)
        assertEquals(second, state.passTurn(second).activePlayerId)
    }

    @Test
    fun turnSkipsPlayersWhoHaveRunOutOfPieces() {
        var state = HauntedGameState.create(3)

        // Play until nobody has pieces left; exhausted players are skipped
        // instead of becoming active with no legal inspection to make.
        var turns = 0
        while (state.pieceSupplies.values.any { it.isNotEmpty() }) {
            assertTrue(
                state.pieceSupplies.getValue(state.activePlayerId).isNotEmpty(),
                "Active player ${state.activePlayerId} has no pieces on turn $turns",
            )
            state = state.inspectRoom(state.activePlayerId, "H_0_0", GridCoord(0, 0))
            turns++
            check(turns <= 27) { "Game should end after 3 players spent 9 pieces each." }
        }

        assertEquals(27, turns)
        state.pieceSupplies.values.forEach { assertEquals(emptyList(), it) }
    }

    @Test
    fun roomInspectionPlacesAllSelectedPiecesInsteadOfOnlyTheFirst() {
        val initialState = HauntedGameState.create(2)
        val player = initialState.players.first()
        val selectedPieces = listOf(PieceStrength.FOUR, PieceStrength.ONE, PieceStrength.ONE)

        val inspectedState = initialState.inspectRoom(player, "H_0_0", GridCoord(0, 0), selectedPieces)

        val placedPieces = inspectedState.hallways.first { it.id == "H_0_0" }.pieces
        assertEquals(selectedPieces, placedPieces.map(PlacedPiece::strength))
        assertEquals(selectedPieces.size, placedPieces.map(PlacedPiece::id).distinct().size)
        assertEquals(
            listOf(
                PieceStrength.ONE,
                PieceStrength.ONE,
                PieceStrength.TWO,
                PieceStrength.TWO,
                PieceStrength.TWO,
                PieceStrength.FOUR,
            ),
            inspectedState.pieceSupplies.getValue(player),
        )
        assertNotNull(inspectedState.revealedRoomCard(player, GridCoord(0, 0)))
    }

    @Test
    fun roomInspectionRejectsSelectedPiecesThePlayerDoesNotHave() {
        val state = HauntedGameState.create(2)
        val player = state.players.first()

        // Only two FOUR pieces exist in the starting supply.
        assertFailsWith<IllegalArgumentException> {
            state.inspectRoom(
                player,
                "H_0_0",
                GridCoord(0, 0),
                listOf(PieceStrength.FOUR, PieceStrength.FOUR, PieceStrength.FOUR),
            )
        }
    }

    @Test
    fun placePieceRejectsPlayersAndHallwaysOutsideTheGame() {
        val state = HauntedGameState.create(2)

        assertFailsWith<IllegalArgumentException> {
            state.inspectRoom(HauntedPlayerId("unknown"), "H_0_0", GridCoord(0, 0))
        }
        assertFailsWith<IllegalArgumentException> {
            state.inspectRoom(state.players.first(), "unknown", GridCoord(0, 0))
        }
    }

    @Test
    fun inspectRoomPlacesPiecesOnlyInTheChosenHallwayAndRevealsItsRoom() {
        val state = HauntedGameState.create(2)
        val player = state.players.first()
        val otherPlayer = state.players.last()

        // (0, 1) is not adjacent to H_0_0, so the turn is rejected.
        assertFailsWith<IllegalArgumentException> {
            state.inspectRoom(player, "H_0_0", GridCoord(0, 1))
        }

        val inspectedState = state.inspectRoom(player, "V_1_0", GridCoord(1, 0))
        assertNotNull(inspectedState.revealedRoomCard(player, GridCoord(1, 0)))
        assertNull(inspectedState.revealedRoomCard(otherPlayer, GridCoord(1, 0)))
        assertEquals(8, inspectedState.pieceSupplies.getValue(player).size)
        assertEquals(emptyList(), inspectedState.hallways.first { it.id == "H_0_0" }.pieces)
        assertEquals(1, inspectedState.hallways.first { it.id == "V_1_0" }.pieces.size)
    }

    @Test
    fun inspectedRoomCardRevealsItsFindAtItsTargetRoomOnlyToThatPlayer() {
        val initialState = HauntedGameState.create(2, Random(42))
        val player = initialState.players.first()
        val otherPlayer = initialState.players.last()
        val sourceRoom = GridCoord(1, 3)
        val inspectedState = initialState.inspectRoom(player, "H_0_3", sourceRoom)
        val card = inspectedState.revealedRoomCard(player, sourceRoom)!!
        val targetRoom = card.pointer.targetFrom(sourceRoom)

        assertEquals(
            listOf(KnownRoomFind(sourceRoom, card.find)),
            inspectedState.knownRoomFinds(player, targetRoom),
        )
        assertEquals(emptyList(), inspectedState.knownRoomFinds(otherPlayer, targetRoom))
        assertNull(inspectedState.revealedRoomCard(player, targetRoom))
        assertEquals(emptyList(), initialState.knownRoomFinds(player, targetRoom))
    }

    @Test
    fun randomizedRoomCardsAreUniqueAndRepeatableWithTheSameSeed() {
        val randomSeed = 42
        val firstGame = inspectEveryRoom(HauntedGameState.create(2, Random(randomSeed)))
        val secondGame = inspectEveryRoom(HauntedGameState.create(2, Random(randomSeed)))

        assertEquals(firstGame, secondGame)
        assertEquals(GridCoord.all.size, firstGame.values.map(RoomCard::id).distinct().size)

        val setsByRow = firstGame.entries.groupBy { it.key.row }.mapValues { (_, roomCards) ->
            roomCards.map { it.value.set }.toSet()
        }
        assertEquals(GridCoord.GRID_SIZE, setsByRow.size)
        assertEquals(setOf(1), setsByRow.values.map { it.size }.toSet())
        assertEquals(RoomCardSet.entries.toSet(), setsByRow.values.map { it.single() }.toSet())
        setsByRow.keys.forEach { row ->
            val rowCards = firstGame.filterKeys { it.row == row }.values
            assertEquals(RoomCardPointer.entries.toSet(), rowCards.map(RoomCard::pointer).toSet())
        }
    }

    @Test
    fun roomCardDeckHasOneOrdinalMatchedCursePerSet() {
        val cards = RoomCard.all()

        assertEquals(16, cards.size)
        assertEquals(16, cards.map(RoomCard::id).distinct().size)
        RoomCardSet.entries.forEach { set ->
            val setCards = cards.filter { it.set == set }
            assertEquals(RoomCardPointer.entries.toSet(), setCards.map(RoomCard::pointer).toSet())
            assertEquals(1, setCards.count { it.find == RoomCardFind.CURSE })
            assertEquals(
                set.ordinal,
                setCards.single { it.find == RoomCardFind.CURSE }.pointer.ordinal,
            )
        }
    }

    @Test
    fun roomCardPointersResolveEveryRoomOnTheBoard() {
        val expectedTargetIndexes = mapOf(
            RoomCardPointer.DIAGONAL to listOf(10, 11, 8, 9, 14, 15, 12, 13, 2, 3, 0, 1, 6, 7, 4, 5),
            RoomCardPointer.QUADRANT to listOf(5, 4, 7, 6, 1, 0, 3, 2, 13, 12, 15, 14, 9, 8, 11, 10),
            RoomCardPointer.CLOCKWISE to listOf(2, 3, 7, 11, 1, 10, 9, 15, 0, 6, 5, 14, 4, 8, 12, 13),
            RoomCardPointer.MIRROR to listOf(12, 13, 14, 15, 8, 9, 10, 11, 4, 5, 6, 7, 0, 1, 2, 3),
        )

        expectedTargetIndexes.forEach { (pointer, targetIndexes) ->
            assertEquals(
                targetIndexes.map(GridCoord.all::get),
                GridCoord.all.map(pointer::targetFrom),
                "Unexpected destinations for $pointer",
            )
        }
    }

    @Test
    fun roomCardsRejectFindsThatDoNotMatchTheirSetAndPointer() {
        assertFailsWith<IllegalArgumentException> {
            RoomCard(RoomCardSet.A, RoomCardPointer.DIAGONAL, RoomCardFind.GEM)
        }
        assertFailsWith<IllegalArgumentException> {
            RoomCard(RoomCardSet.B, RoomCardPointer.QUADRANT, RoomCardFind.GEM)
        }
        assertFailsWith<IllegalArgumentException> {
            RoomCard(RoomCardSet.D, RoomCardPointer.MIRROR, RoomCardFind.GEM)
        }
    }

    private fun inspectEveryRoom(initialState: HauntedGameState): Map<GridCoord, RoomCard> {
        var state = initialState
        val revealedCards = mutableMapOf<GridCoord, RoomCard>()

        GridCoord.all.forEachIndexed { index, room ->
            val player = state.players[index % state.players.size]
            val hallway = state.hallways.first { room in it.adjacentRooms.toList() }
            state = state.inspectRoom(player, hallway.id, room)
            revealedCards[room] = state.revealedRoomCard(player, room)!!
        }

        return revealedCards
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