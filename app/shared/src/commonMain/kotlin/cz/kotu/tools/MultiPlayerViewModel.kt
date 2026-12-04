package cz.kotu.tools

import androidx.lifecycle.ViewModel
import cz.kotu.game.contacts.model.ContactsBoardState
import cz.kotu.game.contacts.model.ContactsGameFacadeImpl
import cz.kotu.game.contacts.model.ContactsPlayerFacade
import cz.kotu.game.contacts.model.ContactsPlayerGameAdapter
import cz.kotu.game.contacts.model.NetworkContactsGameFacade
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

typealias DebugHttpClientFactory = (String) -> HttpClient

data class MultiPlayerUser(
    val username: String,
    val playerId: ContactsBoardState.PlayerId,
)

@Inject
class MultiPlayerViewModel(
    @Assisted private val remoteGameId: String,
    @Assisted private val debugHttpClientFactory: (String) -> HttpClient,
) : ViewModel() {
    val players = listOf(
        MultiPlayerUser("alice", ContactsBoardState.PlayerId("local-player-1")),
        MultiPlayerUser("bob", ContactsBoardState.PlayerId("local-player-2")),
    )

    private val playerClients = mutableMapOf<String, HttpClient>()

    private val localFacade = ContactsGameFacadeImpl(
        playerIds = players.map(MultiPlayerUser::playerId),
        config = ContactsBoardState.ContactsGameConfig(
            blueCount = 12,
            yellowCount = 4,
            redCount = 2,
        ),
    )
    private val networkScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun getOrCreateClient(username: String): HttpClient {
        return playerClients.getOrPut(username) {
            debugHttpClientFactory(username)
        }
    }

    fun gameFacadeForPlayer(player: MultiPlayerUser): ContactsPlayerFacade = if (remoteGameId.isNotBlank()) {
        NetworkContactsGameFacade(
            httpClient = getOrCreateClient(player.username),
            gameId = remoteGameId,
            scope = networkScope,
        )
    } else {
        ContactsPlayerGameAdapter(
            playerId = player.playerId,
            gameFacade = localFacade,
        )

    }

    override fun onCleared() {
        networkScope.cancel()
    }
}
