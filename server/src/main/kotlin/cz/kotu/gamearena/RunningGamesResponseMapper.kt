package cz.kotu.gamearena

import cz.kotu.game.contacts.model.ContactsGameDetails
import cz.kotu.game.contacts.model.ContactsGamePlayer
import cz.kotu.gamearena.contacts.ContactsGame
import cz.kotu.gamearena.contacts.ManagedContactsPlayer
import cz.kotu.gamearena.model.FirebaseUid
import cz.kotu.gamearena.model.RunningGame
import cz.kotu.gamearena.model.RunningGamePlayer
import cz.kotu.gamearena.model.RunningGameStatus

class RunningGamesResponseMapper(
    private val userDao: UserDao,
) {
    suspend fun toResponse(game: RunningGameInfo): RunningGame =
        toResponses(listOf(game)).single()

    suspend fun toResponse(
        metadata: GameMetadata,
        status: RunningGameStatus,
        playerIdsByUid: Map<FirebaseUid, String> = emptyMap(),
    ): RunningGame = toResponse(metadata.toRunningGameInfo(status, playerIdsByUid))

    suspend fun toContactsGameDetails(game: ContactsGame): ContactsGameDetails {
        val players = game.playerBindings
        val playerUids = players.map(ManagedContactsPlayer::firebaseUid)
        val usersByUid = usersByUid(playerUids)
        return ContactsGameDetails(
            gameId = game.metadata.id,
            players = players.map { player ->
                val user = usersByUid[player.firebaseUid]
                ContactsGamePlayer(
                    playerId = player.playerId,
                    uid = player.firebaseUid,
                    username = user?.username ?: "Unknown player",
                    pictureUrl = user?.pictureUrl,
                    isAi = player.isAi,
                )
            },
        )
    }

    suspend fun toResponses(games: List<RunningGameInfo>): List<RunningGame> {
        val usersByUid = usersByUid(games.flatMap(RunningGameInfo::playerUids))
        return games.map { game ->
            RunningGame(
                id = game.id,
                type = game.type,
                players = game.playerUids.map { uid ->
                    val user = usersByUid[uid]
                    RunningGamePlayer(
                        playerId = game.playerIdsByUid[uid],
                        uid = uid,
                        username = user?.username ?: uid.value,
                        pictureUrl = user?.pictureUrl,
                    )
                },
                createdAt = game.createdAt,
                status = game.status,
            )
        }
    }

    private suspend fun usersByUid(playerUids: List<FirebaseUid>): Map<FirebaseUid, User> {
        val distinctUids = playerUids.distinct()
        if (distinctUids.isEmpty()) return emptyMap()
        return userDao.findByFirebaseUids(distinctUids).associateBy { it.firebaseUid }
    }

    private fun GameMetadata.toRunningGameInfo(
        status: RunningGameStatus,
        playerIdsByUid: Map<FirebaseUid, String>,
    ) = RunningGameInfo(
        id = id,
        type = type,
        playerUids = playerUids,
        playerIdsByUid = playerIdsByUid,
        createdAt = createdAt,
        status = status,
    )
}
