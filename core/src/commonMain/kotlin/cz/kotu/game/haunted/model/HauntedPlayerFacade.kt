package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.Flow

interface HauntedPlayerFacade {
    val playerId: HauntedPlayerId

    /** Sanitized per-player view: hidden room cards and other players' knowledge never leak. */
    val viewState: Flow<HauntedPlayerViewState>

    /** Sanitized view of the initial game state, before the first emission. */
    val initialViewState: HauntedPlayerViewState

    /** One complete turn: assign [selectedPieces] to [hallwayId] and inspect adjacent [room]. */
    suspend fun inspectRoom(hallwayId: String, room: GridCoord, selectedPieces: List<PieceStrength>): Result<Unit>
}
