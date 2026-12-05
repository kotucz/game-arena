package cz.kotu.gamearena

import cz.kotu.game.tricks.model.TricksGameFacadeImpl
import cz.kotu.game.tricks.model.TricksGameState
import cz.kotu.game.tricks.model.TricksPlayer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Instant

internal class TricksGamePersistence(
    private val json: Json,
    private val clock: () -> Instant = Clock.System::now,
) {
    fun toStoredGame(game: ServerTricksGame): StoredGame =
        StoredGame(
            id = game.metadata.id,
            type = TRICKS_GAME_TYPE,
            playersJson = json.encodeToString(game.persistedPlayerBindings()),
            createdAtMillis = game.metadata.createdAt.toEpochMilliseconds(),
            stateJson = json.encodeToString(game.gameFacade.gameState.value),
            updatedAtMillis = clock().toEpochMilliseconds(),
        )

    fun restore(record: StoredGame): ServerTricksGame {
        require(record.type == TRICKS_GAME_TYPE) {
            "Cannot restore non-Tricks game type: ${record.type}"
        }
        val playerBindings = json.decodeFromString<List<PersistedTricksPlayer>>(record.playersJson)
        val state = json.decodeFromString<TricksGameState>(record.stateJson)
        val players = playerBindings.map(PersistedTricksPlayer::player)
        val playerIdsByFirebaseUid = playerBindings.associate { binding ->
            binding.firebaseUid to binding.player.id
        }
        val metadata = GameMetadata(
            id = record.id,
            type = record.type,
            playerUids = playerBindings.map(PersistedTricksPlayer::firebaseUid),
            createdAt = Instant.fromEpochMilliseconds(record.createdAtMillis),
        )
        return ServerTricksGame(
            metadata = metadata,
            gameFacade = TricksGameFacadeImpl(initialState = state),
            players = players,
            playerIdsByFirebaseUid = playerIdsByFirebaseUid,
        )
    }
}

@Serializable
internal data class PersistedTricksPlayer(
    val firebaseUid: String,
    val player: TricksPlayer,
)

private const val TRICKS_GAME_TYPE = "tricks"
