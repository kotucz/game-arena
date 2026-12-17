package cz.kotu.game.haunted.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Resolve strengths to the player's actual supply pieces, in order. */
internal fun HauntedGameState.piecesFor(
    playerId: HauntedPlayerId,
    strengths: List<PieceStrength>,
): List<PlacedPiece> {
    val remaining = pieceSupplies.getValue(playerId).toMutableList()
    return strengths.map { strength ->
        val index = remaining.indexOfFirst { it.strength == strength }
        require(index >= 0) { "Player $playerId has no $strength left in test fixture" }
        remaining.removeAt(index)
    }
}

class HauntedGameStateTest {
    @Test
    fun preferredPiecesForHallwayPrefersHighStrength() {
        val playerId = HauntedPlayerId("haunted-player-1")
        val opponentId = HauntedPlayerId("haunted-player-2")
        val state = HauntedGameState.create(playerCount = 2)
        val supply = state.pieceSupplies.getValue(playerId)

        val emptyHallwayPieces = HauntedGameState.preferredPiecesForHallway(
            playerId,
            state.hallways.first(),
            supply,
        )
        assertEquals(listOf(supply.maxBy { it.strength.value }), emptyHallwayPieces)

        val opponentPiece = PlacedPiece(
            id = "opponent-piece",
            ownerId = opponentId,
            strength = PieceStrength.FOUR,
        )
        val contestedHallway = state.hallways.first().copy(
            pieces = listOf(opponentPiece),
        )
        val contestedPieces = HauntedGameState.preferredPiecesForHallway(
            playerId,
            contestedHallway,
            supply,
        )

        assertEquals(8, contestedPieces.sumOf { it.strength.value })
        assertEquals(
            contestedPieces.map { it.strength.value }.sortedDescending(),
            contestedPieces.map { it.strength.value },
        )

        val insufficientPieces = HauntedGameState.preferredPiecesForHallway(
            playerId,
            contestedHallway,
            listOf(supply.first()),
        )
        assertEquals(
            listOf(supply.first()),
            insufficientPieces,
        )
    }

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
                    supply.groupingBy { it.strength }.eachCount(),
                )
            }
            assertEquals(16, gameState.rooms.size)
            assertEquals((0..15).toList(), gameState.rooms.map(GridCoord::index))
            assertEquals(24, gameState.hallways.size)
            // Every physical piece has a unique, stable string ID.
            val pieceIds = gameState.pieceSupplies.values.flatten().map(PlacedPiece::id)
            assertEquals(playerCount * 9, pieceIds.size)
            assertEquals(pieceIds.size, pieceIds.distinct().size)
            gameState.pieceSupplies.forEach { (owner, supply) ->
                supply.forEach { piece -> assertEquals(owner, piece.ownerId) }
            }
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
                PlacedPiece(id = "haunted-piece-alice-1", ownerId = alice, strength = PieceStrength.TWO),
                PlacedPiece(id = "haunted-piece-bob-2", ownerId = bob, strength = PieceStrength.ONE),
                PlacedPiece(id = "haunted-piece-alice-3", ownerId = alice, strength = PieceStrength.FOUR),
            ),
        )

        assertEquals(6, hallway.strengthOf(alice))
        assertEquals(1, hallway.strengthOf(bob))
        assertEquals(7, hallway.totalStrength())
    }

    @Test
    fun roomSelectionUsesHighestAvailableStrengthAndUpdatesOnlyThatPlayer() {
        val initialState = HauntedGameState.create(2)
        val player = initialState.players.first()
        val otherPlayer = initialState.players.last()
        var state = initialState
        val placedStrengths = mutableListOf<PieceStrength>()

        // Turns alternate between the players, so the other player spends
        // their turns in hallways of their own while [player] empties their
        // supply piece by piece, each time in a fresh hallway (a hallway
        // holding a player's own pieces may not be chosen again).
        repeat(9) { index ->
            val playerHallway = state.hallways[index]
            state = state.inspectRoom(player, playerHallway.id, playerHallway.adjacentRooms.first)
            placedStrengths += state.hallways.first { it.id == playerHallway.id }.pieces.last().strength
            val otherHallway = state.hallways[9 + index]
            state = state.inspectRoom(otherPlayer, otherHallway.id, otherHallway.adjacentRooms.first)
        }

        assertEquals(
            listOf(
                PieceStrength.FOUR,
                PieceStrength.FOUR,
                PieceStrength.TWO,
                PieceStrength.TWO,
                PieceStrength.TWO,
                PieceStrength.ONE,
                PieceStrength.ONE,
                PieceStrength.ONE,
                PieceStrength.ONE,
            ),
            placedStrengths,
        )
        assertEquals(emptyList(), state.pieceSupplies.getValue(player))
        assertEquals(9, state.hallways.flatMap { it.pieces }.count { it.ownerId == player })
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
        // while successive passes advance through every player until all pass.
        assertFailsWith<IllegalArgumentException> { afterFirstPass.passTurn(first) }
        val afterSecondPass = afterFirstPass.passTurn(second)
        assertEquals(third, afterSecondPass.activePlayerId)
        assertFalse(afterSecondPass.isGameOver)

        val afterThirdPass = afterSecondPass.passTurn(third)
        assertTrue(afterThirdPass.isGameOver)
        assertEquals(3, afterThirdPass.consecutivePasses)
        assertFailsWith<IllegalArgumentException> { afterThirdPass.passTurn(afterThirdPass.activePlayerId) }
        val hallway = afterThirdPass.hallways.first()
        assertFailsWith<IllegalArgumentException> {
            afterThirdPass.inspectRoom(afterThirdPass.activePlayerId, hallway.id, hallway.adjacentRooms.first)
        }
    }

    @Test
    fun inspectRoomResetsConsecutivePasses() {
        val state = HauntedGameState.create(3)
        val (first, second, third) = state.players

        val afterTwoPasses = state.passTurn(first).passTurn(second)
        assertEquals(2, afterTwoPasses.consecutivePasses)
        assertFalse(afterTwoPasses.isGameOver)

        val hallway = afterTwoPasses.hallways.first()
        val afterInspect = afterTwoPasses.inspectRoom(third, hallway.id, hallway.adjacentRooms.first)
        assertEquals(0, afterInspect.consecutivePasses)
        assertFalse(afterInspect.isGameOver)

        // All three players must pass consecutively after the inspection to end the game.
        val afterNextTwoPasses = afterInspect.passTurn(first).passTurn(second)
        assertFalse(afterNextTwoPasses.isGameOver)
        assertTrue(afterNextTwoPasses.passTurn(third).isGameOver)
    }

    @Test
    fun placingLastPieceGivesEveryPlayerIncludingExhaustedPlayerOneMoreTurn() {
        var state = HauntedGameState.create(3)
        val (first, second, third) = state.players

        // First player spends all 9 pieces while second and third inspect/pass;
        // on the 9th turn first places their last piece, triggering the final round.
        repeat(8) { index ->
            val hallway = state.hallways[index]
            state = state.inspectRoom(first, hallway.id, hallway.adjacentRooms.first)
            state = state.passTurn(second)
            state = state.passTurn(third)
        }
        assertFalse(state.isGameOver)
        assertNull(state.remainingFinalTurns)

        val ninthHallway = state.hallways[8]
        state = state.inspectRoom(first, ninthHallway.id, ninthHallway.adjacentRooms.first)
        assertEquals(emptyList(), state.pieceSupplies.getValue(first))
        assertEquals(3, state.remainingFinalTurns)
        assertFalse(state.isGameOver)
        assertEquals(second, state.activePlayerId)

        // Turn 1 of final round: second inspects.
        val secondHallway = state.hallways[9]
        state = state.inspectRoom(second, secondHallway.id, secondHallway.adjacentRooms.first)
        assertEquals(2, state.remainingFinalTurns)
        assertFalse(state.isGameOver)
        assertEquals(third, state.activePlayerId)

        // Turn 2 of final round: third passes.
        state = state.passTurn(third)
        assertEquals(1, state.remainingFinalTurns)
        assertFalse(state.isGameOver)
        // The exhausted first player is NOT skipped — they get one more turn.
        assertEquals(first, state.activePlayerId)

        // Turn 3 of final round: first passes (no pieces left), ending the game.
        state = state.passTurn(first)
        assertEquals(0, state.remainingFinalTurns)
        assertTrue(state.isGameOver)
        assertFailsWith<IllegalArgumentException> { state.passTurn(state.activePlayerId) }
    }

    @Test
    fun exhaustedPlayerCanInspectOnFinalTurnIfPiecesWereDisplaced() {
        var state = HauntedGameState.create(2)
        val (first, second) = state.players

        // First player places all 9 pieces (spending a ONE on H_0_0 last).
        val firstHallways = state.hallways.take(9)
        repeat(8) { index ->
            val piece = state.pieceSupplies.getValue(first).last()
            state = state.inspectRoom(
                first,
                firstHallways[index].id,
                firstHallways[index].adjacentRooms.first,
                listOf(piece),
            )
            state = state.passTurn(second)
        }
        val lastPiece = state.pieceSupplies.getValue(first).single()
        assertEquals(PieceStrength.ONE, lastPiece.strength)
        state = state.inspectRoom(
            first,
            firstHallways[8].id,
            firstHallways[8].adjacentRooms.first,
            listOf(lastPiece),
        )
        assertEquals(emptyList(), state.pieceSupplies.getValue(first))
        assertEquals(2, state.remainingFinalTurns)
        assertEquals(second, state.activePlayerId)

        // Second player displaces first's ONE with a TWO, returning it to first's supply.
        val replacement = state.piecesFor(second, listOf(PieceStrength.TWO))
        state = state.inspectRoom(
            second,
            firstHallways[8].id,
            firstHallways[8].adjacentRooms.first,
            replacement,
        )
        assertEquals(listOf(lastPiece), state.pieceSupplies.getValue(first))
        assertEquals(1, state.remainingFinalTurns)
        assertFalse(state.isGameOver)
        assertEquals(first, state.activePlayerId)

        // First player uses the returned piece on their final turn, and the game ends.
        val freshHallway = state.hallways[9]
        state = state.inspectRoom(first, freshHallway.id, freshHallway.adjacentRooms.first, listOf(lastPiece))
        assertEquals(0, state.remainingFinalTurns)
        assertTrue(state.isGameOver)
    }

    @Test
    fun secondPlayerEmptyingSupplyDuringFinalRoundDoesNotExtendFinalRound() {
        var state = HauntedGameState.create(3)
        val (first, second, third) = state.players

        // First player places all 9 pieces in one turn; second places 8 pieces
        // across turns while third passes, so second has 1 piece left.
        // Simpler: first places all 9 pieces in one turn on H_0_0.
        state = state.inspectRoom(first, "H_0_0", GridCoord(0, 0), state.pieceSupplies.getValue(first))
        assertEquals(3, state.remainingFinalTurns)
        assertEquals(second, state.activePlayerId)

        // Second player places all 9 of their pieces on their final turn.
        state = state.inspectRoom(second, "H_0_1", GridCoord(0, 1), state.pieceSupplies.getValue(second))
        assertEquals(2, state.remainingFinalTurns)
        assertFalse(state.isGameOver)
        assertEquals(third, state.activePlayerId)

        // Third and first complete their one remaining turn; game ends without extending.
        state = state.passTurn(third)
        assertEquals(1, state.remainingFinalTurns)
        assertFalse(state.isGameOver)
        assertEquals(first, state.activePlayerId)

        state = state.passTurn(first)
        assertEquals(0, state.remainingFinalTurns)
        assertTrue(state.isGameOver)
    }

    @Test
    fun inspectRoomRejectsHallwayThatAlreadyContainsOwnPieces() {
        val state = HauntedGameState.create(2)
        val (first, second) = state.players

        var afterFirst =
            state.inspectRoom(first, "H_0_0", GridCoord(0, 0), state.piecesFor(first, listOf(PieceStrength.ONE)))
        afterFirst = afterFirst.inspectRoom(second, "H_0_1", GridCoord(0, 1))

        // Even a FOUR (which would double the ONE already there) may not be
        // added to a hallway holding the first player's own pieces.
        assertFailsWith<IllegalArgumentException> {
            afterFirst.inspectRoom(
                first,
                "H_0_0",
                GridCoord(1, 0),
                afterFirst.piecesFor(first, listOf(PieceStrength.FOUR)),
            )
        }
        // The rejected turn does not pass play: the first player can still
        // inspect from a different hallway.
        val afterRetry = afterFirst.inspectRoom(first, "H_0_2", GridCoord(0, 2))
        assertEquals(second, afterRetry.activePlayerId)
        assertEquals(1, afterRetry.hallways.first { it.id == "H_0_0" }.pieces.size)
    }

    @Test
    fun replacingOpponentPiecesRequiresAtLeastDoubleAndReturnsThemToSupply() {
        val initialState = HauntedGameState.create(2)
        val (first, second) = initialState.players

        // The first player holds H_0_0 with a single TWO (strength 2).
        val afterFirst = initialState.inspectRoom(
            first,
            "H_0_0",
            GridCoord(0, 0),
            initialState.piecesFor(first, listOf(PieceStrength.TWO)),
        )
        assertEquals(8, afterFirst.pieceSupplies.getValue(first).size)

        // Less than double (2 < 4) cannot replace it, and the turn stays.
        assertFailsWith<IllegalArgumentException> {
            afterFirst.inspectRoom(
                second,
                "H_0_0",
                GridCoord(1, 0),
                afterFirst.piecesFor(second, listOf(PieceStrength.TWO)),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            afterFirst.inspectRoom(
                second,
                "H_0_0",
                GridCoord(1, 0),
                afterFirst.piecesFor(second, listOf(PieceStrength.ONE, PieceStrength.ONE)),
            )
        }

        // Exactly double (4) replaces: the TWO returns to the first player's
        // supply (restoring their full starting supply, in supply order) and
        // only the second player's FOUR remains in the hallway.
        val afterReplacement =
            afterFirst.inspectRoom(
                second,
                "H_0_0",
                GridCoord(1, 0),
                afterFirst.piecesFor(second, listOf(PieceStrength.FOUR)),
            )
        val hallway = afterReplacement.hallways.first { it.id == "H_0_0" }
        assertEquals(listOf(PieceStrength.FOUR), hallway.pieces.map { it.strength })
        assertEquals(listOf(second), hallway.pieces.map { it.ownerId })
        assertEquals(initialState.pieceSupplies.getValue(first), afterReplacement.pieceSupplies.getValue(first))
        assertEquals(8, afterReplacement.pieceSupplies.getValue(second).size)
        assertEquals(first, afterReplacement.activePlayerId)
    }

    @Test
    fun replacingWithMoreThanDoubleAlsoReturnsOpponentPieces() {
        val state = HauntedGameState.create(2)
        val (first, second) = state.players

        // The first player holds H_0_0 with a ONE; FOUR + ONE (5 >= 2) replaces it.
        var game = state.inspectRoom(first, "H_0_0", GridCoord(0, 0), state.piecesFor(first, listOf(PieceStrength.ONE)))
        game = game.inspectRoom(
            second,
            "H_0_0",
            GridCoord(1, 0),
            game.piecesFor(second, listOf(PieceStrength.FOUR, PieceStrength.ONE)),
        )

        assertEquals(
            listOf(PieceStrength.FOUR, PieceStrength.ONE),
            game.hallways.first { it.id == "H_0_0" }.pieces.map { it.strength },
        )
        assertEquals(state.pieceSupplies.getValue(first), game.pieceSupplies.getValue(first))
    }

    @Test
    fun returnedPiecesKeepTheirIdWhenPlacedAgain() {
        val state = HauntedGameState.create(2)
        val (first, second) = state.players

        // IDs are assigned once at creation and remain stable across placements.
        var game = state.inspectRoom(
            first, "H_0_0", GridCoord(0, 0), state.piecesFor(first, listOf(PieceStrength.ONE)),
        )
        game = game.inspectRoom(
            second, "H_0_2", GridCoord(0, 2), game.piecesFor(second, listOf(PieceStrength.ONE)),
        )
        game = game.inspectRoom(
            first, "H_0_1", GridCoord(0, 1), game.piecesFor(first, listOf(PieceStrength.ONE)),
        )
        // Second player replaces the first player's ONE in H_0_0 with a
        // TWO (strength 2 is double 1); the ONE returns to the first
        // player's supply as the same piece.
        game = game.inspectRoom(
            second, "H_0_0", GridCoord(1, 0), game.piecesFor(second, listOf(PieceStrength.TWO)),
        )
        // The first player places again (the returned ONE is first in supply).
        game = game.inspectRoom(first, "H_0_3", GridCoord(0, 3))

        // The re-placed ONE is the very piece sitting first in the initial
        // supply, not a fresh piece minted on placement.
        assertEquals(
            state.pieceSupplies.getValue(first).first(),
            game.hallways.first { it.id == "H_0_3" }.pieces.single(),
        )
        val placedIds = game.hallways.flatMap { it.pieces }.map { it.id }
        assertEquals(placedIds.size, placedIds.distinct().size)
        val allPieceIds = game.pieceSupplies.values.flatten().map { it.id } +
                game.hallways.flatMap { hallway -> hallway.pieces.map { it.id } }
        assertEquals(18, allPieceIds.distinct().size)
        assertEquals(
            listOf("haunted-piece-${first.value}-1", "haunted-piece-${first.value}-2"),
            game.hallways.flatMap { it.pieces }.filter { it.ownerId == first }.map { it.id }.sorted(),
        )
    }

    @Test
    fun roomInspectionPlacesAllSelectedPiecesInsteadOfOnlyTheFirst() {
        val initialState = HauntedGameState.create(2)
        val player = initialState.players.first()
        val selectedPieces =
            initialState.piecesFor(player, listOf(PieceStrength.FOUR, PieceStrength.ONE, PieceStrength.ONE))

        val inspectedState = initialState.inspectRoom(player, "H_0_0", GridCoord(0, 0), selectedPieces)

        val placedPieces = inspectedState.hallways.first { it.id == "H_0_0" }.pieces
        // The exact supply pieces move to the hallway, unchanged.
        assertEquals(selectedPieces, placedPieces)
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
            inspectedState.pieceSupplies.getValue(player).map { it.strength },
        )
        assertNotNull(inspectedState.revealedRoomCard(player, GridCoord(0, 0)))
    }

    @Test
    fun roomInspectionRejectsSelectedPiecesThePlayerDoesNotHave() {
        val state = HauntedGameState.create(2)
        val player = state.players.first()

        // Another player's piece is not in this player's supply.
        val foreignPiece = state.pieceSupplies.getValue(state.players.last())
            .first { it.strength == PieceStrength.FOUR }
        assertFailsWith<IllegalArgumentException> {
            state.inspectRoom(player, "H_0_0", GridCoord(0, 0), listOf(foreignPiece))
        }
        // The same piece cannot be placed twice in one turn.
        val ownFour = state.piecesFor(player, listOf(PieceStrength.FOUR)).single()
        assertFailsWith<IllegalArgumentException> {
            state.inspectRoom(player, "H_0_0", GridCoord(0, 0), listOf(ownFour, ownFour))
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
            // Prefer a fresh hallway per room: occupied hallways may not be
            // reused by their owner. The last room(s) may have no fresh
            // hallway left, so fall back to replacing another player's
            // hallway with at least double its strength.
            val hallway = state.hallways.firstOrNull {
                room in it.adjacentRooms.toList() && it.pieces.isEmpty()
            } ?: state.hallways.first {
                room in it.adjacentRooms.toList() && it.pieces.isNotEmpty() &&
                        it.pieces.all { piece -> piece.ownerId != player }
            }
            val requiredStrength = 2 * hallway.totalStrength()
            val selectedPieces = buildList {
                var placedStrength = 0
                for (piece in state.pieceSupplies.getValue(player).sortedByDescending { it.strength.value }) {
                    if (placedStrength >= requiredStrength) break
                    add(piece)
                    placedStrength += piece.strength.value
                }
            }
            state = state.inspectRoom(player, hallway.id, room, selectedPieces)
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

    @Test
    fun scoresRequireGameOver() {
        val state = HauntedGameState.create(2)
        assertFailsWith<IllegalArgumentException> { state.scores() }
    }

    @Test
    fun scoresDistributeGemPointsByOccupiedHallwayCountIgnoringPieceStrength() {
        val mirrorGem = RoomCard(RoomCardSet.B, RoomCardPointer.MIRROR, RoomCardFind.GEM)
        val roomCards = GridCoord.all.associateWith { mirrorGem }
        var state = HauntedGameState.create(playerCount = 2, roomCardsByRoom = roomCards)
        val (first, second) = state.players

        // First occupies 2 hallways adjacent to (1, 1) with strength 1 each;
        // second occupies 1 hallway adjacent to (1, 1) with strength 4.
        state = state.inspectRoom(first, "H_0_1", GridCoord(1, 1), state.piecesFor(first, listOf(PieceStrength.ONE)))
        state = state.inspectRoom(second, "V_1_0", GridCoord(1, 1), state.piecesFor(second, listOf(PieceStrength.FOUR)))
        state = state.inspectRoom(first, "H_1_1", GridCoord(1, 1), state.piecesFor(first, listOf(PieceStrength.ONE)))
        state = state.passTurn(second).passTurn(first)
        assertTrue(state.isGameOver)

        val scores = state.scores()
        // Gem rooms with occupied adjacent hallways:
        // (0, 1): H_0_1 (first) -> 12
        // (1, 0): V_1_0 (second) -> 12
        // (1, 1): H_0_1 (first), H_1_1 (first), V_1_0 (second) -> 8 to first, 4 to second
        // (2, 1): H_1_1 (first) -> 12
        // Total gem points: first = 12 + 8 + 12 = 32, second = 12 + 4 = 16.
        // Remaining supply strength: first = 18 - 2 = 16 (x4 = 64), second = 18 - 4 = 14 (x4 = 56).
        assertEquals(HauntedPlayerScore(first, gemPoints = 32, supplyPoints = 64), scores[first])
        assertEquals(HauntedPlayerScore(second, gemPoints = 16, supplyPoints = 56), scores[second])

        val awards = state.finalRoomAwardsByRoom()
        assertEquals(
            listOf(
                HauntedRoomAward("H_0_1", first, 4),
                HauntedRoomAward("H_1_1", first, 4),
                HauntedRoomAward("V_1_0", second, 4),
            ),
            awards.getValue(GridCoord(1, 1)),
        )
        assertEquals(listOf(HauntedRoomAward("H_0_1", first, 12)), awards.getValue(GridCoord(0, 1)))
    }

    @Test
    fun scoresIgnorePiecesInHallwaysAdjacentToCursedRoom() {
        val mirrorGem = RoomCard(RoomCardSet.B, RoomCardPointer.MIRROR, RoomCardFind.GEM)
        val mirrorCurse = RoomCard(RoomCardSet.D, RoomCardPointer.MIRROR, RoomCardFind.CURSE)
        // (3, 0) MIRROR points to (0, 0), placing a curse in (0, 0).
        val roomCards = GridCoord.all.associateWith { room ->
            if (room == GridCoord(3, 0)) mirrorCurse else mirrorGem
        }
        var state = HauntedGameState.create(playerCount = 2, roomCardsByRoom = roomCards)
        val (first, second) = state.players

        // H_0_0 is between cursed (0, 0) and gem (1, 0); first collects 0 points from it.
        // H_1_0 is between gem (1, 0) and gem (2, 0); second collects all 24 gem points.
        state = state.inspectRoom(first, "H_0_0", GridCoord(1, 0), state.piecesFor(first, listOf(PieceStrength.ONE)))
        state = state.inspectRoom(second, "H_1_0", GridCoord(1, 0), state.piecesFor(second, listOf(PieceStrength.ONE)))
        state = state.passTurn(first).passTurn(second)
        assertTrue(state.isGameOver)

        val scores = state.scores()
        assertEquals(0, scores.getValue(first).gemPoints)
        assertEquals(24, scores.getValue(second).gemPoints)
    }

    @Test
    fun scoresComputeSupplyPointsByPlayerCount() {
        assertEquals(4, HauntedGameState.supplyPointsPerStrength(2))
        assertEquals(3, HauntedGameState.supplyPointsPerStrength(3))
        assertEquals(2, HauntedGameState.supplyPointsPerStrength(4))
        assertEquals(1, HauntedGameState.supplyPointsPerStrength(5))

        // Starting supply strength is 4*1 + 3*2 + 2*4 = 18.
        val expectedSupplyPoints = mapOf(2 to 72, 3 to 54, 4 to 36)
        expectedSupplyPoints.forEach { (playerCount, expectedPoints) ->
            var state = HauntedGameState.create(playerCount)
            repeat(playerCount) {
                state = state.passTurn(state.activePlayerId)
            }
            assertTrue(state.isGameOver)
            state.scores().values.forEach { score ->
                assertEquals(0, score.gemPoints)
                assertEquals(expectedPoints, score.supplyPoints)
                assertEquals(expectedPoints, score.totalPoints)
            }
        }
    }
}