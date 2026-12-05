package cz.kotu.gamearena

import cz.kotu.game.contacts.ai.NoopContactsAiStart
import cz.kotu.game.contacts.model.ContactsBoardState
import cz.kotu.game.contacts.model.ContactsGameOverReason
import cz.kotu.game.contacts.model.ContactsGameState
import cz.kotu.game.tricks.model.TricksGamePhase
import cz.kotu.game.tricks.model.TricksGameRules
import cz.kotu.game.tricks.model.TricksNetworkAction
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.gamearena.model.GamePlayer
import cz.kotu.gamearena.model.RunningGameStatus
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class GamesManagerTest {

    private val players = listOf(
        ManagedContactsPlayer(ContactsBoardState.PlayerId("alice"), "uid-alice"),
        ManagedContactsPlayer(ContactsBoardState.PlayerId("bob"), "uid-bob"),
    )
    private val playerUids = players.map(ManagedContactsPlayer::firebaseUid)

    @Test
    fun createsAndFindsContactsGameByStringId() = runBlocking {
        val createdAt = Instant.parse("2026-08-14T18:30:00Z")
        val manager = GamesManager(
            idGenerator = { "game-1" },
            clock = { createdAt },
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )

        val game = manager.createContactsGameInternal(
            playerBindings = players,
            config = ContactsBoardState.ContactsGameConfig(
                blueCount = 12,
                yellowCount = 4,
                redCount = 2,
            ),
        )

        assertEquals("game-1", game.metadata.id)
        assertEquals(playerUids, game.metadata.playerUids)
        assertEquals(
            players.map(ManagedContactsPlayer::playerId),
            game.contactsGameFacade.gameState.value.players,
        )
        assertEquals(createdAt, game.metadata.createdAt)
        assertSame(game, manager.game("game-1"))
        assertEquals("contacts", manager.runningGames().single().type)
    }

    @Test
    fun createsAndFindsTricksGameWithServerOnlyFirebaseBindings() = runBlocking {
        val playerIds = ArrayDeque(listOf("tricks-player-alice", "tricks-player-bob"))
        val userDao = mockk<UserDao> {
            coEvery { findByFirebaseUid("uid-alice") } returns User(
                firebaseUid = "uid-alice",
                username = "Alice",
                usernameLower = "alice",
            )
            coEvery { findByFirebaseUid("uid-bob") } returns User(
                firebaseUid = "uid-bob",
                username = "Bob",
                usernameLower = "bob",
            )
        }
        val manager = GamesManager(
            idGenerator = { "tricks-game-1" },
            playerIdGenerator = { playerIds.removeFirst() },
            userDao = userDao,
            contactsAi = NoopContactsAiStart,
        )

        val game = manager.createTricksGame(
            players = listOf(GamePlayer("uid-alice"), GamePlayer("uid-bob")),
        )

        assertEquals("tricks", game.metadata.type)
        assertEquals(listOf("uid-alice", "uid-bob"), game.metadata.playerUids)
        assertEquals(
            mapOf(
                "uid-alice" to "tricks-player-alice",
                "uid-bob" to "tricks-player-bob",
            ),
            game.playerIdsByUid,
        )
        assertTrue(game.playerIdsByUid.values.none { it in game.metadata.playerUids })
        assertSame(game, manager.tricksGame(game.id))
        assertNull(manager.contactsGame(game.id))
        assertEquals("tricks", manager.runningGames().single().type)
        assertEquals(RunningGameStatus.Unknown, manager.runningGames().single().status)
    }

    @Test
    fun persistsAndRestoresTricksGameThroughManager() = runBlocking {
        val storedGames = mutableListOf<StoredGame>()
        val gameDao = mockk<GameDao> {
            coEvery { upsert(any()) } answers { storedGames.add(firstArg()) }
            coEvery { list() } answers { storedGames.toList() }
        }
        val originalManager = GamesManager(
            idGenerator = { "tricks-persisted" },
            clock = { Instant.parse("2026-03-15T12:00:00Z") },
            gameDao = gameDao,
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )
        val players = listOf(
            TricksPlayer(TricksPlayerId("player-alice"), "Alice"),
            TricksPlayer(TricksPlayerId("player-bob"), "Bob"),
        )

        val originalGame = originalManager.createTricksGameInternal(
            mapOf(
                "uid-alice" to players[0],
                "uid-bob" to players[1],
            ),
        )
        val restoredManager = GamesManager(
            gameDao = gameDao,
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )

        restoredManager.restorePersistedGames()

        val restoredGame = restoredManager.tricksGame("tricks-persisted")
        assertEquals(1, storedGames.size)
        assertEquals(originalGame.metadata, restoredGame?.metadata)
        assertEquals(originalGame.players, restoredGame?.players)
        assertEquals(
            originalGame.gameFacade.gameState.value,
            restoredGame?.gameFacade?.gameState?.value,
        )
        assertEquals(originalGame.playerIdsByUid, restoredGame?.playerIdsByUid)
    }

    @Test
    fun restoredTricksGameAcceptsAndPersistsTheNextLegalAction() = runBlocking {
        val players = listOf(
            TricksPlayer(TricksPlayerId("player-alice"), "Alice"),
            TricksPlayer(TricksPlayerId("player-bob"), "Bob"),
        )
        val initialState = TricksGameRules.initialGameState(
            players = players.map(TricksPlayer::id),
            deckShuffler = { deck -> deck },
            startingPlayerId = players.first().id,
            goals = players.associate { it.id to emptyList() },
        )
        val storedGames = mutableListOf(
            StoredGame(
                id = "tricks-restart",
                type = "tricks",
                playersJson = Json.encodeToString<List<PersistedTricksPlayer>>(
                    listOf(
                        PersistedTricksPlayer("uid-alice", players[0]),
                        PersistedTricksPlayer("uid-bob", players[1]),
                    ),
                ),
                createdAtMillis = Instant.parse("2026-03-15T12:00:00Z").toEpochMilliseconds(),
                stateJson = Json.encodeToString(initialState),
            ),
        )
        val gameDao = mockk<GameDao> {
            coEvery { list() } answers { storedGames.toList() }
            coEvery { upsert(any()) } answers {
                val updated = firstArg<StoredGame>()
                storedGames.removeAll { it.id == updated.id }
                storedGames.add(updated)
            }
        }
        val managerBeforeRestart = GamesManager(
            gameDao = gameDao,
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )

        managerBeforeRestart.restorePersistedGames()
        val gameBeforeRestart = requireNotNull(managerBeforeRestart.tricksGame("tricks-restart"))
        val firstPlayerId = (initialState.phase as TricksGamePhase.PlayerTurn).activePlayer
        val firstPlayerUid = if (firstPlayerId == players[0].id) "uid-alice" else "uid-bob"
        val firstCard = initialState.hands.getValue(firstPlayerId).first()
        assertTrue(
            gameBeforeRestart.forFirebaseUid(firstPlayerUid)
                .handleAction(TricksNetworkAction.PlayCard(firstCard))
                .isSuccess,
        )
        managerBeforeRestart.persistTricksGame(gameBeforeRestart)
        val persistedAfterAction = requireNotNull(storedGames.singleOrNull { it.id == "tricks-restart" })
        val stateBeforeRestart = gameBeforeRestart.gameFacade.gameState.value
        assertNotEquals(initialState, stateBeforeRestart)

        val managerAfterRestart = GamesManager(
            gameDao = gameDao,
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )
        managerAfterRestart.restorePersistedGames()

        val restoredGame = requireNotNull(managerAfterRestart.tricksGame("tricks-restart"))
        assertEquals(gameBeforeRestart.metadata, restoredGame.metadata)
        assertEquals(gameBeforeRestart.players, restoredGame.players)
        assertEquals(gameBeforeRestart.playerIdsByUid, restoredGame.playerIdsByUid)
        assertEquals(stateBeforeRestart, restoredGame.gameFacade.gameState.value)
        assertEquals(persistedAfterAction.stateJson, Json.encodeToString(restoredGame.gameFacade.gameState.value))

        val nextPlayerId = (stateBeforeRestart.phase as TricksGamePhase.PlayerTurn).activePlayer
        val nextPlayerUid = if (nextPlayerId == players[0].id) "uid-alice" else "uid-bob"
        val nextCard = TricksGameRules.legalPlays(stateBeforeRestart, nextPlayerId).first()
        assertTrue(
            restoredGame.forFirebaseUid(nextPlayerUid)
                .handleAction(TricksNetworkAction.PlayCard(nextCard))
                .isSuccess,
        )
        assertNotEquals(stateBeforeRestart, restoredGame.gameFacade.gameState.value)
    }

    @Test
    fun rejectsTricksGameWithTooFewPlayers() = runBlocking {
        val manager = GamesManager(
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )

        val error = assertFailsWith<IllegalArgumentException> {
            manager.createTricksGame(listOf(GamePlayer("uid-alice")))
        }

        assertEquals("Tricks requires between 2 and 4 players", error.message)
    }

    @Test
    fun notificationRecipientsAreResolvedFromTheContactsRoster() = runBlocking {
        val manager = GamesManager(
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )
        val game = manager.createContactsGameInternal(
            playerBindings = players,
            config = ContactsBoardState.ContactsGameConfig(),
        )

        assertEquals(
            listOf("uid-alice"),
            manager.notificationRecipientUids(
                game,
                ContactsGameState.GamePhase.StandardTurn(ContactsBoardState.PlayerId("alice")),
            ),
        )
        assertEquals(
            playerUids,
            manager.notificationRecipientUids(
                game,
                ContactsGameState.GamePhase.GameOver(ContactsGameOverReason.EmptyGame),
            ),
        )
    }

    @Test
    fun persistedPlayerBindingsRestoreByIdRatherThanRosterPosition() = runBlocking {
        val alice = ContactsBoardState.PlayerId("player-id-alice")
        val bob = ContactsBoardState.PlayerId("player-id-bob")
        val state = ContactsGameState.empty().copy(
            players = listOf(alice, bob),
        )
        val bindings = listOf(
            ManagedContactsPlayer(bob, "uid-bob"),
            ManagedContactsPlayer(alice, "uid-alice"),
        )
        val playersJson = Json.encodeToString(bindings)
        val record = StoredGame(
            id = "game-restore",
            type = "contacts",
            playersJson = playersJson,
            createdAtMillis = Instant.parse("2026-08-14T18:30:00Z").toEpochMilliseconds(),
            stateJson = Json.encodeToString(state),
        )
        val gameDao = mockk<GameDao> {
            coEvery { list() } returns listOf(record)
        }
        val manager = GamesManager(
            gameDao = gameDao,
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )

        manager.restorePersistedGames()

        val restored = requireNotNull(manager.contactsGame("game-restore"))
        assertEquals(bindings.toSet(), restored.playerBindings.toSet())
        assertEquals(state.players, restored.contactsGameFacade.gameState.value.players)
        assertEquals(listOf("uid-bob", "uid-alice"), restored.metadata.playerUids)
    }

    @Test
    fun createsIndependentGames() = runBlocking {
        val ids = ArrayDeque(listOf("game-1", "game-2"))
        val manager = GamesManager(
            idGenerator = { ids.removeFirst() },
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )

        val first = manager.createContactsGameInternal(
            playerBindings = players,
            config = ContactsBoardState.ContactsGameConfig(
                blueCount = 12,
                yellowCount = 4,
                redCount = 2,
            ),
        )
        val second = manager.createContactsGameInternal(
            playerBindings = players,
            config = ContactsBoardState.ContactsGameConfig(
                blueCount = 12,
                yellowCount = 4,
                redCount = 2,
            ),
        )

        assertNotSame(first, second)
        assertNotSame(first.contactsGameFacade, second.contactsGameFacade)
        assertSame(first, manager.game("game-1"))
        assertSame(second, manager.game("game-2"))
        assertNull(manager.game("missing"))
        assertEquals(2, manager.runningGames().size)
    }

    @Test
    fun contactsLookupDoesNotReturnOtherGameTypes() = runBlocking {
        val manager = GamesManager(
            idGenerator = { "gotfive-1" },
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )
        val otherGame = object : ManagedGame {
            override val metadata = GameMetadata(
                id = "gotfive-1",
                type = "gotfive",
                playerUids = playerUids,
                createdAt = Instant.parse("2026-08-14T18:30:00Z"),
            )
            override val status: Flow<RunningGameStatus>
                get() = flowOf(RunningGameStatus.Unknown)
        }

        manager.register(otherGame)

        assertNull(manager.contactsGame("gotfive-1"))
        assertEquals("gotfive", manager.runningGames().single().type)
    }

    @Test
    fun runningGamesFlowEmitsUpdatesOnGameCreation() = runBlocking {
        val manager = GamesManager(
            idGenerator = { "game-1" },
            userDao = mockk(),
            contactsAi = NoopContactsAiStart,
        )
        val emissions = mutableListOf<List<RunningGameInfo>>()
        val job = launch(Dispatchers.Unconfined) {
            manager.runningGames.collect { emissions.add(it) }
        }

        assertEquals(1, emissions.size) // Initial emission
        assertEquals(0, emissions[0].size)

        manager.createContactsGameInternal(
            playerBindings = players,
            config = ContactsBoardState.ContactsGameConfig(
                blueCount = 12,
                yellowCount = 4,
                redCount = 2,
            ),
        )

        assertEquals(2, emissions.size)
        assertEquals(1, emissions[1].size)
        assertEquals("game-1", emissions[1][0].id)
        job.cancel()
    }
}
