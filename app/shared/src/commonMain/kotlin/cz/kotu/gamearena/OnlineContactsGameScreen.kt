package cz.kotu.gamearena

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cz.kotu.game.contacts.ContactsGameViewModel
import cz.kotu.game.contacts.ContactsPlayerScreen
import cz.kotu.game.contacts.ContactsPlayerViewModel
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.arena_back_to_games
import gamearena.app.shared.generated.resources.arena_game_not_found
import gamearena.app.shared.generated.resources.arena_not_logged_in
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun OnlineContactsGameScreen(
    appComponent: AppComponent,
    gameId: String,
    onBack: () -> Unit,
) {
    val gameViewModel: ContactsGameViewModel = viewModel {
        appComponent.contactsGameViewModelFactory(gameId)
    }

    Column {
        TextButton(onClick = onBack) { Text(stringResource(Res.string.arena_back_to_games)) }

        val gameNotFound = gameViewModel.gameNotFound.collectAsState().value
        val username = gameViewModel.username.collectAsState().value

        if (gameNotFound) {
            Text(
                text = stringResource(Res.string.arena_game_not_found, gameId),
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.error,
            )
        } else if (username == null) {
            Text(stringResource(Res.string.arena_not_logged_in))
        } else {
            val playerViewModel: ContactsPlayerViewModel = viewModel {
                ContactsPlayerViewModel(
                    gameFacade = gameViewModel.gameFacade,
                    aiPlayerAdapter = AiPlayerAdapter(
                        aiClient = appComponent.aiClient,
                        gameId = gameId,
                        aiPlayerId = AiPlayerAdapter.GEMINI_AI_PLAYER_USERNAME,
                    ),
                )
            }
            ContactsPlayerScreen(
                viewModel = playerViewModel,
                gameDetailsState = gameViewModel.gameDetails.collectAsState().value,
                onRetryLoadGameDetails = gameViewModel::loadGameDetails,
            )
        }
    }
}
