package cz.kotu.gamearena

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cz.kotu.game.tricks.TricksPlayerScreen
import cz.kotu.game.tricks.TricksPlayerViewModel
import cz.kotu.game.tricks.model.NetworkTricksGameFacade
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.gamearena.model.RunningGame
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.arena_back_to_games
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun OnlineTricksGameScreen(
    appComponent: AppComponent,
    game: RunningGame,
    onBack: () -> Unit,
) {
    val currentUser by appComponent.authManager.currentUser.collectAsState()
    val gamePlayer = game.players.firstOrNull { it.uid == currentUser?.uid }
    val tricksPlayer = gamePlayer?.let { player ->
        player.playerId?.let { playerId -> TricksPlayer(TricksPlayerId(playerId), player.username) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TextButton(onClick = onBack) { Text(stringResource(Res.string.arena_back_to_games)) }
        when {
            currentUser == null -> CircularProgressIndicator(modifier = Modifier.padding(16.dp))
            tricksPlayer == null -> Text(
                text = "Your player identity was not found in game metadata.",
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.error,
            )

            else -> {
                val facade = remember(game.id, tricksPlayer) {
                    NetworkTricksGameFacade(
                        player = tricksPlayer,
                        httpClient = appComponent.httpClient,
                        gameId = game.id,
                        awaitLogin = appComponent.authManager::awaitLogin,
                    )
                }
                val playerViewModel: TricksPlayerViewModel = viewModel(key = game.id) {
                    TricksPlayerViewModel(facade)
                }
                TricksPlayerScreen(viewModel = playerViewModel, modifier = Modifier.weight(1f))
            }
        }
    }
}
