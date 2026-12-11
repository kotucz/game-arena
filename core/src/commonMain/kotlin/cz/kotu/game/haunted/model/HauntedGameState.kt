package cz.kotu.game.haunted.model

import kotlin.jvm.JvmInline
import kotlin.random.Random

@JvmInline
value class HauntedPlayerId(val value: String)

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

enum class HallwayOrientation {
    HORIZONTAL,
    VERTICAL,
}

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

data class PlacedPiece(
    val id: String,
    val ownerId: HauntedPlayerId,
    val strength: PieceStrength,
)

enum class RoomCardSet {
    A,
    B,
    C,
    D,
}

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

enum class RoomCardFind {
    GEM,
    CURSE,
}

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

data class KnownRoomFind(
    val sourceRoom: GridCoord,
    val find: RoomCardFind,
)

data class PendingRoomInspection(
    val playerId: HauntedPlayerId,
    val hallwayId: String,
)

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

@ConsistentCopyVisibility
data class HauntedGameState private constructor(
    val players: List<HauntedPlayerId>,
    val pieceSupplies: Map<HauntedPlayerId, List<PieceStrength>>,
    val rooms: List<GridCoord>,
    val hallways: List<HallwaySlot>,
    private val roomCardsByRoom: Map<GridCoord, RoomCard>,
    private val revealedRoomCardsByPlayer: Map<HauntedPlayerId, Map<GridCoord, RoomCard>>,
    val pendingRoomInspection: PendingRoomInspection? = null,
) {
    fun selectHallway(playerId: HauntedPlayerId, hallwayId: String): HauntedGameState {
        require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
        val pendingInspection = pendingRoomInspection
        require(pendingInspection == null || pendingInspection.playerId == playerId) {
            "Only the player choosing a room can change the selected hallway."
        }
        val hallway = hallways.firstOrNull { it.id == hallwayId }
            ?: throw IllegalArgumentException("Unknown hallway: $hallwayId")
        require(!hallway.isBlocked) { "Cannot select a blocked hallway: $hallwayId" }

        val supply = pieceSupplies[playerId].orEmpty()
        require(supply.isNotEmpty()) { "Player has no pieces left: ${playerId.value}" }

        return copy(pendingRoomInspection = PendingRoomInspection(playerId, hallwayId))
    }

    fun inspectRoom(playerId: HauntedPlayerId, room: GridCoord): HauntedGameState =
        inspectRoom(playerId, room, emptyList())

    fun inspectRoom(
        playerId: HauntedPlayerId,
        room: GridCoord,
        selectedPieces: List<PieceStrength>,
    ): HauntedGameState {
        require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
        val pendingInspection = pendingRoomInspection
            ?: throw IllegalArgumentException("There is no room inspection to complete.")
        require(pendingInspection.playerId == playerId) {
            "Only the player who placed the piece can inspect a room."
        }
        val hallway = hallways.first { it.id == pendingInspection.hallwayId }
        require(room in hallway.adjacentRooms.toList()) {
            "Room (${room.row}, ${room.col}) is not adjacent to hallway ${hallway.id}."
        }

        val supply = pieceSupplies[playerId].orEmpty()
        // With no explicit selection the first supply piece is placed, as before.
        val piecesToPlace = selectedPieces.ifEmpty { listOfNotNull(supply.firstOrNull()) }
        require(piecesToPlace.isNotEmpty()) { "Player has no pieces left: ${playerId.value}" }
        val remainingSupply = supply.toMutableList()
        piecesToPlace.forEach { strength ->
            require(remainingSupply.remove(strength)) {
                "Player does not have a $strength piece left: ${playerId.value}"
            }
        }
        val firstPieceNumber = hallways.sumOf { slot -> slot.pieces.count { it.ownerId == playerId } } + 1
        val pieces = piecesToPlace.mapIndexed { index, strength ->
            PlacedPiece(
                id = "haunted-piece-${playerId.value}-${firstPieceNumber + index}",
                ownerId = playerId,
                strength = strength,
            )
        }
        val roomCard = roomCardsByRoom.getValue(room)
        val playerRevealedCards = revealedRoomCardsByPlayer.getValue(playerId)

        return copy(
            pieceSupplies = pieceSupplies + (playerId to remainingSupply),
            hallways = hallways.map { slot ->
                if (slot.id == hallway.id) slot.copy(pieces = slot.pieces + pieces) else slot
            },
            revealedRoomCardsByPlayer = revealedRoomCardsByPlayer +
                    (playerId to (playerRevealedCards + (room to roomCard))),
            pendingRoomInspection = null,
        )
    }

    fun revealedRoomCard(playerId: HauntedPlayerId, room: GridCoord): RoomCard? {
        require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
        return revealedRoomCardsByPlayer.getValue(playerId)[room]
    }

    fun knownRoomFinds(playerId: HauntedPlayerId, room: GridCoord): List<KnownRoomFind> {
        require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
        val playerRevealedCards = revealedRoomCardsByPlayer.getValue(playerId)
        return rooms.mapNotNull { sourceRoom ->
            playerRevealedCards[sourceRoom]
                ?.takeIf { it.pointer.targetFrom(sourceRoom) == room }
                ?.let { KnownRoomFind(sourceRoom, it.find) }
        }
    }

    companion object {
        const val MIN_PLAYER_COUNT = 2
        const val MAX_PLAYER_COUNT = 4

        fun create(playerCount: Int, random: Random = Random.Default): HauntedGameState {
            require(playerCount in MIN_PLAYER_COUNT..MAX_PLAYER_COUNT) {
                "Haunted games require 2 to 4 players."
            }
            val players = (1..playerCount).map { number -> HauntedPlayerId("haunted-player-$number") }
            val rooms = GridCoord.all
            return HauntedGameState(
                players = players,
                pieceSupplies = players.associateWith { PieceStrength.startingSupply() },
                rooms = rooms,
                hallways = HallwaySlot.all(),
                roomCardsByRoom = assignRoomCardsByRow(rooms, random),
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