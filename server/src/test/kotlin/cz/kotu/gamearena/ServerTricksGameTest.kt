package cz.kotu.gamearena

import cz.kotu.game.tricks.model.Card
import cz.kotu.game.tricks.model.Rank
import cz.kotu.game.tricks.model.Suit
import cz.kotu.game.tricks.model.TricksGameFacadeImpl
import cz.kotu.game.tricks.model.TricksGamePhase
import cz.kotu.game.tricks.model.TricksGameState
import cz.kotu.game.tricks.model.TricksNetworkAction
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.gamearena.model.FirebaseUid
import cz.kotu.gamearena.tricks.ServerTricksGame
import cz.kotu.gamearena.tricks.UnknownTricksGamePlayerException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class ServerTricksGameTest {
    private val alice = TricksPlayer(TricksPlayerId("player-alice"), "Alice")
    private val bob = TricksPlayer(TricksPlayerId("player-bob"), "Bob")

    @Test
    fun firebaseUidBindingProducesGameLocalPlayerFacade() = runTest {
        val aliceCard = Card(Suit.Blue, Rank(1))
        val gameFacade = TricksGameFacadeImpl(
            TricksGameState(
                players = listOf(alice.id, bob.id),
                hands = mapOf(alice.id to listOf(aliceCard), bob.id to emptyList()),
                phase = TricksGamePhase.PlayerTurn(alice.id),
            ),
        )
        val game = ServerTricksGame(
            metadata = tricksMetadata,
            gameFacade = gameFacade,
            players = listOf(alice, bob),
            playerIdsByFirebaseUid = mapOf(
                FirebaseUid("uid-alice") to alice.id,
                FirebaseUid("uid-bob") to bob.id,
            ),
        )

        val playerFacade = game.forFirebaseUid(FirebaseUid("uid-alice"))
        playerFacade.handleAction(
            TricksNetworkAction.PlayCard(aliceCard),
        )

        assertEquals(emptyList(), gameFacade.gameState.value.hands.getValue(alice.id))
    }

    @Test
    fun firebaseUidNotBoundToGameCannotGetPlayerFacade() {
        val gameFacade = TricksGameFacadeImpl(
            TricksGameState(
                players = listOf(alice.id, bob.id),
                hands = mapOf(alice.id to emptyList(), bob.id to emptyList()),
                phase = TricksGamePhase.PlayerTurn(alice.id),
            ),
        )
        val game = ServerTricksGame(
            metadata = tricksMetadata,
            gameFacade = gameFacade,
            players = listOf(alice, bob),
            playerIdsByFirebaseUid = mapOf(
                FirebaseUid("uid-alice") to alice.id,
                FirebaseUid("uid-bob") to bob.id,
            ),
        )

        assertFailsWith<UnknownTricksGamePlayerException> {
            game.forFirebaseUid(FirebaseUid("uid-outsider"))
        }
    }

    private val tricksMetadata = GameMetadata(
        id = "tricks-1",
        type = "tricks",
        playerUids = listOf(FirebaseUid("uid-alice"), FirebaseUid("uid-bob")),
        createdAt = Instant.parse("2026-12-05T00:00:00Z"),
    )
}
