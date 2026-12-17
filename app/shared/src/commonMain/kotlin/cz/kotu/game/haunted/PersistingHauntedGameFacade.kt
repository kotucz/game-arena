package cz.kotu.game.haunted

import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedGameFacade
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.PlacedPiece

internal class PersistingHauntedGameFacade(
    private val delegate: HauntedGameFacade,
    private val persist: suspend () -> Unit,
) : HauntedGameFacade by delegate {
    override suspend fun inspectRoom(
        playerId: HauntedPlayerId,
        hallwayId: String,
        room: GridCoord,
        selectedPieces: List<PlacedPiece>,
    ): Result<Unit> {
        val result = delegate.inspectRoom(playerId, hallwayId, room, selectedPieces)
        if (result.isSuccess) persist()
        return result
    }

    override suspend fun passTurn(playerId: HauntedPlayerId): Result<Unit> {
        val result = delegate.passTurn(playerId)
        if (result.isSuccess) persist()
        return result
    }
}
