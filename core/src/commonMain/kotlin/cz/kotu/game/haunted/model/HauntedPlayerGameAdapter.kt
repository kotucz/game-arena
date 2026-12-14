package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class HauntedPlayerGameAdapter(
    override val playerId: HauntedPlayerId,
    private val gameFacade: HauntedGameFacade,
) : HauntedPlayerFacade {

    override val viewState: Flow<HauntedPlayerViewState>
        get() = gameFacade.gameState.map { state -> state.toPlayerViewState(playerId) }

    override suspend fun inspectRoom(
        hallwayId: String,
        room: GridCoord,
        selectedPieces: List<PieceStrength>,
    ): Result<Unit> =
        gameFacade.inspectRoom(playerId, hallwayId, room, selectedPieces)

    override suspend fun passTurn(): Result<Unit> =
        gameFacade.passTurn(playerId)
}
