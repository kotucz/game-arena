package cz.kotu.gamearena

import cz.kotu.game.tricks.model.TricksGameFacadeImpl
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.gamearena.model.FirebaseUid
import cz.kotu.gamearena.tricks.ServerTricksGame
import cz.kotu.gamearena.tricks.TricksGamePersistence
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class TricksGamePersistenceTest {
    @Test
    fun storedGameRoundTripRestoresStateRosterAndFirebaseBindings() {
        val players = listOf(
            TricksPlayer(TricksPlayerId("player-alice"), "Alice"),
            TricksPlayer(TricksPlayerId("player-bob"), "Bob"),
        )
        val game = ServerTricksGame(
            metadata = GameMetadata(
                id = "tricks-game",
                type = "tricks",
                playerUids = listOf(FirebaseUid("uid-alice"), FirebaseUid("uid-bob")),
                createdAt = Instant.parse("2026-03-15T12:00:00Z"),
            ),
            gameFacade = TricksGameFacadeImpl(players.map(TricksPlayer::id)),
            players = players,
            playerIdsByFirebaseUid = mapOf(
                FirebaseUid("uid-alice") to players[0].id,
                FirebaseUid("uid-bob") to players[1].id,
            ),
        )
        val persistence = TricksGamePersistence(
            json = Json,
            clock = { Instant.parse("2026-03-15T12:05:00Z") },
        )

        val stored = persistence.toStoredGame(game)
        val restored = persistence.restore(stored)

        assertEquals("tricks", stored.type)
        assertEquals(Instant.parse("2026-03-15T12:05:00Z").toEpochMilliseconds(), stored.updatedAtMillis)
        assertEquals(game.metadata, restored.metadata)
        assertEquals(game.players, restored.players)
        assertEquals(game.gameFacade.gameState.value, restored.gameFacade.gameState.value)
        assertEquals(game.playerIdsByUid, restored.playerIdsByUid)
    }
}
