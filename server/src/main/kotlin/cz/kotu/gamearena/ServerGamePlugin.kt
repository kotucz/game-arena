package cz.kotu.gamearena

import cz.kotu.gamearena.model.FirebaseUid
import io.ktor.server.routing.Route
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import kotlin.time.Instant

interface ServerGamePlugin {
    val type: String

    suspend fun create(
        players: List<User>,
        configJson: String,
        context: ServerGameContext,
    ): ManagedGame

    suspend fun restore(
        record: StoredGame,
        context: ServerGameContext,
    ): ManagedGame

    suspend fun persist(game: ManagedGame, context: ServerGameContext) {}

    fun activate(game: ManagedGame, context: ServerGameContext) {}

    fun Route.registerGameRoutes(
        gamesManager: GamesManager,
        mapper: RunningGamesResponseMapper,
    ) {
    }
}

interface ServerGameContext {
    val scope: CoroutineScope
    val json: Json
    val clock: () -> Instant

    fun newMetadata(type: String, playerUids: List<FirebaseUid>): GameMetadata
    fun nextPlayerId(): String
    suspend fun persist(record: StoredGame)
}

class UnsupportedGameTypeException(type: String) :
    Exception("Unsupported game type: $type")

class InvalidGameConfigException(message: String = "Invalid game configuration") :
    Exception(message)
