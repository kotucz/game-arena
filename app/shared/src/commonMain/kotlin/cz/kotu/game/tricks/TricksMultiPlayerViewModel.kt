package cz.kotu.game.tricks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.russhwolf.settings.Settings
import cz.kotu.game.tricks.model.TricksGameConfig
import cz.kotu.game.tricks.model.TricksGameFacadeImpl
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerId
import me.tatarka.inject.annotations.Inject

internal data class LocalTricksGame(
    val generation: Int,
    val players: List<TricksPlayer>,
    val facade: TricksGameFacadeImpl,
)

@Inject
class TricksMultiPlayerViewModel(
    private val settings: Settings,
) : ViewModel() {
    internal var game by mutableStateOf(
        createLocalGame(
            generation = 0,
            playerCount = settings.getIntOrNull(PLAYER_COUNT_KEY)
                ?.takeIf { it in 2..4 }
                ?: DEFAULT_PLAYER_COUNT,
        ),
    )
        private set

    var selectedPlayerId by mutableStateOf(game.players.first().id)
        private set

    var showSideBySide by mutableStateOf(
        settings.getBooleanOrNull(SHOW_SIDE_BY_SIDE_KEY) ?: false,
    )
        private set

    fun startNewGame(playerCount: Int) {
        require(playerCount in 2..4)
        settings.putInt(PLAYER_COUNT_KEY, playerCount)
        val nextGame = createLocalGame(game.generation + 1, playerCount)
        game = nextGame
        selectedPlayerId = nextGame.players.first().id
    }

    fun selectPlayer(playerId: TricksPlayerId) {
        require(game.players.any { it.id == playerId })
        selectedPlayerId = playerId
    }

    fun updateLayout(show: Boolean) {
        showSideBySide = show
        settings.putBoolean(SHOW_SIDE_BY_SIDE_KEY, show)
    }
}

private fun createLocalGame(generation: Int, playerCount: Int): LocalTricksGame {
    val players = (1..playerCount).map { number ->
        TricksPlayer(
            id = TricksPlayerId("local-player-$number"),
            displayName = "Player $number",
        )
    }
    val config = if (playerCount == 3) {
        TricksGameConfig(includeTrumpSuit = false, trumpSuit = null)
    } else {
        TricksGameConfig()
    }

    return LocalTricksGame(
        generation = generation,
        players = players,
        facade = TricksGameFacadeImpl(players = players.map(TricksPlayer::id), config = config),
    )
}

private const val PLAYER_COUNT_KEY = "tricks_local_player_count"
private const val SHOW_SIDE_BY_SIDE_KEY = "tricks_local_show_side_by_side"
private const val DEFAULT_PLAYER_COUNT = 4
