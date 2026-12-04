package cz.kotu.game.tricks.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class TricksGameFacadeImpl(
    initialState: TricksGameState,
) : TricksGameFacade {

    constructor(
        players: List<TricksPlayerId>,
        config: TricksGameConfig = TricksGameConfig(),
        deckShuffler: (List<Card>) -> List<Card> = { it.shuffled() },
        startingPlayerId: TricksPlayerId? = null,
        goalPoolShuffler: (List<TricksGoal>) -> List<TricksGoal> = { it.shuffled() },
    ) : this(
        initialState = TricksGameRules.initialGameState(
            players = players,
            config = config,
            deckShuffler = deckShuffler,
            startingPlayerId = startingPlayerId,
            goalPoolShuffler = goalPoolShuffler,
        ),
    )

    private val _gameState = MutableStateFlow(initialState)
    override val gameState: StateFlow<TricksGameState> = _gameState.asStateFlow()

    private val mutex = Mutex()

    override suspend fun chooseGoal(player: TricksPlayerId, goal: TricksGoal): Result<Unit> = mutex.withLock {
        val result = TricksGameRules.chooseGoal(_gameState.value, player, goal)
        result.map { newState ->
            _gameState.value = newState
        }
    }

    override suspend fun playCard(player: TricksPlayerId, card: Card): Result<Unit> = mutex.withLock {
        val current = _gameState.value
        val result = TricksGameRules.playCard(current, player, card)
        result.map { newState ->
            _gameState.value = newState
        }
    }
}
