package cz.kotu.gamearena.contacts

import cz.kotu.game.contacts.ai.AiPlayerRunner
import cz.kotu.game.contacts.model.ContactsBoardState
import cz.kotu.game.contacts.model.ContactsGameFacade
import cz.kotu.game.contacts.model.ContactsGameState
import cz.kotu.game.contacts.model.ContactsPlayerFacade
import cz.kotu.game.contacts.model.ContactsPlayerGameAdapter
import cz.kotu.gamearena.GameMetadata
import cz.kotu.gamearena.GamesManager
import cz.kotu.gamearena.ManagedGame
import cz.kotu.gamearena.model.FirebaseUid
import cz.kotu.gamearena.model.RunningGameStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

data class ContactsGame(
    override val metadata: GameMetadata,
    internal val playerBindings: List<ManagedContactsPlayer>,
    val contactsGameFacade: ContactsGameFacade,
    val messageSender: ((ContactsBoardState.PlayerId, String) -> Unit)? = null,
    val aiRunners: MutableMap<String, AiPlayerRunner> = mutableMapOf(),
) : ManagedGame {
    override val playerIdsByUid: Map<FirebaseUid, String>
        get() = playerBindings.associate { it.firebaseUid to it.playerId.value }

    override val status: Flow<RunningGameStatus> = contactsGameFacade.gameState.map { state ->
        when (val gamePhase = state.gamePhase) {
            is ContactsGameState.GamePhase.GameOver -> RunningGameStatus.ContactsGameOver(gamePhase.reason)
            is ContactsGameState.GamePhase.ResolveMultiConnect ->
                RunningGameStatus.ContactsMultiConnectResolution(gamePhase.resolveMultiConnect.targetPlayerId)

            is ContactsGameState.GamePhase.StandardTurn ->
                RunningGameStatus.ContactsPlayerTurn(gamePhase.activePlayerId)
        }
    }

    suspend fun commandAiPlayer(playerUsername: String, command: String): Boolean {
        val runner = aiRunners[playerUsername] ?: return false
        runner.command(command)
        return true
    }

    fun forUser(firebaseUid: FirebaseUid): ServerContactsGameFacade {
        val player = playerBindings
            .firstOrNull { it.firebaseUid == firebaseUid }
            ?: throw UnknownGamePlayerException(firebaseUid)
        return ServerContactsGameFacade(
            ContactsPlayerGameAdapter(
                playerId = player.playerId,
                gameFacade = contactsGameFacade,
            ),
        )
    }

    fun aiPlayer(playerId: ContactsBoardState.PlayerId): ContactsPlayerFacade =
        ContactsPlayerGameAdapter(
            playerId = playerId,
            gameFacade = contactsGameFacade,
        )
}

@Serializable
data class ManagedContactsPlayer(
    val playerId: ContactsBoardState.PlayerId,
    val firebaseUid: FirebaseUid,
    val isAi: Boolean = false,
)

class UnknownGamePlayerException(uid: FirebaseUid) : Exception("User is not a player in this game: $uid")

fun GamesManager.contactsGame(id: String): ContactsGame? = game(id) as? ContactsGame
