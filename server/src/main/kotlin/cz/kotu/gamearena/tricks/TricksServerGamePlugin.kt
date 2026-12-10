package cz.kotu.gamearena.tricks

import cz.kotu.game.tricks.model.TricksGameConfig
import cz.kotu.game.tricks.model.TricksGameFacadeImpl
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.gamearena.GamesManager
import cz.kotu.gamearena.InvalidGameConfigException
import cz.kotu.gamearena.ManagedGame
import cz.kotu.gamearena.RunningGamesResponseMapper
import cz.kotu.gamearena.ServerGameContext
import cz.kotu.gamearena.ServerGamePlugin
import cz.kotu.gamearena.StoredGame
import cz.kotu.gamearena.User
import cz.kotu.gamearena.model.GameTypes
import cz.kotu.gamearena.routes.tricksGameRoutes
import io.ktor.server.routing.Route
import kotlinx.serialization.SerializationException

class TricksServerGamePlugin : ServerGamePlugin {
    override val type: String = GameTypes.TRICKS

    override fun Route.registerGameRoutes(
        gamesManager: GamesManager,
        mapper: RunningGamesResponseMapper,
    ) {
        tricksGameRoutes(gamesManager)
    }

    override suspend fun create(
        players: List<User>,
        configJson: String,
        context: ServerGameContext,
    ): ManagedGame {
        val config = try {
            context.json.decodeFromString<TricksGameConfig>(configJson)
        } catch (error: SerializationException) {
            throw InvalidGameConfigException(error.message ?: "Invalid Tricks configuration")
        }

        if (players.size !in MIN_TRICKS_PLAYERS..MAX_TRICKS_PLAYERS) {
            throw InvalidGameConfigException(
                "Tricks requires between $MIN_TRICKS_PLAYERS and $MAX_TRICKS_PLAYERS players",
            )
        }
        if (players.any { it.firebaseUid.value.isBlank() || it.username.isBlank() }) {
            throw InvalidGameConfigException("Tricks players must have non-blank UIDs and usernames")
        }
        if (players.map(User::firebaseUid).distinct().size != players.size) {
            throw InvalidGameConfigException("Tricks player UIDs must be unique")
        }
        if (players.map { it.username.lowercase() }.distinct().size != players.size) {
            throw InvalidGameConfigException("Tricks player usernames must be unique")
        }

        val tricksPlayers = players.map { user ->
            TricksPlayer(
                id = TricksPlayerId(context.nextPlayerId()),
                displayName = user.username,
            )
        }
        if (tricksPlayers.any { it.id.value.isBlank() } ||
            tricksPlayers.map(TricksPlayer::id).distinct().size != tricksPlayers.size
        ) {
            throw InvalidGameConfigException("Generated Tricks player IDs must be non-blank and unique")
        }

        val metadata = context.newMetadata(type, players.map(User::firebaseUid))
        val game = ServerTricksGame(
            metadata = metadata,
            gameFacade = TricksGameFacadeImpl(tricksPlayers.map(TricksPlayer::id), config),
            players = tricksPlayers,
            playerIdsByFirebaseUid = players.zip(tricksPlayers).associate { (user, player) ->
                user.firebaseUid to player.id
            },
        )
        context.persist(TricksGamePersistence(context.json, context.clock).toStoredGame(game))
        return game
    }

    override suspend fun restore(
        record: StoredGame,
        context: ServerGameContext,
    ): ManagedGame {
        if (record.type != type) {
            throw IllegalArgumentException("Cannot restore game type ${record.type} as $type")
        }
        return TricksGamePersistence(context.json, context.clock).restore(record)
    }

    override suspend fun persist(game: ManagedGame, context: ServerGameContext) {
        val tricksGame = game as? ServerTricksGame
            ?: error("Tricks plugin cannot persist ${game.metadata.type} runtime")
        context.persist(TricksGamePersistence(context.json, context.clock).toStoredGame(tricksGame))
    }
}

fun GamesManager.tricksGame(id: String): ServerTricksGame? = game(id) as? ServerTricksGame

private const val MIN_TRICKS_PLAYERS = 2
private const val MAX_TRICKS_PLAYERS = 4
