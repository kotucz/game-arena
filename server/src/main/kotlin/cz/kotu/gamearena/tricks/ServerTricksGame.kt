package cz.kotu.gamearena.tricks

import cz.kotu.game.tricks.model.TricksGameFacade
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerGameAdapter
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.gamearena.GameMetadata
import cz.kotu.gamearena.ManagedGame
import cz.kotu.gamearena.model.FirebaseUid
import cz.kotu.gamearena.model.RunningGameStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class ServerTricksGame(
    override val metadata: GameMetadata,
    internal val gameFacade: TricksGameFacade,
    players: List<TricksPlayer>,
    playerIdsByFirebaseUid: Map<FirebaseUid, TricksPlayerId>,
) : ManagedGame {
    val id: String get() = metadata.id

    internal val players = players.toList()
    private val playersById = this.players.associateBy(TricksPlayer::id)
    private val playerIdsByFirebaseUid = playerIdsByFirebaseUid.toMap()

    override val status: Flow<RunningGameStatus> = flowOf(RunningGameStatus.Unknown)

    override val playerIdsByUid: Map<FirebaseUid, String>
        get() = playerIdsByFirebaseUid.mapValues { (_, playerId) -> playerId.value }

    init {
        require(id.isNotBlank()) { "Game ID must not be blank" }
        require(playersById.size == players.size) { "Tricks player IDs must be unique" }
        require(playersById.keys == gameFacade.gameState.value.players.toSet()) {
            "Tricks player roster must match the game state"
        }
        require(playerIdsByFirebaseUid.keys.all { it.value.isNotBlank() }) {
            "Firebase UIDs must not be blank"
        }
        require(playerIdsByFirebaseUid.values.all { it in playersById }) {
            "Every Firebase UID binding must reference a Tricks player"
        }
        require(playerIdsByFirebaseUid.values.toSet() == playersById.keys) {
            "Every Tricks player must have exactly one Firebase UID binding"
        }
    }

    fun forFirebaseUid(firebaseUid: FirebaseUid): ServerTricksGameFacade {
        val playerId = playerIdsByFirebaseUid[firebaseUid]
            ?: throw UnknownTricksGamePlayerException(firebaseUid)
        val player = playersById.getValue(playerId)
        return ServerTricksGameFacade(
            TricksPlayerGameAdapter(
                player = player,
                gameFacade = gameFacade,
                gamePlayers = playersById.values.toList(),
            ),
        )
    }

    internal fun persistedPlayerBindings(): List<PersistedTricksPlayer> =
        players.map { player ->
            val firebaseUid = playerIdsByFirebaseUid.entries
                .first { (_, playerId) -> playerId == player.id }
                .key
            PersistedTricksPlayer(firebaseUid, player)
        }
}

class UnknownTricksGamePlayerException(firebaseUid: FirebaseUid) :
    Exception("User is not a player in this Tricks game: $firebaseUid")
