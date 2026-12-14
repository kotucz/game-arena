package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.StateFlow

interface HauntedPlayerFacade {
    val playerId: HauntedPlayerId

    // No per-player view DTO yet: the full game state is exposed as-is.
    val gameState: StateFlow<HauntedGameState>

    /** One complete turn: assign [selectedPieces] to [hallwayId] and inspect adjacent [room]. */
    suspend fun inspectRoom(hallwayId: String, room: GridCoord, selectedPieces: List<PieceStrength>): Result<Unit>
}
