package cz.kotu.game.haunted

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import com.russhwolf.settings.Settings
import cz.kotu.game.haunted.model.HauntedGameFacade
import cz.kotu.game.haunted.model.HauntedGameFacadeImpl
import cz.kotu.game.haunted.model.HauntedGameState
import cz.kotu.game.haunted.model.HauntedPlayerGameAdapter
import cz.kotu.game.haunted.model.HauntedPlayerId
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

internal class LocalHauntedGame(
    val generation: Int,
    facade: HauntedGameFacade,
    val players: List<HauntedLocalPlayer>,
) {
    // One ViewModel per player, created with the game and owned by the
    // multi-player ViewModel; panels receive the instance for their player
    // instead of looking one up via the Compose viewModel() factory.
    val playerViewModels: Map<HauntedPlayerId, HauntedPlayerViewModel> =
        players.associate { player ->
            player.id to HauntedPlayerViewModel(
                HauntedPlayerGameAdapter(player.id, facade),
            )
        }

    fun playerViewModel(playerId: HauntedPlayerId): HauntedPlayerViewModel =
        playerViewModels.getValue(playerId)

    fun clearPlayerViewModels() {
        playerViewModels.values.forEach { it.release() }
    }
}

@Inject
class HauntedMultiPlayerViewModel(
    settings: Settings,
) : ViewModel() {
    private val persistence = HauntedGamePersistence(settings)

    internal var game by mutableStateOf(
        createLocalGame(
            generation = 0,
            playerCount = DEFAULT_PLAYER_COUNT,
            persistence = persistence,
            initialState = persistence.restore(),
        ),
    )
        private set

    var selectedPlayerId by mutableStateOf(game.players.first().id)
        private set

    var showSideBySide by mutableStateOf(false)
        private set

    fun startNewGame(playerCount: Int) {
        val nextGame = createLocalGame(game.generation + 1, playerCount, persistence)
        game.clearPlayerViewModels()
        game = nextGame
        selectedPlayerId = nextGame.players.first().id
    }

    fun selectPlayer(playerId: HauntedPlayerId) {
        require(game.players.any { it.id == playerId })
        selectedPlayerId = playerId
    }

    fun updateLayout(show: Boolean) {
        showSideBySide = show
    }

    override fun onCleared() {
        game.clearPlayerViewModels()
    }
}

private fun createLocalGame(
    generation: Int,
    playerCount: Int,
    persistence: HauntedGamePersistence,
    initialState: HauntedGameState? = null,
): LocalHauntedGame {
    val delegate = if (initialState != null) {
        HauntedGameFacadeImpl(initialState = initialState)
    } else {
        HauntedGameFacadeImpl(playerCount = playerCount)
    }
    val facade = PersistingHauntedGameFacade(delegate) {
        persistence.save(delegate.gameState.value)
    }
    if (initialState == null) {
        persistence.save(delegate.gameState.value)
    }
    return LocalHauntedGame(
        generation = generation,
        facade = facade,
        players = facade.gameState.value.players.mapIndexed { index, id ->
            HauntedLocalPlayer(id, HauntedPlayerColor.entries[index])
        },
    )
}

private const val DEFAULT_PLAYER_COUNT = 4