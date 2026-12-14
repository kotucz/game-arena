package cz.kotu.game.haunted.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

class HauntedGameFacadeImpl(
    initialState: HauntedGameState,
) : HauntedGameFacade {

    constructor(
        playerCount: Int,
        random: Random = Random.Default,
    ) : this(initialState = HauntedGameState.create(playerCount, random))

    private val _gameState = MutableStateFlow(initialState)
    override val gameState: StateFlow<HauntedGameState> = _gameState.asStateFlow()

    private val mutex = Mutex()

    override suspend fun selectHallway(playerId: HauntedPlayerId, hallwayId: String): Result<Unit> =
        mutex.withLock {
            update { state -> state.selectHallway(playerId, hallwayId) }
        }

    override suspend fun inspectRoom(
        playerId: HauntedPlayerId,
        room: GridCoord,
        selectedPieces: List<PieceStrength>,
    ): Result<Unit> = mutex.withLock {
        update { state -> state.inspectRoom(playerId, room, selectedPieces) }
    }

    private fun update(transform: (HauntedGameState) -> HauntedGameState): Result<Unit> = try {
        _gameState.value = transform(_gameState.value)
        Result.success(Unit)
    } catch (error: IllegalArgumentException) {
        Result.failure(error)
    }
}
