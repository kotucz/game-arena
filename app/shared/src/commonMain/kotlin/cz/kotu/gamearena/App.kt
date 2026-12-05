package cz.kotu.gamearena

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.savedstate.read
import com.mmk.kmpnotifier.KMPNotifier
import com.mmk.kmpnotifier.push.firebase.firebasePushNotifier
import cz.kotu.game.contacts.ContactsGameViewModel
import cz.kotu.game.contacts.ContactsPlayerScreen
import cz.kotu.game.contacts.ContactsPlayerViewModel
import cz.kotu.game.gotfive.GameViewModel
import cz.kotu.game.gotfive.Table
import cz.kotu.game.tricks.TricksMultiPlayerScreen
import cz.kotu.game.tricks.TricksPlayerScreen
import cz.kotu.game.tricks.TricksPlayerViewModel
import cz.kotu.game.tricks.model.NetworkTricksGameFacade
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.gamearena.model.GameTypes
import cz.kotu.gamearena.model.RunningGame
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.arena_back_to_games
import gamearena.app.shared.generated.resources.arena_enable_notifications
import gamearena.app.shared.generated.resources.arena_game_not_found
import gamearena.app.shared.generated.resources.arena_not_logged_in
import gamearena.app.shared.generated.resources.arena_try_again
import org.jetbrains.compose.resources.stringResource

internal const val GAMES_ROUTE = "games"
internal const val GOT_FIVE_ROUTE = "got-five"
internal const val TRICKS_LOCAL_ROUTE = "tricks-local"
internal const val DEBUG_ROUTE = "debug"
internal const val GAME_ROUTE = "game/{gameId}"
internal const val GAME_ID_ARGUMENT = "gameId"

@Composable
@Preview
fun App(
    appComponent: AppComponent = remember { AppComponent::class.create() },
    askNotificationPermission: ((onPermissionResult: (isGranted: Boolean) -> Unit) -> Unit) =
        { onResult -> KMPNotifier.permissionUtil.askNotificationPermission(onResult) },
    requestPushToken: suspend () -> String? = { KMPNotifier.firebasePushNotifier.getToken() },
) {
    val settings = appComponent.settings
    var themeMode by remember(settings) {
        mutableStateOf(AppThemeMode.fromPreference(settings.getStringOrNull(THEME_MODE_KEY)))
    }

    GameArenaTheme(themeMode) {
        val navController = rememberNavController()
        val authManager = appComponent.authManager
        val notifications = appComponent.notifications
        val username by authManager.currentUsername.collectAsState()
        var showAuthModal by remember { mutableStateOf(false) }
        var showNotificationPermissionPrompt by remember { mutableStateOf(false) }

        LaunchedEffect(username) {
            if (username.isNullOrBlank()) {
                showNotificationPermissionPrompt = false
            } else {
                KMPNotifier.permissionUtil.hasNotificationPermission { isGranted ->
                    showNotificationPermissionPrompt = !isGranted
                    if (isGranted) {
                        notifications.onNotificationPermission(true, requestPushToken)
                    }
                }
            }
        }

        LaunchedEffect(authManager) {
            authManager.unauthorizedEvent.collect {
                showAuthModal = true
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier.safeContentPadding().fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (showNotificationPermissionPrompt) {
                    TextButton(
                        onClick = {
                            askNotificationPermission { isGranted ->
                                notifications.onNotificationPermission(isGranted, requestPushToken)
                                showNotificationPermissionPrompt = false
                            }
                        },
                    ) {
                        Text(stringResource(Res.string.arena_enable_notifications))
                    }
                }

                NavHost(navController, startDestination = GAMES_ROUTE) {
                    composable(GAMES_ROUTE) {
                        val gamesViewModel: GamesViewModel = viewModel { appComponent.gamesViewModelFactory() }
                        GamesScreen(
                            viewModel = gamesViewModel,
                            themeMode = themeMode,
                            onThemeModeChange = { mode ->
                                themeMode = mode
                                settings.putString(THEME_MODE_KEY, mode.name)
                            },
                            onStartGotFive = { navController.navigate(GOT_FIVE_ROUTE) },
                            onStartTricksLocal = { navController.navigate(TRICKS_LOCAL_ROUTE) },
                            onDebugClick = { navController.navigate(DEBUG_ROUTE) },
                            onGameClick = { game -> navController.navigate("game/${game.id}") },
                        )
                    }

                    composable(GOT_FIVE_ROUTE) {
                        GotFiveScreen(
                            appComponent = appComponent,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(TRICKS_LOCAL_ROUTE) {
                        TricksMultiPlayerScreen(
                            appComponent = appComponent,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(DEBUG_ROUTE) {
                        DebugScreen(
                            notifications = notifications,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = GAME_ROUTE,
                        arguments = listOf(
                            navArgument(GAME_ID_ARGUMENT) {
                                type = NavType.StringType
                            },
                        ),
                    ) { entry ->
                        val gameId = entry.arguments?.read {
                            getString(GAME_ID_ARGUMENT)
                        }
                        if (gameId != null) {
                            OnlineGameScreen(
                                appComponent = appComponent,
                                gameId = gameId,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
                BrowserNavigationEffect(navController)
            }
        }

        if (showAuthModal) {
            Dialog(onDismissRequest = {}) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    val authViewModel: AuthViewModel = viewModel { appComponent.authViewModelFactory() }
                    AuthScreen(
                        viewModel = authViewModel,
                        onAuthenticated = {
                            showAuthModal = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineGameScreen(
    appComponent: AppComponent,
    gameId: String,
    onBack: () -> Unit,
) {
    var game by remember(gameId) { mutableStateOf<RunningGame?>(null) }
    var errorMessage by remember(gameId) { mutableStateOf<String?>(null) }
    var loadAttempt by remember(gameId) { mutableStateOf(0) }

    LaunchedEffect(gameId, loadAttempt) {
        game = null
        errorMessage = null
        appComponent.gamesClient.runningGame(gameId).fold(
            onSuccess = { game = it },
            onFailure = { errorMessage = it.message ?: "Could not load game" },
        )
    }

    val loadedGame = game
    when {
        errorMessage != null -> Column {
            TextButton(onClick = onBack) { Text(stringResource(Res.string.arena_back_to_games)) }
            Text(errorMessage!!, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { loadAttempt++ }) {
                Text(stringResource(Res.string.arena_try_again))
            }
        }

        loadedGame == null -> Column {
            TextButton(onClick = onBack) { Text(stringResource(Res.string.arena_back_to_games)) }
            CircularProgressIndicator(modifier = Modifier.padding(16.dp))
        }

        else -> when (loadedGame.type) {
            GameTypes.CONTACTS -> ContactsGameScreen(appComponent, gameId, onBack)
            GameTypes.TRICKS -> TricksOnlineGameScreen(appComponent, loadedGame, onBack)
            else -> Column {
                TextButton(onClick = onBack) { Text(stringResource(Res.string.arena_back_to_games)) }
                Text("Unsupported game type: ${loadedGame.type}", modifier = Modifier.padding(16.dp))
            }
        }
    }
}

@Composable
private fun TricksOnlineGameScreen(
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

private const val THEME_MODE_KEY = "theme_mode"

@Composable
private fun ContactsGameScreen(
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

@Composable
private fun GotFiveScreen(
    appComponent: AppComponent,
    onBack: () -> Unit,
) {
    val gameViewModel: GameViewModel = viewModel { appComponent.gameViewModelFactory() }
    TextButton(onClick = onBack) { Text(stringResource(Res.string.arena_back_to_games)) }
    Table(gameViewModel, Modifier.width(960.dp))
}
