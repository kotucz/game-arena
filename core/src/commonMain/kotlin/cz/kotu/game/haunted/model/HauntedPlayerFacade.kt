package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.Flow

interface HauntedPlayerFacade {
    val playerId: HauntedPlayerId

    /**
     * Sanitized per-player view: hidden room cards and other players' knowledge never leak.
     *
     * This is a cold stream with no synchronous initial value: a local game emits
     * immediately, while a network-backed facade emits only once the server sends
     * the first state. Consumers must handle the "not connected yet" phase.
     */
    val viewState: Flow<HauntedPlayerViewState>

    /** One complete turn: assign [selectedPieces] to [hallwayId] and inspect adjacent [room]. */
    suspend fun inspectRoom(hallwayId: String, room: GridCoord, selectedPieces: List<PieceStrength>): Result<Unit>

    /** End this player's turn without inspecting a room. */
    suspend fun passTurn(): Result<Unit>
}
