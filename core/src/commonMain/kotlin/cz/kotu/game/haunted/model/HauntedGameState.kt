package cz.kotu.game.haunted.model

import kotlin.jvm.JvmInline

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
) {
    fun placePiece(playerId: HauntedPlayerId, hallwayId: String): HauntedGameState {
        require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
        val hallway = hallways.firstOrNull { it.id == hallwayId }
            ?: throw IllegalArgumentException("Unknown hallway: $hallwayId")
        require(!hallway.isBlocked) { "Cannot place a piece in a blocked hallway: $hallwayId" }

        val supply = pieceSupplies[playerId].orEmpty()
        val strength = supply.firstOrNull()
            ?: throw IllegalArgumentException("Player has no pieces left: ${playerId.value}")
        val pieceNumber = hallways.sumOf { slot -> slot.pieces.count { it.ownerId == playerId } } + 1
        val piece = PlacedPiece(
            id = "haunted-piece-${playerId.value}-$pieceNumber",
            ownerId = playerId,
            strength = strength,
        )

        return copy(
            pieceSupplies = pieceSupplies + (playerId to supply.drop(1)),
            hallways = hallways.map { slot ->
                if (slot.id == hallwayId) slot.copy(pieces = slot.pieces + piece) else slot
            },
        )
    }

    companion object {
        const val MIN_PLAYER_COUNT = 2
        const val MAX_PLAYER_COUNT = 4

        fun create(playerCount: Int): HauntedGameState {
            require(playerCount in MIN_PLAYER_COUNT..MAX_PLAYER_COUNT) {
                "Haunted games require 2 to 4 players."
            }
            val players = (1..playerCount).map { number -> HauntedPlayerId("haunted-player-$number") }
            return HauntedGameState(
                players = players,
                pieceSupplies = players.associateWith { PieceStrength.startingSupply() },
                rooms = GridCoord.all,
                hallways = HallwaySlot.all(),
            )
        }
    }
}

private const val GRID_SIZE = GridCoord.GRID_SIZE