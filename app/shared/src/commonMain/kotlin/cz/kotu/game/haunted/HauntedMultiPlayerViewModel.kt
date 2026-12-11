package cz.kotu.game.haunted

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedGameState
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.PieceStrength
import me.tatarka.inject.annotations.Inject

internal data class HauntedLocalPlayer(
    val id: HauntedPlayerId,
    val color: HauntedPlayerColor,
) {
    val displayName: String get() = "${color.displayName} player"
}

internal enum class HauntedPlayerColor(
    val displayName: String,
    val color: Color,
) {
    RED("Red", Color(0xFFD32F2F)),
    BLUE("Blue", Color(0xFF1976D2)),
    GREEN("Green", Color(0xFF388E3C)),
    YELLOW("Yellow", Color(0xFFC49000)),
}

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

    fun inspectRoom(playerId: HauntedPlayerId, room: GridCoord, selectedPieces: List<PieceStrength>) {
        game = game.copy(state = game.state.inspectRoom(playerId, room, selectedPieces))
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
            HauntedLocalPlayer(id, HauntedPlayerColor.entries[index])
        },
    )
}

private const val DEFAULT_PLAYER_COUNT = 4