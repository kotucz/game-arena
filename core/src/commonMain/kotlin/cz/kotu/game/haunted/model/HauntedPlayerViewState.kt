package cz.kotu.game.haunted.model

import kotlinx.serialization.Serializable

/**
 * Sanitized, per-player view of [HauntedGameState]: everything [playerId] is
 * allowed to see, and nothing else.
 *
 * Public board state (players, rooms, hallways with placed pieces, piece
 * supplies) is shared by every player. Hidden information stays in the game
 * state: the assignment of room cards to rooms (`roomCardsByRoom`) and other
 * players' revealed cards and finds never enter this DTO. [revealedRoomCards]
 * and [knownRoomFindsByRoom] contain only this player's own knowledge.
 */
@Serializable
data class HauntedPlayerViewState(
    val playerId: HauntedPlayerId,
    val players: List<HauntedPlayerId>,
    /** Only this player may inspect a room; everyone else waits for their turn. */
    val activePlayerId: HauntedPlayerId,
    val rooms: List<GridCoord>,
    val hallways: List<HallwaySlot>,
    val pieceSupplies: Map<HauntedPlayerId, List<PlacedPiece>>,
    val revealedRoomCards: Map<GridCoord, RoomCard>,
    val knownRoomFindsByRoom: Map<GridCoord, List<KnownRoomFind>>,
    val isGameOver: Boolean = false,
    val scores: Map<HauntedPlayerId, HauntedPlayerScore>? = null,
) {
    /** True when the game is still active and it is this player's turn to act. */
    val isMyTurn: Boolean
        get() = !isGameOver && activePlayerId == playerId

    /** This player's remaining pieces (the same objects placed in hallways), in supply order. */
    val mySupply: List<PlacedPiece>
        get() = pieceSupplies[playerId].orEmpty()

    fun supplyOf(playerId: HauntedPlayerId): List<PlacedPiece> =
        pieceSupplies[playerId].orEmpty()

    /** The room card this player has revealed in [room], or null if unrevealed to them. */
    fun revealedRoomCard(room: GridCoord): RoomCard? = revealedRoomCards[room]

    /** Finds this player knows for [room]: their own revealed cards pointing at it. */
    fun knownRoomFinds(room: GridCoord): List<KnownRoomFind> =
        knownRoomFindsByRoom[room].orEmpty()
}

/**
 * Sanitize game state from [playerId]'s point of view.
 *
 * @throws IllegalArgumentException if [playerId] is not part of this game.
 */
fun HauntedGameState.toPlayerViewState(playerId: HauntedPlayerId): HauntedPlayerViewState {
    require(playerId in players) { "Player is not part of this game: ${playerId.value}" }
    return HauntedPlayerViewState(
        playerId = playerId,
        players = players,
        activePlayerId = activePlayerId,
        rooms = rooms,
        hallways = hallways,
        pieceSupplies = pieceSupplies,
        revealedRoomCards = rooms.mapNotNull { room ->
            revealedRoomCard(playerId, room)?.let { room to it }
        }.toMap(),
        knownRoomFindsByRoom = rooms.associateWith { room -> knownRoomFinds(playerId, room) }
            .filterValues { it.isNotEmpty() },
        isGameOver = isGameOver,
        scores = if (isGameOver) scores() else null,
    )
}
