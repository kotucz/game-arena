package cz.kotu.game.haunted.model

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline
import kotlin.random.Random

@Serializable
@JvmInline
value class HauntedPlayerId(val value: String)

@Serializable
data class GridCoord(val row: Int, val col: Int) {
    init {
        require(row in 0..3 && col in 0..3) { "GridCoord out of 4x4 bounds: ($row, $col)" }
    }

    val index: Int get() = row * GRID_SIZE + col

    companion object {
        const val GRID_SIZE = 4

        val all: List<GridCoord> = (0 until GRID_SIZE).flatMap { row ->
            (0 until GRID_SIZE).map { col -> GridCoord(row, col) }
        }
    }
}

@Serializable
enum class HallwayOrientation {
    HORIZONTAL,
    VERTICAL,
}

@Serializable
enum class PieceStrength(val value: Int) {
    ONE(1),
    TWO(2),
    FOUR(4);

    companion object {
        fun startingSupply(): List<PieceStrength> = buildList {
            repeat(4) { add(ONE) }
            repeat(3) { add(TWO) }
            repeat(2) { add(FOUR) }
        }
    }
}

/**
 * One physical game piece. It lives either in its owner's supply
 * ([HauntedGameState.pieceSupplies]) or placed in a hallway ([HallwaySlot.pieces])
 * and moves between the two as a whole object. [id] is its stable identity,
 * assigned once when the game is created; it never changes, so clients can
 * track the same piece across supply and board (e.g. for shared-element
 * animations) without deriving tokens.
 */
@Serializable
data class PlacedPiece(
    val id: String,
    val ownerId: HauntedPlayerId,
    val strength: PieceStrength,
)

@Serializable
enum class RoomCardSet {
    A,
    B,
    C,
    D,
}

@Serializable
enum class RoomCardPointer {
    DIAGONAL,
    QUADRANT,
    CLOCKWISE,
    MIRROR;

    fun targetFrom(room: GridCoord): GridCoord = when (this) {
        DIAGONAL -> GridCoord(
            row = room.row + if (room.row < GridCoord.GRID_SIZE / 2) 2 else -2,
            col = room.col + if (room.col < GridCoord.GRID_SIZE / 2) 2 else -2,
        )

        QUADRANT -> GridCoord(row = room.row xor 1, col = room.col xor 1)
        CLOCKWISE -> clockwiseTargetFrom(room)
        MIRROR -> GridCoord(row = GridCoord.GRID_SIZE - 1 - room.row, col = room.col)
    }

    private fun clockwiseTargetFrom(room: GridCoord): GridCoord {
        val ring = if (room.row in 1..2 && room.col in 1..2) {
            INNER_CLOCKWISE_RING
        } else {
            OUTER_CLOCKWISE_RING
        }
        val roomIndex = ring.indexOf(room)
        return ring[(roomIndex + 2) % ring.size]
    }

    private companion object {
        val OUTER_CLOCKWISE_RING = listOf(
            GridCoord(0, 0), GridCoord(0, 1), GridCoord(0, 2), GridCoord(0, 3),
            GridCoord(1, 3), GridCoord(2, 3), GridCoord(3, 3), GridCoord(3, 2),
            GridCoord(3, 1), GridCoord(3, 0), GridCoord(2, 0), GridCoord(1, 0),
        )
        val INNER_CLOCKWISE_RING = listOf(
            GridCoord(1, 1), GridCoord(1, 2), GridCoord(2, 2), GridCoord(2, 1),
        )
    }
}

@Serializable
enum class RoomCardFind {
    GEM,
    CURSE,
}

@Serializable
data class RoomCard(
    val set: RoomCardSet,
    val pointer: RoomCardPointer,
    val find: RoomCardFind,
) {
    init {
        val expectedFind = if (set.ordinal == pointer.ordinal) RoomCardFind.CURSE else RoomCardFind.GEM
        require(find == expectedFind) {
            "Room card $set/$pointer must find $expectedFind"
        }
    }

    val id: String get() = "${set.name}_${pointer.name}"

    companion object {
        fun all(): List<RoomCard> = RoomCardSet.entries.flatMap { set ->
            RoomCardPointer.entries.map { pointer ->
                RoomCard(
                    set = set,
                    pointer = pointer,
                    find = if (set.ordinal == pointer.ordinal) RoomCardFind.CURSE else RoomCardFind.GEM,
                )
            }
        }
    }
}

@Serializable
data class KnownRoomFind(
    val sourceRoom: GridCoord,
    val find: RoomCardFind,
)

@Serializable
data class HallwaySlot(
    val id: String,
    val orientation: HallwayOrientation,
    val row: Int,
    val col: Int,
    val isBlocked: Boolean = false,
    val pieces: List<PlacedPiece> = emptyList(),
) {
    init {
        val validPosition = when (orientation) {
            HallwayOrientation.HORIZONTAL -> row in 0 until GRID_SIZE - 1 && col in 0 until GRID_SIZE
            HallwayOrientation.VERTICAL -> row in 0 until GRID_SIZE && col in 0 until GRID_SIZE - 1
        }
        require(validPosition) { "Hallway position out of bounds: $orientation ($row, $col)" }
        require(id == idFor(orientation, row, col)) {
            "Hallway ID does not match its position: $id"
        }
    }

    val adjacentRooms: Pair<GridCoord, GridCoord>
        get() = when (orientation) {
            HallwayOrientation.HORIZONTAL -> GridCoord(row, col) to GridCoord(row + 1, col)
            HallwayOrientation.VERTICAL -> GridCoord(row, col) to GridCoord(row, col + 1)
        }

    fun strengthOf(playerId: HauntedPlayerId): Int =
        pieces.filter { it.ownerId == playerId }.sumOf { it.strength.value }

    fun totalStrength(): Int = pieces.sumOf { it.strength.value }

    companion object {
        fun all(): List<HallwaySlot> = buildList {
            for (row in 0 until GRID_SIZE - 1) {
                for (col in 0 until GRID_SIZE) {
                    add(
                        HallwaySlot(
                            id = idFor(HallwayOrientation.HORIZONTAL, row, col),
                            orientation = HallwayOrientation.HORIZONTAL,
                            row = row,
                            col = col,
                        ),
                    )
                }
            }
            for (row in 0 until GRID_SIZE) {
                for (col in 0 until GRID_SIZE - 1) {
                    add(
                        HallwaySlot(
                            id = idFor(HallwayOrientation.VERTICAL, row, col),
                            orientation = HallwayOrientation.VERTICAL,
                            row = row,
                            col = col,
                        ),
                    )
                }
            }
        }

        private fun idFor(orientation: HallwayOrientation, row: Int, col: Int): String =
            "${if (orientation == HallwayOrientation.HORIZONTAL) "H" else "V"}_${row}_$col"
    }
}

@Serializable
data class HauntedRoomAward(
    val hallwayId: String,
    val playerId: HauntedPlayerId,
    val points: Int,
)

@Serializable
data class HauntedPlayerScore(
    val playerId: HauntedPlayerId,
    val gemPoints: Int,
    val supplyPoints: Int,
) {
    val totalPoints: Int get() = gemPoints + supplyPoints
}

@Serializable
@ConsistentCopyVisibility
data class HauntedGameState private constructor(
    val players: List<HauntedPlayerId>,
    /** The only player allowed to act while the game is active: [inspectRoom] and [passTurn] advance the turn. */
    val activePlayerId: HauntedPlayerId,
    val pieceSupplies: Map<HauntedPlayerId, List<PlacedPiece>>,
    val rooms: List<GridCoord>,
    val hallways: List<HallwaySlot>,
    private val roomCardsByRoom: Map<GridCoord, RoomCard>,
    private val revealedRoomCardsByPlayer: Map<HauntedPlayerId, Map<GridCoord, RoomCard>>,
    val consecutivePasses: Int = 0,
    val remainingFinalTurns: Int? = null,
    val isGameOver: Boolean = false,
) {
    init {
        require(activePlayerId in players) { "Active player is not part of this game: ${activePlayerId.value}" }
        require(consecutivePasses >= 0) { "Consecutive passes cannot be negative: $consecutivePasses" }
        require(remainingFinalTurns == null || remainingFinalTurns >= 0) {
            "Remaining final turns cannot be negative: $remainingFinalTurns"
        }
    }

    /**
     * One complete player turn: place [selectedPieces] in [hallwayId] and
     * inspect adjacent [room]. Hallway/piece choices are made client-side; only this
     * combined action crosses the client/game boundary, so no hallway
     * selection is ever stored in the shared game state.
     *
     * A player may not place in a hallway that already contains their own
     * pieces. Placing in a hallway held by another player requires at least
     * twice the total strength of the pieces already there; on success those
     * pieces leave the hallway and return to their owner's supply.
     */
    fun inspectRoom(
        playerId: HauntedPlayerId,
        hallwayId: String,
        room: GridCoord,
        selectedPieces: List<PlacedPiece> = emptyList(),
    ): HauntedGameState {
        require(!isGameOver) { "Game is already over." }
        require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
        require(playerId == activePlayerId) {
            "Player ${playerId.value} cannot inspect a room out of turn; ${activePlayerId.value} is active."
        }
        val hallway = hallways.firstOrNull { it.id == hallwayId }
            ?: throw IllegalArgumentException("Unknown hallway: $hallwayId")
        require(!hallway.isBlocked) { "Cannot place pieces in a blocked hallway: $hallwayId" }
        require(room in hallway.adjacentRooms.toList()) {
            "Room (${room.row}, ${room.col}) is not adjacent to hallway ${hallway.id}."
        }

        val supply = pieceSupplies[playerId].orEmpty()
        // Keep the server default aligned with the UI: if no pieces are
        // supplied explicitly, prefer the highest-strength pieces required.
        val piecesToPlace = selectedPieces.ifEmpty {
            preferredPiecesForHallway(playerId, hallway, supply)
        }
        require(piecesToPlace.isNotEmpty()) { "Player has no pieces left: ${playerId.value}" }
        val remainingSupply = supply.toMutableList()
        // The exact supply pieces move to the hallway: same objects, same
        // IDs, so clients keep tracking each piece by its identity.
        piecesToPlace.forEach { piece ->
            require(piece.ownerId == playerId && remainingSupply.remove(piece)) {
                "Player ${playerId.value} does not have piece ${piece.id} (${piece.strength}) in supply."
            }
        }
        // A hallway already holding this player's pieces is off limits to them.
        require(hallway.strengthOf(playerId) == 0) {
            "Player ${playerId.value} already has pieces in hallway ${hallway.id}."
        }
        // Taking a hallway from another player requires at least double the
        // strength already placed there; the displaced pieces return to supply.
        val displacedPieces = hallway.pieces.filter { it.ownerId != playerId }
        val requiredStrength = 2 * displacedPieces.sumOf { it.strength.value }
        val placedStrength = piecesToPlace.sumOf { it.strength.value }
        require(placedStrength >= requiredStrength) {
            "Replacing pieces in hallway ${hallway.id} requires strength at least $requiredStrength, " +
                    "but player ${playerId.value} placed $placedStrength."
        }
        val roomCard = roomCardsByRoom.getValue(room)
        val playerRevealedCards = revealedRoomCardsByPlayer.getValue(playerId)
        val updatedSupplies = (pieceSupplies + (playerId to remainingSupply)).toMutableMap()
        // Displaced pieces move back to their owner's supply as the same
        // objects, keeping supply order by strength and stable ID.
        displacedPieces.groupBy { it.ownerId }.forEach { (ownerId, ownerPieces) ->
            val restoredSupply = updatedSupplies[ownerId].orEmpty() + ownerPieces
            updatedSupplies[ownerId] =
                restoredSupply.sortedWith(compareBy<PlacedPiece> { it.strength.value }.thenBy { it.id })
        }

        val nextRemainingFinalTurns = when {
            remainingFinalTurns != null -> remainingFinalTurns - 1
            remainingSupply.isEmpty() -> players.size
            else -> null
        }
        val gameOver = nextRemainingFinalTurns == 0

        return copy(
            activePlayerId = nextActivePlayerId(),
            pieceSupplies = updatedSupplies,
            hallways = hallways.map { slot ->
                if (slot.id == hallway.id) {
                    slot.copy(pieces = slot.pieces.filter { it.ownerId == playerId } + piecesToPlace)
                } else {
                    slot
                }
            },
            revealedRoomCardsByPlayer = revealedRoomCardsByPlayer +
                    (playerId to (playerRevealedCards + (room to roomCard))),
            consecutivePasses = 0,
            remainingFinalTurns = nextRemainingFinalTurns,
            isGameOver = gameOver,
        )
    }

    /**
     * Pass the turn without inspecting a room: no pieces are placed and no
     * room card is revealed. Only the active player may pass.
     */
    fun passTurn(playerId: HauntedPlayerId): HauntedGameState {
        require(!isGameOver) { "Game is already over." }
        require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
        require(playerId == activePlayerId) {
            "Player ${playerId.value} cannot pass out of turn; ${activePlayerId.value} is active."
        }
        val nextConsecutivePasses = consecutivePasses + 1
        val nextRemainingFinalTurns = remainingFinalTurns?.minus(1)
        val gameOver = nextConsecutivePasses >= players.size || nextRemainingFinalTurns == 0
        return copy(
            activePlayerId = nextActivePlayerId(),
            consecutivePasses = nextConsecutivePasses,
            remainingFinalTurns = nextRemainingFinalTurns,
            isGameOver = gameOver,
        )
    }

    private fun nextActivePlayerId(): HauntedPlayerId {
        val currentIndex = players.indexOf(activePlayerId)
        return players[(currentIndex + 1) % players.size]
    }

    fun revealedRoomCard(playerId: HauntedPlayerId, room: GridCoord): RoomCard? {
        require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
        return revealedRoomCardsByPlayer.getValue(playerId)[room]
    }

    fun knownRoomFinds(playerId: HauntedPlayerId, room: GridCoord): List<KnownRoomFind> {
        require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
        return roomFinds(revealedRoomCardsByPlayer.getValue(playerId), room)
    }

    /** All room cards on the board, available only once the game is over. */
    fun finalRoomCards(): Map<GridCoord, RoomCard> {
        require(isGameOver) { "All room cards are only revealed once the game is over." }
        return roomCardsByRoom
    }

    /** All gem/curse finds pointing to each room, available only once the game is over. */
    fun finalRoomFindsByRoom(): Map<GridCoord, List<KnownRoomFind>> {
        require(isGameOver) { "All room finds are only revealed once the game is over." }
        return rooms.associateWith { room -> roomFinds(roomCardsByRoom, room) }
            .filterValues { it.isNotEmpty() }
    }

    private fun roomFinds(cardsByRoom: Map<GridCoord, RoomCard>, room: GridCoord): List<KnownRoomFind> =
        rooms.mapNotNull { sourceRoom ->
            cardsByRoom[sourceRoom]
                ?.takeIf { it.pointer.targetFrom(sourceRoom) == room }
                ?.let { KnownRoomFind(sourceRoom, it.find) }
        }

    /**
     * Tally final scores once the game is over.
     *
     * Each room card adds its find (gem or curse) to the room it points to.
     * Pieces in hallways adjacent to any cursed room collect no points.
     * Each gem is worth [GEM_POINTS] (12) points, split among players in
     * adjacent collecting hallways weighted by occupied hallway count
     * (piece strength is ignored). Remaining supply pieces score per total
     * strength: 4, 3, 2, 1 points for 2, 3, 4, 5 players respectively.
     */
    fun scores(): Map<HauntedPlayerId, HauntedPlayerScore> {
        require(isGameOver) { "Scores are only available once the game is over." }
        val gemPointsByPlayer = players.associateWith { 0 }.toMutableMap()
        finalRoomAwardsByRoom().values.flatten().forEach { award ->
            gemPointsByPlayer[award.playerId] = gemPointsByPlayer.getValue(award.playerId) + award.points
        }

        val pointsPerStrength = supplyPointsPerStrength(players.size)
        return players.associateWith { playerId ->
            val supplyStrength = pieceSupplies[playerId].orEmpty().sumOf { it.strength.value }
            HauntedPlayerScore(
                playerId = playerId,
                gemPoints = gemPointsByPlayer.getValue(playerId),
                supplyPoints = supplyStrength * pointsPerStrength,
            )
        }
    }

    /**
     * Per-room gem points awarded to each adjacent collecting hallway,
     * available only once the game is over.
     */
    fun finalRoomAwardsByRoom(): Map<GridCoord, List<HauntedRoomAward>> {
        require(isGameOver) { "Room awards are only available once the game is over." }
        val gemsByRoom = mutableMapOf<GridCoord, Int>()
        val cursedRooms = mutableSetOf<GridCoord>()
        for ((sourceRoom, card) in roomCardsByRoom) {
            val targetRoom = card.pointer.targetFrom(sourceRoom)
            when (card.find) {
                RoomCardFind.GEM -> gemsByRoom[targetRoom] = (gemsByRoom[targetRoom] ?: 0) + 1
                RoomCardFind.CURSE -> cursedRooms += targetRoom
            }
        }

        val collectingHallways = hallways.filter { slot ->
            slot.pieces.isNotEmpty() &&
                    slot.adjacentRooms.first !in cursedRooms &&
                    slot.adjacentRooms.second !in cursedRooms
        }

        return buildMap {
            for ((room, gemCount) in gemsByRoom) {
                if (room in cursedRooms) continue
                val adjacentOccupied = collectingHallways.filter { slot ->
                    slot.adjacentRooms.first == room || slot.adjacentRooms.second == room
                }
                if (adjacentOccupied.isEmpty()) continue
                val pointsPerHallway = gemCount * GEM_POINTS / adjacentOccupied.size
                put(
                    room,
                    adjacentOccupied.map { slot ->
                        HauntedRoomAward(
                            hallwayId = slot.id,
                            playerId = slot.pieces.first().ownerId,
                            points = pointsPerHallway,
                        )
                    },
                )
            }
        }
    }

    companion object {
        const val MIN_PLAYER_COUNT = 2
        const val MAX_PLAYER_COUNT = 4
        const val GEM_POINTS = 12

        fun supplyPointsPerStrength(playerCount: Int): Int = when (playerCount) {
            2 -> 4
            3 -> 3
            4 -> 2
            5 -> 1
            else -> throw IllegalArgumentException("Unsupported player count for supply scoring: $playerCount")
        }

        fun preferredPiecesForHallway(
            playerId: HauntedPlayerId,
            hallway: HallwaySlot,
            supply: List<PlacedPiece>,
        ): List<PlacedPiece> {
            var remainingStrength = requiredStrengthForHallway(playerId, hallway)
            return buildList {
                for (piece in supply.sortedWith(
                    compareByDescending<PlacedPiece> { it.strength.value }.thenBy { it.id },
                )) {
                    if (remainingStrength <= 0) break
                    add(piece)
                    remainingStrength -= piece.strength.value
                }
            }
        }

        fun requiredStrengthForHallway(
            playerId: HauntedPlayerId,
            hallway: HallwaySlot,
        ): Int {
            val displacedStrength = hallway.pieces
                .filter { it.ownerId != playerId }
                .sumOf { it.strength.value }
            return (2 * displacedStrength).coerceAtLeast(1)
        }

        fun create(playerCount: Int, random: Random = Random.Default): HauntedGameState =
            create(playerCount, assignRoomCardsByRow(GridCoord.all, random))

        internal fun create(
            playerCount: Int,
            roomCardsByRoom: Map<GridCoord, RoomCard>,
        ): HauntedGameState {
            require(playerCount in MIN_PLAYER_COUNT..MAX_PLAYER_COUNT) {
                "Haunted games require 2 to 4 players."
            }
            val rooms = GridCoord.all
            require(roomCardsByRoom.keys == rooms.toSet()) {
                "Room cards must be assigned for all ${rooms.size} rooms."
            }
            val players = (1..playerCount).map { number -> HauntedPlayerId("haunted-player-$number") }
            // Each physical piece gets a stable ID once, when the game is created.
            val pieceSupplies = players.associateWith { playerId ->
                PieceStrength.startingSupply().mapIndexed { index, strength ->
                    PlacedPiece(
                        id = "haunted-piece-${playerId.value}-${index + 1}",
                        ownerId = playerId,
                        strength = strength,
                    )
                }
            }
            return HauntedGameState(
                players = players,
                activePlayerId = players.first(),
                pieceSupplies = pieceSupplies,
                rooms = rooms,
                hallways = HallwaySlot.all(),
                roomCardsByRoom = roomCardsByRoom,
                revealedRoomCardsByPlayer = players.associateWith { emptyMap() },
            )
        }

        private fun assignRoomCardsByRow(rooms: List<GridCoord>, random: Random): Map<GridCoord, RoomCard> {
            val roomsByRow = rooms.groupBy(GridCoord::row).entries.sortedBy { it.key }
            val setsByRow = RoomCardSet.entries.shuffled(random)
            val cardsBySet = RoomCard.all().groupBy(RoomCard::set)

            require(roomsByRow.size == setsByRow.size) {
                "There must be one room row for each room-card set."
            }

            return roomsByRow.zip(setsByRow).flatMap { (rowEntry, set) ->
                rowEntry.value.zip(cardsBySet.getValue(set).shuffled(random))
            }.toMap()
        }
    }
}

private const val GRID_SIZE = GridCoord.GRID_SIZE