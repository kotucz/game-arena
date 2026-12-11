package cz.kotu.game.haunted

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedGameState
import cz.kotu.game.haunted.model.HauntedPlayerId
import me.tatarka.inject.annotations.Inject

internal data class HauntedLocalPlayer(
    val id: HauntedPlayerId,
    val displayName: String,
)

internal data class LocalHauntedGame(
    val generation: Int,
    val state: HauntedGameState,
    val players: List<HauntedLocalPlayer>,
)

@Inject
class HauntedMultiPlayerViewModel : ViewModel() {
    internal var game by mutableStateOf(createLocalGame(generation = 0, playerCount = DEFAULT_PLAYER_COUNT))
        private set

    var selectedPlayerId by mutableStateOf(game.state.players.first())
        private set

    var showSideBySide by mutableStateOf(false)
        private set

    fun startNewGame(playerCount: Int) {
        val nextGame = createLocalGame(game.generation + 1, playerCount)
        game = nextGame
        selectedPlayerId = nextGame.state.players.first()
    }

    fun selectPlayer(playerId: HauntedPlayerId) {
        require(game.state.players.any { it == playerId })
        selectedPlayerId = playerId
    }

    fun selectHallway(playerId: HauntedPlayerId, hallwayId: String) {
        game = game.copy(state = game.state.selectHallway(playerId, hallwayId))
    }

    fun inspectRoom(playerId: HauntedPlayerId, room: GridCoord) {
        game = game.copy(state = game.state.inspectRoom(playerId, room))
    }

    fun updateLayout(show: Boolean) {
        showSideBySide = show
    }
}

private fun createLocalGame(generation: Int, playerCount: Int): LocalHauntedGame {
    val state = HauntedGameState.create(playerCount)
    return LocalHauntedGame(
        generation = generation,
        state = state,
        players = state.players.mapIndexed { index, id ->
            HauntedLocalPlayer(id, "Player ${index + 1}")
        },
    )
}

private const val DEFAULT_PLAYER_COUNT = 4