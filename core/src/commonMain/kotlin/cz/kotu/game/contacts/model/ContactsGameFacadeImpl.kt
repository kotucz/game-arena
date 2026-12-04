package cz.kotu.game.contacts.model

import cz.kotu.game.contacts.model.ContactsGameState.GamePhase.StandardTurn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlin.time.Clock

class ContactsGameFacadeImpl(
    private val _gameState: MutableStateFlow<ContactsGameState>,
    private val _logs: MutableStateFlow<List<GameLogEntry>> = MutableStateFlow(listOf()),
) : ContactsGameFacade {
    constructor(
        playerIds: List<ContactsBoardState.PlayerId>,
        config: ContactsBoardState.ContactsGameConfig,
    ) : this(
        MutableStateFlow(createInitialState(playerIds, config)),
        MutableStateFlow(listOf()),
    )

    constructor(initialState: ContactsGameState, initialLogs: List<GameLogEntry> = emptyList()) : this(
        MutableStateFlow(initialState),
        MutableStateFlow(initialLogs),
    )

    override val gameState: StateFlow<ContactsGameState> = _gameState.asStateFlow()
    override val logs: StateFlow<List<GameLogEntry>> = _logs.asStateFlow()


    override suspend fun action(
        playerId: ContactsBoardState.PlayerId,
        actionType: ContactsBoardState.ActionType,
        playerContacts: Set<ContactsBoardState.ContactId>,
        otherContacts: Set<ContactsBoardState.ContactId>,
    ): Result<Unit> {
        val currentState = this@ContactsGameFacadeImpl.gameState.value
        return try {
            val nextState = currentState.applyAction(
                playerId = playerId,
                actionType = actionType,
                playerContacts = playerContacts,
                otherContacts = otherContacts,
                addRichGameLog = ::addRichGameLog,
            )
            _gameState.value = nextState
            Result.success(Unit)
        } catch (error: InvalidActionException) {
            Result.failure(error)
        }
    }

    private fun addGameLog(text: String) {
        _logs.value += GameLogEntry(
            Clock.System.now(),
            text,
        )
    }

    fun sendMessage(
        playerId: ContactsBoardState.PlayerId,
        text: String,
    ) {
        val logTokens = LogBuilder().apply {
            player(playerId)
            text(text)
        }.build()
        _logs.value += GameLogEntry(
            Clock.System.now(),
            Json.encodeToString(logTokens),
        )
    }

    private fun addRichGameLog(block: LogBuilder.() -> Unit) {
        val logTokens = LogBuilder().apply(block).build()
        _logs.value += GameLogEntry(
            Clock.System.now(),
            Json.encodeToString(logTokens),
        )
    }

    private companion object {
        fun createInitialState(
            playerIds: List<ContactsBoardState.PlayerId>,
            config: ContactsBoardState.ContactsGameConfig,
        ): ContactsGameState {
            require(playerIds.isNotEmpty()) { "At least one player is required" }
            require(playerIds.all { it.value.isNotBlank() }) { "Player IDs must not be blank" }
            require(playerIds.map { it.value.lowercase() }.distinct().size == playerIds.size) {
                "Player IDs must be unique"
            }
            return ContactsGameState(
                board = ContactsBoardState.create(playerIds, config),
                players = playerIds,
                gamePhase = StandardTurn(playerIds.first()),
            )
        }
    }
}
