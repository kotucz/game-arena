package cz.kotu.gamearena.contacts

import cz.kotu.game.contacts.ai.ContactsAiStart
import cz.kotu.game.contacts.model.ContactsBoardState
import cz.kotu.game.contacts.model.ContactsGameFacade
import cz.kotu.game.contacts.model.ContactsGameFacadeImpl
import cz.kotu.game.contacts.model.ContactsGameState
import cz.kotu.game.contacts.model.GameLogEntry
import cz.kotu.gamearena.GameMetadata
import cz.kotu.gamearena.GamesManager
import cz.kotu.gamearena.InvalidGameConfigException
import cz.kotu.gamearena.ManagedGame
import cz.kotu.gamearena.PushNotificationService
import cz.kotu.gamearena.RunningGamesResponseMapper
import cz.kotu.gamearena.ServerGameContext
import cz.kotu.gamearena.ServerGamePlugin
import cz.kotu.gamearena.StoredGame
import cz.kotu.gamearena.User
import cz.kotu.gamearena.model.FirebaseUid
import cz.kotu.gamearena.model.GameTypes
import cz.kotu.gamearena.routes.contactsGameRoutes
import io.github.aakira.napier.Napier
import io.ktor.server.routing.Route
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

class ContactsServerGamePlugin(
    private val notificationService: PushNotificationService,
    private val contactsAi: ContactsAiStart,
) : ServerGamePlugin {
    override val type: String = GameTypes.CONTACTS

    override fun Route.registerGameRoutes(
        gamesManager: GamesManager,
        mapper: RunningGamesResponseMapper,
    ) {
        contactsGameRoutes(mapper)
    }

    override suspend fun create(
        players: List<User>,
        configJson: String,
        context: ServerGameContext,
    ): ManagedGame {
        val config = try {
            context.json.decodeFromString<ContactsBoardState.ContactsGameConfig>(configJson)
        } catch (error: SerializationException) {
            throw InvalidGameConfigException(error.message ?: "Invalid Contacts configuration")
        }
        val playerBindings = players.map { user ->
            ManagedContactsPlayer(
                playerId = ContactsBoardState.PlayerId(context.nextPlayerId()),
                firebaseUid = user.firebaseUid,
                isAi = user.username == GEMINI_AI_USERNAME,
            )
        }
        validatePlayerBindings(playerBindings)

        val metadata = context.newMetadata(type, playerBindings.map(ManagedContactsPlayer::firebaseUid))
        val impl = ContactsGameFacadeImpl(playerBindings.map(ManagedContactsPlayer::playerId), config)
        val game = ContactsGame(
            metadata = metadata,
            playerBindings = playerBindings,
            contactsGameFacade = PersistingContactsGameFacade(impl) {
                persist(context, metadata, playerBindings, impl)
            },
            messageSender = { player, text -> impl.sendMessage(player, text) },
        )
        persist(context, metadata, playerBindings, game.contactsGameFacade)
        return game
    }

    override suspend fun restore(
        record: StoredGame,
        context: ServerGameContext,
    ): ManagedGame {
        require(record.type == type) { "Cannot restore non-Contacts game type: ${record.type}" }
        val playerBindings = context.json.decodeFromString<List<ManagedContactsPlayer>>(record.playersJson)
        validatePlayerBindings(playerBindings)
        val metadata = GameMetadata(
            id = record.id,
            type = record.type,
            playerUids = playerBindings.map(ManagedContactsPlayer::firebaseUid),
            createdAt = kotlin.time.Instant.fromEpochMilliseconds(record.createdAtMillis),
        )
        val impl = ContactsGameFacadeImpl(
            initialState = context.json.decodeFromString<ContactsGameState>(record.stateJson),
            initialLogs = context.json.decodeFromString<List<GameLogEntry>>(record.logsJson),
        )
        check(
            playerBindings.map(ManagedContactsPlayer::playerId).toSet() ==
                    impl.gameState.value.players.toSet() &&
                    playerBindings.size == impl.gameState.value.players.size,
        ) {
            "Persisted Contacts player bindings do not match game ${metadata.id}"
        }
        return ContactsGame(
            metadata = metadata,
            playerBindings = playerBindings,
            contactsGameFacade = PersistingContactsGameFacade(impl) {
                persist(context, metadata, playerBindings, impl)
            },
            messageSender = impl::sendMessage,
        )
    }

    override fun activate(game: ManagedGame, context: ServerGameContext) {
        val contactsGame = requireNotNull(game as? ContactsGame) {
            "Contacts plugin cannot activate ${game.metadata.type} runtime"
        }
        observeGameNotifications(contactsGame, context)
        startAiPlayers(contactsGame, context)
    }

    internal fun notificationRecipientUids(
        game: ContactsGame,
        phase: ContactsGameState.GamePhase,
    ): List<FirebaseUid> {
        val recipientPlayers = when (phase) {
            is ContactsGameState.GamePhase.GameOver ->
                return game.playerBindings.map(ManagedContactsPlayer::firebaseUid)

            is ContactsGameState.GamePhase.ResolveMultiConnect ->
                listOf(phase.resolveMultiConnect.targetPlayerId)

            is ContactsGameState.GamePhase.StandardTurn -> listOf(phase.activePlayerId)
        }
        return recipientPlayers.map { player ->
            requireNotNull(game.playerBindings.firstOrNull { it.playerId == player }) {
                "Player ${player.value} is missing from the Contacts roster"
            }.firebaseUid
        }
    }

    private suspend fun persist(
        context: ServerGameContext,
        metadata: GameMetadata,
        playerBindings: List<ManagedContactsPlayer>,
        facade: ContactsGameFacade,
    ) {
        context.persist(
            StoredGame(
                id = metadata.id,
                type = metadata.type,
                playersJson = context.json.encodeToString(playerBindings),
                createdAtMillis = metadata.createdAt.toEpochMilliseconds(),
                stateJson = context.json.encodeToString(facade.gameState.value),
                logsJson = context.json.encodeToString(facade.logs.value),
                updatedAtMillis = context.clock().toEpochMilliseconds(),
            ),
        )
    }

    private fun observeGameNotifications(game: ContactsGame, context: ServerGameContext) {
        context.scope.launch {
            var lastState: ContactsGameState.GamePhase? = null
            game.contactsGameFacade.gameState.collect { state ->
                val phase = state.gamePhase
                if (lastState == null) {
                    lastState = phase
                    return@collect
                }
                if (phase == lastState) return@collect

                val recipientUids = try {
                    notificationRecipientUids(game, phase)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Napier.e(error) { "Failed to resolve game notification recipients for ${game.metadata.id}" }
                    return@collect
                }
                if (recipientUids.isEmpty()) {
                    lastState = phase
                    return@collect
                }

                val (title, body) = notificationText(game.metadata, phase)
                runCatching {
                    notificationService.sendToUsers(
                        firebaseUids = recipientUids,
                        title = title,
                        body = body,
                        data = mapOf(
                            "gameId" to game.metadata.id,
                            "gameType" to game.metadata.type,
                            "gamePhase" to phase.javaClass.simpleName,
                        ),
                    )
                }.onFailure { error ->
                    Napier.e(error) { "Failed to send game notification for ${game.metadata.id}" }
                }
                lastState = phase
            }
        }
    }

    private fun startAiPlayers(game: ContactsGame, context: ServerGameContext) {
        Napier.i("startAiPlayers game $game")
        game.contactsGameFacade.gameState.value.players.forEach { player ->
            val binding = game.playerBindings.firstOrNull { it.playerId == player && it.isAi }
            if (binding != null) {
                Napier.i("startAiPlayers $player")
                val runner = contactsAi.start(
                    coroutineScope = context.scope,
                    playerFacade = game.aiPlayer(player),
                    sessionId = game.metadata.id,
                    messageSender = { message -> game.messageSender?.invoke(player, message) },
                )
                if (runner != null) {
                    game.aiRunners[GEMINI_AI_USERNAME] = runner
                }
            }
        }
    }

    private fun notificationText(
        metadata: GameMetadata,
        phase: ContactsGameState.GamePhase,
    ): Pair<String, String> = when (phase) {
        is ContactsGameState.GamePhase.GameOver -> "Game over" to "The game has ended"
        is ContactsGameState.GamePhase.ResolveMultiConnect ->
            "Resolve multi-connect" to "Resolve the multi-connect in ${metadata.type}"

        is ContactsGameState.GamePhase.StandardTurn -> "Your turn" to "It is your turn in ${metadata.type} game"
    }

    private fun validatePlayerBindings(bindings: List<ManagedContactsPlayer>) {
        require(bindings.isNotEmpty()) { "At least one Contacts player is required" }
        require(bindings.all { it.firebaseUid.value.isNotBlank() }) { "Contacts player UIDs must not be blank" }
        require(bindings.map(ManagedContactsPlayer::firebaseUid).distinct().size == bindings.size) {
            "Contacts player UIDs must be unique"
        }
        require(bindings.all { it.playerId.value.isNotBlank() }) { "Contacts player IDs must not be blank" }
        require(bindings.map(ManagedContactsPlayer::playerId).distinct().size == bindings.size) {
            "Contacts player IDs must be unique"
        }
    }
}

private const val GEMINI_AI_USERNAME = "ai:gemini"
