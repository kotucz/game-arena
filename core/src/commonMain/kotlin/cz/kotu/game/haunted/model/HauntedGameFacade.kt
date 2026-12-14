package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.StateFlow

interface HauntedGameFacade {
    val gameState: StateFlow<HauntedGameState>

    /** One complete turn: assign [selectedPieces] to [hallwayId] and inspect adjacent [room]. */
    suspend fun inspectRoom(
        playerId: HauntedPlayerId,
        hallwayId: String,
        room: GridCoord,
        selectedPieces: List<PieceStrength>,
    ): Result<Unit>

    /** End [playerId]'s turn without inspecting a room. */
    suspend fun passTurn(playerId: HauntedPlayerId): Result<Unit>
}
