package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.StateFlow

class HauntedPlayerGameAdapter(
    override val playerId: HauntedPlayerId,
    private val gameFacade: HauntedGameFacade,
) : HauntedPlayerFacade {

    override val gameState: StateFlow<HauntedGameState>
        get() = gameFacade.gameState

    override suspend fun selectHallway(hallwayId: String): Result<Unit> =
        gameFacade.selectHallway(playerId, hallwayId)

    override suspend fun inspectRoom(room: GridCoord, selectedPieces: List<PieceStrength>): Result<Unit> =
        gameFacade.inspectRoom(playerId, room, selectedPieces)
}
