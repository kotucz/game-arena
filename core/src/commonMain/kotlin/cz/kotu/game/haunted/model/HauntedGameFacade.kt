package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.StateFlow

interface HauntedGameFacade {
    val gameState: StateFlow<HauntedGameState>

    suspend fun selectHallway(playerId: HauntedPlayerId, hallwayId: String): Result<Unit>

    suspend fun inspectRoom(
        playerId: HauntedPlayerId,
        room: GridCoord,
        selectedPieces: List<PieceStrength>,
    ): Result<Unit>
}
