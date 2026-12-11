package cz.kotu.game.haunted.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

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

        repeat(9) {
            state = state.selectHallway(player, "H_0_0")
            state = state.inspectRoom(player, GridCoord(0, 0))
            placedStrengths += state.hallways.first { it.id == "H_0_0" }.pieces.last().strength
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
        assertEquals(9, state.hallways.flatMap { it.pieces }.map { it.id }.distinct().size)
        assertEquals(9, initialState.pieceSupplies.getValue(player).size)
        assertEquals(emptyList(), initialState.hallways.first { it.id == "H_0_0" }.pieces)
        assertEquals(9, state.pieceSupplies.getValue(otherPlayer).size)

        assertFailsWith<IllegalArgumentException> {
            state.selectHallway(player, "H_0_0")
        }
    }

    @Test
    fun roomInspectionPlacesAllSelectedPiecesInsteadOfOnlyTheFirst() {
        val initialState = HauntedGameState.create(2)
        val player = initialState.players.first()
        val selectedState = initialState.selectHallway(player, "H_0_0")
        val selectedPieces = listOf(PieceStrength.FOUR, PieceStrength.ONE, PieceStrength.ONE)

        val inspectedState = selectedState.inspectRoom(player, GridCoord(0, 0), selectedPieces)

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
        assertNull(inspectedState.pendingRoomInspection)
        assertNotNull(inspectedState.revealedRoomCard(player, GridCoord(0, 0)))
    }

    @Test
    fun roomInspectionRejectsSelectedPiecesThePlayerDoesNotHave() {
        val state = HauntedGameState.create(2)
        val player = state.players.first()
        val selectedState = state.selectHallway(player, "H_0_0")

        // Only two FOUR pieces exist in the starting supply.
        assertFailsWith<IllegalArgumentException> {
            selectedState.inspectRoom(
                player,
                GridCoord(0, 0),
                listOf(PieceStrength.FOUR, PieceStrength.FOUR, PieceStrength.FOUR),
            )
        }
        assertEquals(state.pieceSupplies, selectedState.pieceSupplies)
        assertEquals(state.hallways, selectedState.hallways)
        assertEquals(PendingRoomInspection(player, "H_0_0"), selectedState.pendingRoomInspection)
    }

    @Test
    fun placePieceRejectsPlayersAndHallwaysOutsideTheGame() {
        val state = HauntedGameState.create(2)

        assertFailsWith<IllegalArgumentException> {
            state.selectHallway(HauntedPlayerId("unknown"), "H_0_0")
        }
        assertFailsWith<IllegalArgumentException> {
            state.selectHallway(state.players.first(), "unknown")
        }
    }

    @Test
    fun selectingHallwayDoesNotCommitUntilRoomSelectionAndCanBeChanged() {
        val state = HauntedGameState.create(2)
        val player = state.players.first()
        val otherPlayer = state.players.last()
        val selectedState = state.selectHallway(player, "H_0_0")

        assertEquals(PendingRoomInspection(player, "H_0_0"), selectedState.pendingRoomInspection)
        assertEquals(state.pieceSupplies, selectedState.pieceSupplies)
        assertEquals(state.hallways, selectedState.hallways)
        assertFailsWith<IllegalArgumentException> {
            selectedState.selectHallway(otherPlayer, "H_0_0")
        }
        assertFailsWith<IllegalArgumentException> {
            selectedState.inspectRoom(otherPlayer, GridCoord(0, 0))
        }
        assertFailsWith<IllegalArgumentException> {
            selectedState.inspectRoom(player, GridCoord(0, 1))
        }

        val changedSelection = selectedState.selectHallway(player, "V_1_0")
        assertEquals(PendingRoomInspection(player, "V_1_0"), changedSelection.pendingRoomInspection)
        assertEquals(state.pieceSupplies, changedSelection.pieceSupplies)
        assertEquals(state.hallways, changedSelection.hallways)
        val inspectedState = changedSelection.inspectRoom(player, GridCoord(1, 0))

        assertNull(inspectedState.pendingRoomInspection)
        assertNotNull(inspectedState.revealedRoomCard(player, GridCoord(1, 0)))
        assertNull(inspectedState.revealedRoomCard(otherPlayer, GridCoord(1, 0)))
        assertEquals(8, inspectedState.pieceSupplies.getValue(player).size)
        assertEquals(emptyList(), inspectedState.hallways.first { it.id == "H_0_0" }.pieces)
        assertEquals(1, inspectedState.hallways.first { it.id == "V_1_0" }.pieces.size)
        assertFailsWith<IllegalArgumentException> {
            inspectedState.inspectRoom(player, GridCoord(1, 0))
        }
    }

    @Test
    fun inspectedRoomCardRevealsItsFindAtItsTargetRoomOnlyToThatPlayer() {
        val initialState = HauntedGameState.create(2, Random(42))
        val player = initialState.players.first()
        val otherPlayer = initialState.players.last()
        val sourceRoom = GridCoord(1, 3)
        val inspectedState = initialState.selectHallway(player, "H_0_3").inspectRoom(player, sourceRoom)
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
            state = state.selectHallway(player, hallway.id).inspectRoom(player, room)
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