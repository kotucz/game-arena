package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.StateFlow

interface HauntedPlayerFacade {
    val playerId: HauntedPlayerId

    // No per-player view DTO yet: the full game state is exposed as-is.
    val gameState: StateFlow<HauntedGameState>

    suspend fun selectHallway(hallwayId: String): Result<Unit>

    suspend fun inspectRoom(room: GridCoord, selectedPieces: List<PieceStrength>): Result<Unit>
}
