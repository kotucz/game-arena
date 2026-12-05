package cz.kotu.gamearena

import cz.kotu.game.contacts.ai.AiPlayerRunner
import cz.kotu.game.contacts.ai.ContactsAiStart
import cz.kotu.game.contacts.model.ContactsBoardState
import cz.kotu.game.contacts.model.ContactsGameFacade
import cz.kotu.game.contacts.model.ContactsGameFacadeImpl
import cz.kotu.game.contacts.model.ContactsGameState
import cz.kotu.game.contacts.model.ContactsPlayerFacade
import cz.kotu.game.contacts.model.ContactsPlayerGameAdapter
import cz.kotu.game.contacts.model.GameLogEntry
import cz.kotu.game.tricks.model.TricksGameConfig
import cz.kotu.game.tricks.model.TricksGameFacadeImpl
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.gamearena.model.GamePlayer
import cz.kotu.gamearena.model.GameTypes
import cz.kotu.gamearena.model.RunningGameStatus
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Instant

class GamesManager(
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val playerIdGenerator: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Instant = Clock.System::now,
    private val gameDao: GameDao? = null,
    private val userDao: UserDao,
    private val notificationService: PushNotificationService = NoopPushNotificationService(),
    private val contactsAi: ContactsAiStart,
) {
    private val notificationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val games = ConcurrentHashMap<String, ManagedGame>()
    private val gamesUpdated = MutableStateFlow(0)
    private val json = Json { ignoreUnknownKeys = true }
    private val tricksPersistence = TricksGamePersistence(json, clock)
    private val gamesMutex = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    val runningGames: Flow<List<RunningGameInfo>> = gamesUpdated.flatMapLatest {
        val gameFlows = games.values.map { game ->
            game.status.map { status ->
                game.toRunningGameInfo(status = status)
            }
        }
        if (gameFlows.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(gameFlows) { it.toList() }
        }
    }

    suspend fun createContactsGame(
        players: List<GamePlayer>,
        config: ContactsBoardState.ContactsGameConfig,
    ): ContactsGame {
        val playerBindings = players.map { gamePlayer ->
            val user = userDao.findByFirebaseUid(gamePlayer.uid)
                ?: throw UnknownPlayerException(gamePlayer.uid)
            ManagedContactsPlayer(
                playerId = ContactsBoardState.PlayerId(playerIdGenerator()),
                firebaseUid = user.firebaseUid,
                isAi = user.username == GEMINI_AI_USERNAME,
            )
        }
        return createContactsGameInternal(
            playerBindings = playerBindings,
            config = config,
        )
    }

    suspend fun createContactsGameInternal(
        playerBindings: List<ManagedContactsPlayer>,
        config: ContactsBoardState.ContactsGameConfig,
    ): ContactsGame = gamesMutex.withLock {
        require(playerBindings.map(ManagedContactsPlayer::firebaseUid).distinct().size == playerBindings.size) {
            "Contacts player UIDs must be unique"
        }
        require(playerBindings.all { it.playerId.value.isNotBlank() }) {
            "Contacts player IDs must not be blank"
        }
        require(playerBindings.isNotEmpty()) { "At least one Contacts player is required" }
        val playerIds = playerBindings.map(ManagedContactsPlayer::playerId)
        require(playerIds.distinct().size == playerIds.size) { "Contacts player IDs must be unique" }
        val playerUids = playerBindings.map(ManagedContactsPlayer::firebaseUid)
        val metadata = newMetadata(GameTypes.CONTACTS, playerUids)
        val impl = ContactsGameFacadeImpl(
            playerIds,
            config,
        )
        val game = ContactsGame(
            metadata = metadata,
            playerBindings = playerBindings,
            contactsGameFacade = persistingFacade(metadata, playerBindings, impl),
            messageSender = { player, text -> impl.sendMessage(player, text) },
        )
        persist(metadata, playerBindings, game.contactsGameFacade)
        games[metadata.id] = game
        gamesUpdated.value++
        activate(game)
        game
    }

    suspend fun createTricksGame(
        players: List<GamePlayer>,
        config: TricksGameConfig = TricksGameConfig(),
    ): ServerTricksGame {
        require(players.size in MIN_TRICKS_PLAYERS..MAX_TRICKS_PLAYERS) {
            "Tricks requires between $MIN_TRICKS_PLAYERS and $MAX_TRICKS_PLAYERS players"
        }
        require(players.all { it.uid.isNotBlank() }) { "Tricks player UIDs must not be blank" }
        require(players.map(GamePlayer::uid).distinct().size == players.size) {
            "Tricks player UIDs must be unique"
        }
        val playerBindings = players.associate { gamePlayer ->
            val user = userDao.findByFirebaseUid(gamePlayer.uid)
                ?: throw UnknownPlayerException(gamePlayer.uid)
            user.firebaseUid to TricksPlayer(
                id = TricksPlayerId(playerIdGenerator()),
                displayName = user.username,
            )
        }
        return createTricksGameInternal(playerBindings, config)
    }

    internal suspend fun createTricksGameInternal(
        playerBindings: Map<String, TricksPlayer>,
        config: TricksGameConfig = TricksGameConfig(),
    ): ServerTricksGame = gamesMutex.withLock {
        require(playerBindings.size in MIN_TRICKS_PLAYERS..MAX_TRICKS_PLAYERS) {
            "Tricks requires between $MIN_TRICKS_PLAYERS and $MAX_TRICKS_PLAYERS players"
        }
        require(playerBindings.keys.all(String::isNotBlank)) {
            "Tricks player UIDs must not be blank"
        }
        val players = playerBindings.values.toList()
        require(players.all { it.displayName.isNotBlank() }) {
            "Tricks player usernames must not be blank"
        }
        require(players.map { it.displayName.lowercase() }.distinct().size == players.size) {
            "Tricks player usernames must be unique"
        }
        require(players.map(TricksPlayer::id).distinct().size == players.size) {
            "Tricks player IDs must be unique"
        }
        require(players.all { it.id.value.isNotBlank() }) { "Tricks player IDs must not be blank" }

        val metadata = newMetadata(GameTypes.TRICKS, playerBindings.keys.toList())
        val game = ServerTricksGame(
            metadata = metadata,
            gameFacade = TricksGameFacadeImpl(players.map(TricksPlayer::id), config),
            players = players,
            playerIdsByFirebaseUid = playerBindings.mapValues { (_, player) -> player.id },
        )
        persistTricksGame(game)
        games[metadata.id] = game
        gamesUpdated.value++
        game
    }

    internal suspend fun persistTricksGame(game: ServerTricksGame) {
        gameDao?.upsert(tricksPersistence.toStoredGame(game))
    }

    private fun activate(game: ContactsGame) {
        observeGameNotifications(game)
        startAiPlayers(game)
    }

    suspend fun register(game: ManagedGame): ManagedGame = gamesMutex.withLock {
        require(game !is ContactsGame) {
            "Contacts games must be created or restored through GamesManager"
        }
        val id = game.metadata.id
        require(id.isNotBlank()) { "Game ID must not be blank" }
        check(games.putIfAbsent(id, game) == null) {
            "Game ID is already registered: $id"
        }
        gamesUpdated.value++
        game
    }

    fun game(id: String): ManagedGame? = games[id]

    fun contactsGame(id: String): ContactsGame? = games[id] as? ContactsGame

    fun tricksGame(id: String): ServerTricksGame? = games[id] as? ServerTricksGame

    fun runningGames(): List<RunningGameInfo> = games.values.map { game ->
        game.toRunningGameInfo()
    }

    private suspend fun persist(
        metadata: GameMetadata,
        playerBindings: List<ManagedContactsPlayer>,
        facade: ContactsGameFacade,
    ) {
        val dao = gameDao ?: return
        val record = StoredGame(
            id = metadata.id,
            type = metadata.type,
            playersJson = encodePlayerBindings(playerBindings),
            createdAtMillis = metadata.createdAt.toEpochMilliseconds(),
            stateJson = json.encodeToString(facade.gameState.value),
            logsJson = json.encodeToString(facade.logs.value),
            updatedAtMillis = clock().toEpochMilliseconds(),
        )
        dao.upsert(record)
    }

    private fun persistingFacade(
        metadata: GameMetadata,
        playerBindings: List<ManagedContactsPlayer>,
        facade: ContactsGameFacade,
    ): ContactsGameFacade {
        return PersistingContactsGameFacade(facade) {
            persist(metadata, playerBindings, facade)
        }
    }

    suspend fun restorePersistedGames() {
        val dao = gameDao ?: return
        val records = dao.list()
        gamesMutex.withLock {
            records.forEach { record ->
                try {
                    when (record.type) {
                        GameTypes.TRICKS -> {
                            val game = tricksPersistence.restore(record)
                            games[game.id] = game
                        }
                        GameTypes.CONTACTS -> {
                            val playerBindings = decodePlayerBindings(record.playersJson)
                            val metadata = GameMetadata(
                                id = record.id,
                                type = record.type,
                                playerUids = playerBindings.map(ManagedContactsPlayer::firebaseUid),
                                createdAt = Instant.fromEpochMilliseconds(record.createdAtMillis),
                            )
                            val impl = ContactsGameFacadeImpl(
                                initialState = json.decodeFromString<ContactsGameState>(record.stateJson),
                                initialLogs = json.decodeFromString<List<GameLogEntry>>(record.logsJson),
                            )
                            val statePlayers = impl.gameState.value.players
                            check(
                                playerBindings.size == statePlayers.size &&
                                    playerBindings.map(ManagedContactsPlayer::playerId).distinct().size == playerBindings.size &&
                                    playerBindings.map(ManagedContactsPlayer::firebaseUid).distinct().size == playerBindings.size &&
                                    playerBindings.map(ManagedContactsPlayer::playerId).toSet() == statePlayers.toSet() &&
                                    statePlayers.distinct().size == statePlayers.size,
                            ) {
                                "Persisted Contacts player bindings do not match game ${metadata.id}"
                            }
                            val game = ContactsGame(
                                metadata = metadata,
                                playerBindings = playerBindings,
                                contactsGameFacade = persistingFacade(metadata, playerBindings, impl),
                                messageSender = impl::sendMessage,
                            )
                            games[metadata.id] = game
                            activate(game)
                        }
                    }
                } catch (e: Exception) {
                    Napier.e("Failed to load game ${record.id} (${record.type})", e)
                }
            }
            gamesUpdated.value++
        }
    }

    private fun observeGameNotifications(game: ContactsGame) {
        notificationScope.launch {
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

    private fun startAiPlayers(game: ContactsGame) {
        Napier.i("startAiPlayers game $game")
        game.contactsGameFacade.gameState.value.players.forEach { player ->
            val binding = game.playerBindings.firstOrNull { it.playerId == player && it.isAi }
            if (binding != null) {
                Napier.i("startAiPlayers $player")
                val runner = contactsAi.start(
                    coroutineScope = notificationScope,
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

    internal fun notificationRecipientUids(
        game: ContactsGame,
        phase: ContactsGameState.GamePhase,
    ): List<String> {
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

    private fun notificationText(
        metadata: GameMetadata,
        phase: ContactsGameState.GamePhase,
    ): Pair<String, String> = when (phase) {
        is ContactsGameState.GamePhase.GameOver -> "Game over" to "The game has ended"
        is ContactsGameState.GamePhase.ResolveMultiConnect -> "Resolve multi-connect" to "Resolve the multi-connect in ${metadata.type}"
        is ContactsGameState.GamePhase.StandardTurn -> "Your turn" to "It is your turn in ${metadata.type} game"
    }

    private fun ManagedGame.toRunningGameInfo(
        status: RunningGameStatus = RunningGameStatus.Unknown,
    ) = RunningGameInfo(
        id = metadata.id,
        type = metadata.type,
        playerUids = metadata.playerUids,
        playerIdsByUid = playerIdsByUid,
        createdAt = metadata.createdAt,
        status = status,
    )

    private fun newMetadata(type: String, playerUids: List<String>): GameMetadata {
        var id: String
        do {
            id = idGenerator()
            require(id.isNotBlank()) { "Game ID must not be blank" }
        } while (games.containsKey(id))
        return GameMetadata(id = id, type = type, playerUids = playerUids, createdAt = clock())
    }

    private fun encodePlayerBindings(bindings: List<ManagedContactsPlayer>): String =
        json.encodeToString(bindings)

    private fun decodePlayerBindings(playersJson: String): List<ManagedContactsPlayer> =
        json.decodeFromString(playersJson)
}

data class GameMetadata(
    val id: String,
    val type: String,
    val playerUids: List<String>,
    val createdAt: Instant,
)

interface ManagedGame {
    val metadata: GameMetadata
    val status: Flow<RunningGameStatus>
    val playerIdsByUid: Map<String, String>
        get() = emptyMap()
}

data class ContactsGame(
    override val metadata: GameMetadata,
    internal val playerBindings: List<ManagedContactsPlayer>,
    val contactsGameFacade: ContactsGameFacade,
    val messageSender: ((ContactsBoardState.PlayerId, String) -> Unit)? = null,
    val aiRunners: MutableMap<String, AiPlayerRunner> = mutableMapOf(),
) : ManagedGame {
    override val playerIdsByUid: Map<String, String>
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

    fun forUser(firebaseUid: String): ServerContactsGameFacade {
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

    fun aiPlayer(playerId: ContactsBoardState.PlayerId): ContactsPlayerFacade {
        return ContactsPlayerGameAdapter(
            playerId = playerId,
            gameFacade = contactsGameFacade,
        )
    }
}

@Serializable
data class ManagedContactsPlayer(
    val playerId: ContactsBoardState.PlayerId,
    val firebaseUid: String,
    val isAi: Boolean = false,
)

private const val GEMINI_AI_USERNAME = "ai:gemini"
private const val MIN_TRICKS_PLAYERS = 2
private const val MAX_TRICKS_PLAYERS = 4

class UnknownPlayerException(uid: String) : Exception("Unknown player uid: $uid")
class UnknownGamePlayerException(uid: String) : Exception("User is not a player in this game: $uid")
