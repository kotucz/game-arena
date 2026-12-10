package cz.kotu.gamearena

import cz.kotu.gamearena.model.FirebaseUid
import cz.kotu.gamearena.model.GamePlayer
import cz.kotu.gamearena.model.RunningGameStatus
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    plugins: Set<ServerGamePlugin> = emptySet(),
) : AutoCloseable {
    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val games = ConcurrentHashMap<String, ManagedGame>()
    private val gamesUpdated = MutableStateFlow(0)
    private val json = Json { ignoreUnknownKeys = true }
    private val gamesMutex = Mutex()
    private val pluginsByType = plugins.associateBy(ServerGamePlugin::type).also { indexed ->
        require(indexed.size == plugins.size) { "Server game plugin types must be unique" }
        require(indexed.keys.all(String::isNotBlank)) { "Server game plugin types must not be blank" }
    }
    private val gameContext = object : ServerGameContext {
        override val scope: CoroutineScope = serverScope
        override val json: Json = this@GamesManager.json
        override val clock: () -> Instant = this@GamesManager.clock

        override fun newMetadata(type: String, playerUids: List<FirebaseUid>): GameMetadata =
            this@GamesManager.newMetadata(type, playerUids)

        override fun nextPlayerId(): String = playerIdGenerator()

        override suspend fun persist(record: StoredGame) {
            gameDao?.upsert(record)
        }
    }
    val gamePlugins: Set<ServerGamePlugin>
        get() = pluginsByType.values.toSet()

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

    suspend fun createGame(
        type: String,
        players: List<GamePlayer>,
        configJson: String,
    ): ManagedGame {
        val plugin = pluginsByType[type] ?: throw UnsupportedGameTypeException(type)
        require(players.isNotEmpty()) { "At least one player is required" }
        require(players.map(GamePlayer::uid).distinct().size == players.size) {
            "Game player UIDs must be unique"
        }
        val users = players.map { player ->
            userDao.findByFirebaseUid(player.uid) ?: throw UnknownPlayerException(player.uid)
        }

        return gamesMutex.withLock {
            val game = plugin.create(users, configJson, gameContext)
            require(game.metadata.type == type) {
                "Plugin for $type created game of type ${game.metadata.type}"
            }
            require(game.metadata.playerUids == users.map(User::firebaseUid)) {
                "Plugin for $type created a game with a different player roster"
            }
            val id = game.metadata.id
            require(id.isNotBlank()) { "Game ID must not be blank" }
            check(games.putIfAbsent(id, game) == null) {
                "Game ID is already registered: $id"
            }
            gamesUpdated.value++
            plugin.activate(game, gameContext)
            game
        }
    }

    suspend fun register(game: ManagedGame): ManagedGame = gamesMutex.withLock {
        val id = game.metadata.id
        require(id.isNotBlank()) { "Game ID must not be blank" }
        check(games.putIfAbsent(id, game) == null) {
            "Game ID is already registered: $id"
        }
        gamesUpdated.value++
        game
    }

    suspend fun persistGame(game: ManagedGame) {
        val plugin = pluginsByType[game.metadata.type]
            ?: throw UnsupportedGameTypeException(game.metadata.type)
        plugin.persist(game, gameContext)
    }

    fun game(id: String): ManagedGame? = games[id]

    fun runningGames(): List<RunningGameInfo> = games.values.map { game ->
        game.toRunningGameInfo()
    }

    suspend fun restorePersistedGames() {
        val dao = gameDao ?: return
        val records = dao.list()
        gamesMutex.withLock {
            records.forEach { record ->
                try {
                    val plugin = pluginsByType[record.type]
                        ?: throw UnsupportedGameTypeException(record.type)
                    val game = plugin.restore(record, gameContext)
                    require(game.metadata.id == record.id) {
                        "Plugin for ${record.type} restored game with ID ${game.metadata.id}, expected ${record.id}"
                    }
                    require(game.metadata.type == record.type) {
                        "Plugin for ${record.type} restored game of type ${game.metadata.type}"
                    }
                    games[game.metadata.id] = game
                    plugin.activate(game, gameContext)
                } catch (e: Exception) {
                    Napier.e("Failed to load game ${record.id} (${record.type})", e)
                }
            }
            gamesUpdated.value++
        }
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

    private fun newMetadata(type: String, playerUids: List<FirebaseUid>): GameMetadata {
        var id: String
        do {
            id = idGenerator()
            require(id.isNotBlank()) { "Game ID must not be blank" }
        } while (games.containsKey(id))
        return GameMetadata(id = id, type = type, playerUids = playerUids, createdAt = clock())
    }

    override fun close() {
        serverScope.cancel()
    }
}

data class GameMetadata(
    val id: String,
    val type: String,
    val playerUids: List<FirebaseUid>,
    val createdAt: Instant,
)

interface ManagedGame {
    val metadata: GameMetadata
    val status: Flow<RunningGameStatus>
    val playerIdsByUid: Map<FirebaseUid, String>
        get() = emptyMap()
}

class UnknownPlayerException(uid: FirebaseUid) : Exception("Unknown player uid: $uid")
