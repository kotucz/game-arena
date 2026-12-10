package cz.kotu.gamearena

import cz.kotu.game.contacts.model.ContactsGameDetails
import cz.kotu.game.contacts.model.ContactsGameState
import cz.kotu.game.tricks.model.NetworkTricksGameFacade
import cz.kotu.game.tricks.model.TricksGamePhase
import cz.kotu.game.tricks.model.TricksGameState
import cz.kotu.game.tricks.model.TricksNetworkAction
import cz.kotu.game.tricks.model.TricksPlayer
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.game.tricks.model.TricksPlayerViewState
import cz.kotu.gamearena.model.FirebaseUid
import cz.kotu.gamearena.model.RunningGame
import cz.kotu.gamearena.model.RunningGameStatus
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.sse.sse
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class ApplicationTest {

    private suspend fun ensureTestUser(
        database: AppDatabase,
        username: String = "test-user",
        firebaseUid: String = "uid-$username",
    ) {
        if (database.userDao().findByFirebaseUid(FirebaseUid(firebaseUid)) == null) {
            database.userDao().insert(
                User(
                    firebaseUid = FirebaseUid(firebaseUid),
                    username = username,
                    usernameLower = username.lowercase(),
                    email = "$username@example.com",
                ),
            )
        }
    }

    private suspend fun ApplicationTestBuilder.createAuthenticatedClient(
        component: ServerBindings,
        username: String = "test-user",
        firebaseUid: String = "uid-$username",
    ): HttpClient {
        ensureTestUser(component.database, username, firebaseUid)
        val token = "test-token-$firebaseUid"
        return createClient {
            install(SSE)
            install(ContentNegotiation) {
                json(Json { classDiscriminator = "type" })
            }
            defaultRequest {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        }
    }

    @Test
    fun healthCheck() = testApplication {
        val component = TestServerComponent::class.create()
        application {
            module(component)
        }
        val response = client.get("/health")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("OK", response.bodyAsText())
    }

    @Test
    @Suppress("BlockingMethodInNonBlockingContext")
    fun servesPlayerAvatarFromConfiguredDirectory() = testApplication {
        val mediaDirectory = Files.createTempDirectory("gamearena-media-").toFile()
        val playersDirectory = File(mediaDirectory, "players").apply { mkdirs() }
        val avatarFile = File(playersDirectory, "alice.png")
        val avatarBytes = byteArrayOf(0x01, 0x02, 0x03)
        avatarFile.writeBytes(avatarBytes)
        try {
            val component = TestServerComponent::class.create(
                TestFakes(
                    serverConfig = ServerConfig(
                        port = 8080,
                        webRoot = File("."),
                        databaseFile = File("data/test-gamearena.db"),
                        adminUsername = "admin",
                        adminPassword = "test-secret",
                        firebaseConfigFile = File("."),
                        mediaRoot = mediaDirectory,
                    ),
                ),
            )
            application { module(component) }

            val response = client.get("/media/players/alice.png")

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(ContentType.Image.PNG, response.contentType())
            assertEquals(true, response.headers[HttpHeaders.CacheControl]?.contains("max-age=3600"))
            assertTrue(response.body<ByteArray>().contentEquals(avatarBytes))
        } finally {
            Files.deleteIfExists(avatarFile.toPath())
            Files.deleteIfExists(playersDirectory.toPath())
            Files.deleteIfExists(mediaDirectory.toPath())
        }
    }

    @Test
    fun authenticatedUserCanGetProfile() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }

        val authClient = createAuthenticatedClient(component, "test-user")
        val response = authClient.get("/api/me")

        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.bodyAsText()
        assertTrue(body.contains("\"uid\":\"uid-test-user\""))
        assertTrue(body.contains("\"username\":\"test-user\""))
    }

    @Test
    fun availablePlayersIncludeProfilePictureUrl() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }

        val authClient = createAuthenticatedClient(component)
        val pictureUrl = "https://example.com/avatar.png"
        component.database.userDao().insert(
            User(
                firebaseUid = FirebaseUid("uid-avatar-user"),
                username = "avatar-user",
                usernameLower = "avatar-user",
                pictureUrl = pictureUrl,
            ),
        )

        val response = authClient.get("/api/players")

        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.bodyAsText()
        assertTrue(body.contains("\"uid\":\"uid-avatar-user\""))
        assertTrue(body.contains("\"username\":\"avatar-user\""))
        assertTrue(body.contains("\"pictureUrl\":\"$pictureUrl\""))
    }

    @Test
    fun authenticatedRequestsRefreshProfilePictureForBothEndpoints() = testApplication {
        val firebaseUid = "uid-test-user"
        val pictureUrl = "https://example.com/new-avatar.png"
        val tokenVerifier = FakeTokenVerifier().apply {
            setClaims(
                "test-token-$firebaseUid",
                FirebaseUserClaims(
                    uid = FirebaseUid(firebaseUid),
                    email = "test-user@example.com",
                    name = "test-user",
                    picture = pictureUrl,
                ),
            )
        }
        val component = TestServerComponent::class.create(TestFakes(tokenVerifier = tokenVerifier))
        application { module(component) }
        component.database.userDao().insert(
            User(
                firebaseUid = FirebaseUid(firebaseUid),
                username = "test-user",
                usernameLower = "test-user",
                pictureUrl = "https://example.com/old-avatar.png",
            ),
        )
        val authClient = createAuthenticatedClient(component)

        val profileResponse = authClient.get("/api/me")
        assertEquals(HttpStatusCode.OK, profileResponse.status)
        assertTrue(profileResponse.bodyAsText().contains("\"pictureUrl\":\"$pictureUrl\""))

        val playersResponse = authClient.get("/api/players")
        assertEquals(HttpStatusCode.OK, playersResponse.status)
        assertTrue(playersResponse.bodyAsText().contains("\"pictureUrl\":\"$pictureUrl\""))
        assertEquals(pictureUrl, component.database.userDao().findByFirebaseUid(FirebaseUid(firebaseUid))?.pictureUrl)
    }

    @Test
    fun listingGamesRequiresAuthentication() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }

        val response = client.get("/api/games")

        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun createsContactsGameForAuthenticatedUser() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }

        val authClient = createAuthenticatedClient(component, "test-user")
        ensureTestUser(component.database, "alice")
        ensureTestUser(component.database, "bob")
        val alicePictureUrl = "https://example.com/alice.png"
        component.database.userDao().updatePictureUrl(FirebaseUid("uid-alice"), alicePictureUrl)

        val response = authClient.post("/api/games") {
            contentType(ContentType.Application.Json)
            setBody(
                """{"type":"contacts","players":[{"uid":"uid-alice"},{"uid":"uid-bob"}],"config":"{}"}""",
            )
        }

        assertEquals(HttpStatusCode.Created, response.status)
        assertEquals(ContentType.Application.Json, response.contentType())
        val createdGame = Json.decodeFromString<RunningGame>(response.bodyAsText())
        assertEquals("contacts", createdGame.type)
        val createdTurnPlayerId =
            (createdGame.status as RunningGameStatus.ContactsPlayerTurn).playerId.value
        assertEquals(
            "uid-alice",
            requireNotNull(createdGame.players.single { it.playerId == createdTurnPlayerId }.uid).value,
        )
        assertTrue(
            response.bodyAsText().contains(
                "\"uid\":\"uid-alice\",\"username\":\"alice\",\"pictureUrl\":\"$alicePictureUrl\"",
            ),
        )
        val storedGame = component.database.gameDao().list().single()
        val storedBindings = Json.parseToJsonElement(storedGame.playersJson).jsonArray
        assertEquals(
            listOf("uid-alice", "uid-bob"),
            storedBindings.map { it.jsonObject.getValue("firebaseUid").jsonPrimitive.content },
        )
        val storedState = Json.decodeFromString<ContactsGameState>(storedGame.stateJson)
        assertEquals(
            storedState.players.map { it.value }.toSet(),
            storedBindings.map { it.jsonObject.getValue("playerId").jsonPrimitive.content }.toSet(),
        )
        assertFalse(storedState.players.any { it.value == "alice" || it.value == "bob" })
        assertFalse(storedGame.stateJson.contains("uid-alice"))
        assertFalse(storedGame.stateJson.contains("uid-bob"))

        val response2 = authClient.get("/api/games")

        assertEquals(HttpStatusCode.OK, response2.status)
        val body = response2.bodyAsText()
        assertTrue(body.startsWith("["))
        assertTrue(body.contains("\"id\":"))
        assertTrue(body.contains("\"type\":\"contacts\""))
        assertTrue(
            body.contains("\"uid\":\"uid-alice\",\"username\":\"alice\",\"pictureUrl\":\"$alicePictureUrl\""),
        )
        assertTrue(body.contains("\"uid\":\"uid-bob\",\"username\":\"bob\""))
        assertTrue(body.contains("\"createdAt\":"))
        val runningGame = Json.decodeFromString<List<RunningGame>>(body).single()
        storedBindings.forEach { binding ->
            val uid = binding.jsonObject.getValue("firebaseUid").jsonPrimitive.content
            val playerId = binding.jsonObject.getValue("playerId").jsonPrimitive.content
            assertEquals(
                playerId,
                requireNotNull(runningGame.players.single { it.uid == FirebaseUid(uid) }.playerId),
            )
        }

        val gameId = body.substringAfter("\"id\":\"").substringBefore('"')
        val detailsResponse = authClient.get("/api/games/$gameId/contacts")
        assertEquals(HttpStatusCode.OK, detailsResponse.status)
        val detailsBody = detailsResponse.bodyAsText()
        assertTrue(detailsBody.contains("\"gameId\":\"$gameId\""))
        val details = Json.decodeFromString<ContactsGameDetails>(detailsBody)
        assertEquals(gameId, details.gameId)
        assertEquals(listOf("alice", "bob"), details.players.map { it.username })
        assertEquals(storedState.players.toSet(), details.players.map { it.playerId }.toSet())
        assertEquals(
            storedBindings.associate {
                it.jsonObject.getValue("firebaseUid").jsonPrimitive.content to
                        it.jsonObject.getValue("playerId").jsonPrimitive.content
            },
            details.players.associate { it.uid.value to it.playerId.value },
        )
    }

    @Test
    fun creatingUnsupportedGameTypeReturnsBadRequest() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }

        val authClient = createAuthenticatedClient(component, "test-user")

        val response = authClient.post("/api/games") {
            contentType(ContentType.Application.Json)
            setBody("{\"type\":\"future-game\",\"players\":[\"alice\"]}")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun createsTricksGameAndServesOnlyMemberViewAndTypedActions() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }
        ensureTestUser(component.database, "alice")
        ensureTestUser(component.database, "bob")
        ensureTestUser(component.database, "outsider")
        val aliceClient = createAuthenticatedClient(component, "alice")
        val bobClient = createAuthenticatedClient(component, "bob")
        val outsiderClient = createAuthenticatedClient(component, "outsider")

        val createResponse = aliceClient.post("/api/games") {
            contentType(ContentType.Application.Json)
            setBody(
                """{"type":"tricks","players":[{"uid":"uid-alice"},{"uid":"uid-bob"}],"config":"{}"}""",
            )
        }

        assertEquals(HttpStatusCode.Created, createResponse.status)
        val createdGame = Json.decodeFromString<RunningGame>(createResponse.bodyAsText())
        assertEquals("tricks", createdGame.type)
        val storedGame = component.database.gameDao().findById(createdGame.id)
        assertEquals("tricks", storedGame?.type)

        val aliceDetailsResponse = aliceClient.get("/api/games/${createdGame.id}")
        val bobDetailsResponse = bobClient.get("/api/games/${createdGame.id}")
        assertEquals(HttpStatusCode.OK, aliceDetailsResponse.status)
        assertEquals(HttpStatusCode.OK, bobDetailsResponse.status)
        assertEquals("tricks", Json.decodeFromString<RunningGame>(aliceDetailsResponse.bodyAsText()).type)
        assertEquals("tricks", Json.decodeFromString<RunningGame>(bobDetailsResponse.bodyAsText()).type)

        coroutineScope {
            val aliceInitial = CompletableDeferred<TricksPlayerViewState>()
            val aliceUpdated = CompletableDeferred<TricksPlayerViewState>()
            val bobInitial = CompletableDeferred<TricksPlayerViewState>()
            val bobUpdated = CompletableDeferred<TricksPlayerViewState>()

            fun startPlayerStream(
                client: HttpClient,
                initial: CompletableDeferred<TricksPlayerViewState>,
                updated: CompletableDeferred<TricksPlayerViewState>,
            ) = async {
                client.sse("/api/games/${createdGame.id}/events") {
                    incoming.collect { event ->
                        val data = event.data ?: return@collect
                        val state = Json.decodeFromString<TricksPlayerViewState>(data)
                        if (!initial.isCompleted) {
                            initial.complete(state)
                        } else if (state != initial.await()) {
                            updated.complete(state)
                        }
                    }
                }
            }

            val aliceStream = startPlayerStream(aliceClient, aliceInitial, aliceUpdated)
            val bobStream = startPlayerStream(bobClient, bobInitial, bobUpdated)
            try {
                val aliceView = withTimeout(10.seconds) { aliceInitial.await() }
                val bobView = withTimeout(10.seconds) { bobInitial.await() }
                assertEquals("alice", aliceView.myPlayer.displayName)
                assertEquals("bob", bobView.myPlayer.displayName)
                assertTrue(aliceView.opponents.all { it.player.displayName != aliceView.myPlayer.displayName })

                val forbiddenResponse = outsiderClient.get("/api/games/${createdGame.id}")
                assertEquals(HttpStatusCode.Forbidden, forbiddenResponse.status)

                val activePlayerView = listOf(aliceView, bobView).first { view ->
                    (view.phase as TricksGamePhase.GoalSelection).activePlayer == view.myPlayer.id
                }
                val actionClient = if (activePlayerView.myPlayer.id == aliceView.myPlayer.id) aliceClient else bobClient
                val action = TricksNetworkAction.ChooseGoal(activePlayerView.availableGoals.first())
                val forbiddenActionResponse = outsiderClient.post("/api/games/${createdGame.id}/actions") {
                    contentType(ContentType.Application.Json)
                    setBody("{}")
                }
                assertEquals(HttpStatusCode.Forbidden, forbiddenActionResponse.status)

                val actionResponse = actionClient.post("/api/games/${createdGame.id}/actions") {
                    contentType(ContentType.Application.Json)
                    setBody(Json.encodeToString(TricksNetworkAction.serializer(), action))
                }

                assertEquals(HttpStatusCode.Accepted, actionResponse.status)
                val persistedStateAfterAction = requireNotNull(
                    component.database.gameDao().findById(createdGame.id),
                ).stateJson
                assertTrue(persistedStateAfterAction != storedGame?.stateJson)

                val aliceViewAfterAction = withTimeout(10.seconds) { aliceUpdated.await() }
                val bobViewAfterAction = withTimeout(10.seconds) { bobUpdated.await() }
                assertNotEquals(aliceView, aliceViewAfterAction)
                assertNotEquals(bobView, bobViewAfterAction)
                assertEquals("alice", aliceViewAfterAction.myPlayer.displayName)
                assertEquals("bob", bobViewAfterAction.myPlayer.displayName)
                assertTrue(
                    aliceViewAfterAction.opponents.all {
                        it.player.displayName != aliceViewAfterAction.myPlayer.displayName
                    },
                )
                assertTrue(
                    bobViewAfterAction.opponents.all {
                        it.player.displayName != bobViewAfterAction.myPlayer.displayName
                    },
                )
            } finally {
                aliceStream.cancelAndJoin()
                bobStream.cancelAndJoin()
            }
        }
    }

    @Test
    fun playsCompleteTricksGameThroughAuthenticatedRoutes() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }
        ensureTestUser(component.database, "alice")
        ensureTestUser(component.database, "bob")
        val aliceClient = createAuthenticatedClient(component, "alice")
        val bobClient = createAuthenticatedClient(component, "bob")

        val createResponse = aliceClient.post("/api/games") {
            contentType(ContentType.Application.Json)
            setBody(
                """{"type":"tricks","players":[{"uid":"uid-alice"},{"uid":"uid-bob"}],"config":"{\"maxRank\":1,\"includeTrumpSuit\":false}"}""",
            )
        }
        assertEquals(HttpStatusCode.Created, createResponse.status, createResponse.bodyAsText())
        val runningGame = Json.decodeFromString<RunningGame>(createResponse.bodyAsText())
        val gameId = runningGame.id
        val facadesByUid = runningGame.players.associate { player ->
            val uid = requireNotNull(player.uid)
            val playerId = requireNotNull(player.playerId)
            val actionClient = when (uid.value) {
                "uid-alice" -> aliceClient
                "uid-bob" -> bobClient
                else -> error("Unexpected player UID in game roster: $uid")
            }
            uid to NetworkTricksGameFacade(
                player = TricksPlayer(TricksPlayerId(playerId), player.username),
                httpClient = actionClient,
                gameId = gameId,
            )
        }
        var aliceView = facadesByUid.getValue(FirebaseUid("uid-alice")).viewState.first()
        var bobView = facadesByUid.getValue(FirebaseUid("uid-bob")).viewState.first()
        var resolvedTricks = maxOf(aliceView.completedTricks.size, bobView.completedTricks.size)
        var goalSelections = 0
        var cardPlays = 0
        var actionCount = 0
        var persistedStateJson = requireNotNull(component.database.gameDao().findById(gameId)).stateJson

        while (aliceView.phase !is TricksGamePhase.GameOver) {
            assertEquals(aliceView.phase, bobView.phase)
            resolvedTricks = maxOf(
                resolvedTricks,
                aliceView.completedTricks.size,
                bobView.completedTricks.size,
            )

            check(actionCount < 12) { "Small configured game exceeded the expected action count" }
            val actionPlayerId = when (val phase = aliceView.phase) {
                is TricksGamePhase.GoalSelection -> phase.activePlayer
                is TricksGamePhase.PlayerTurn -> phase.activePlayer
                is TricksGamePhase.GameOver -> error("Game is already over")
            }
            val (activeView, activeFacade) = when (actionPlayerId) {
                aliceView.myPlayer.id -> aliceView to facadesByUid.getValue(FirebaseUid("uid-alice"))
                bobView.myPlayer.id -> bobView to facadesByUid.getValue(FirebaseUid("uid-bob"))
                else -> error("Active player has no client facade: ${actionPlayerId.value}")
            }
            val actionResult = when (activeView.phase) {
                is TricksGamePhase.GoalSelection -> {
                    goalSelections++
                    activeFacade.chooseGoal(activeView.availableGoals.first())
                }

                is TricksGamePhase.PlayerTurn -> {
                    cardPlays++
                    activeFacade.playCard(activeView.legalPlays.first())
                }

                is TricksGamePhase.GameOver -> error("Game is already over")
            }
            assertTrue(actionResult.isSuccess, actionResult.exceptionOrNull()?.message)
            actionCount++

            val stored = requireNotNull(component.database.gameDao().findById(gameId))
            assertNotEquals(persistedStateJson, stored.stateJson)
            persistedStateJson = stored.stateJson
            aliceView = facadesByUid.getValue(FirebaseUid("uid-alice")).viewState.first()
            bobView = facadesByUid.getValue(FirebaseUid("uid-bob")).viewState.first()
        }

        assertTrue(actionCount > 0)
        assertTrue(goalSelections > 0)
        assertTrue(cardPlays > 0)
        assertTrue(resolvedTricks > 0, "The game should resolve at least one trick")
        assertTrue(bobView.phase is TricksGamePhase.GameOver)
        assertEquals(0, aliceView.myHand.size)
        assertEquals(0, bobView.myHand.size)
        assertEquals(0, aliceView.opponents.single().cardCount)
        assertEquals(0, bobView.opponents.single().cardCount)
        assertTrue(aliceView.opponents.all { it.player.id != aliceView.myPlayer.id })
        assertTrue(bobView.opponents.all { it.player.id != bobView.myPlayer.id })
        val persistedFinalState = Json.decodeFromString<TricksGameState>(persistedStateJson)
        assertTrue(persistedFinalState.phase is TricksGamePhase.GameOver)
        assertTrue(persistedFinalState.hands.values.all { it.isEmpty() })
    }

    @Test
    fun gameSpecificActionRouteReturnsNotFoundForUnknownGame() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }

        val authClient = createAuthenticatedClient(component, "test-user")

        val response = authClient.post("/api/games/missing/contacts/actions") {
            contentType(ContentType.Application.Json)
            setBody("{}")
        }

        assertEquals(HttpStatusCode.NotFound, response.status)
        assertEquals("Game not found", response.bodyAsText())
    }

    @Test
    fun gameMetadataAndTricksRoutesReturnNotFoundForUnknownGame() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }

        val authClient = createAuthenticatedClient(component, "test-user")
        val metadataResponse = authClient.get("/api/games/missing")
        val eventsResponse = authClient.get("/api/games/missing/events")
        val viewResponse = authClient.get("/api/games/missing/view")
        val actionsResponse = authClient.post("/api/games/missing/actions") {
            contentType(ContentType.Application.Json)
            setBody("{}")
        }

        assertEquals(HttpStatusCode.NotFound, metadataResponse.status)
        assertEquals(HttpStatusCode.NotFound, eventsResponse.status)
        assertEquals(HttpStatusCode.NotFound, viewResponse.status)
        assertEquals(HttpStatusCode.NotFound, actionsResponse.status)
    }

    @Test
    fun gameSpecificSseRoutesReturnNotFoundForUnknownGame() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }

        val authClient = createAuthenticatedClient(component, "test-user")

        val detailsResponse = authClient.get("/api/games/missing/contacts")
        assertEquals(HttpStatusCode.NotFound, detailsResponse.status)
        assertEquals("Game not found", detailsResponse.bodyAsText())

        val eventsResponse = authClient.get("/api/games/missing/contacts/events")
        assertEquals(HttpStatusCode.NotFound, eventsResponse.status)
        assertEquals("Game not found", eventsResponse.bodyAsText())

        val logsResponse = authClient.get("/api/games/missing/logs")
        assertEquals(HttpStatusCode.NotFound, logsResponse.status)
        assertEquals("Game not found", logsResponse.bodyAsText())
    }

    @Test
    fun unauthenticatedGameSubroutesReturnUnauthorizedEvenWhenGameIsMissing() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }

        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/games/missing").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/games/missing/contacts").status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/games/missing/actions").status)
    }

    @Test
    fun gameSubroutesAreIsolatedByResolvedGameType() = testApplication {
        val component = TestServerComponent::class.create()
        application { module(component) }
        ensureTestUser(component.database, "alice")
        ensureTestUser(component.database, "bob")
        val aliceClient = createAuthenticatedClient(component, "alice")

        val contactsResponse = aliceClient.post("/api/games") {
            contentType(ContentType.Application.Json)
            setBody("""{"type":"contacts","players":[{"uid":"uid-alice"},{"uid":"uid-bob"}],"config":"{}"}""")
        }
        assertEquals(HttpStatusCode.Created, contactsResponse.status)
        val contactsId = Json.decodeFromString<RunningGame>(contactsResponse.bodyAsText()).id

        val tricksResponse = aliceClient.post("/api/games") {
            contentType(ContentType.Application.Json)
            setBody("""{"type":"tricks","players":[{"uid":"uid-alice"},{"uid":"uid-bob"}],"config":"{}"}""")
        }
        assertEquals(HttpStatusCode.Created, tricksResponse.status)
        val tricksId = Json.decodeFromString<RunningGame>(tricksResponse.bodyAsText()).id

        val contactsMetadataResponse = aliceClient.get("/api/games/$contactsId")
        val tricksMetadataResponse = aliceClient.get("/api/games/$tricksId")
        assertEquals(HttpStatusCode.OK, contactsMetadataResponse.status)
        assertEquals(HttpStatusCode.OK, tricksMetadataResponse.status)
        assertEquals("contacts", Json.decodeFromString<RunningGame>(contactsMetadataResponse.bodyAsText()).type)
        assertEquals("tricks", Json.decodeFromString<RunningGame>(tricksMetadataResponse.bodyAsText()).type)
        val contactsDetailsResponse = aliceClient.get("/api/games/$contactsId/contacts")
        assertEquals(HttpStatusCode.OK, contactsDetailsResponse.status)
        assertEquals(
            contactsId,
            Json.decodeFromString<ContactsGameDetails>(contactsDetailsResponse.bodyAsText()).gameId,
        )
        assertEquals(HttpStatusCode.NotFound, aliceClient.get("/api/games/$contactsId/events").status)
        assertEquals(
            HttpStatusCode.NotFound,
            aliceClient.post("/api/games/$contactsId/actions") {
                contentType(ContentType.Application.Json)
                setBody("{}")
            }.status,
        )

        assertEquals(HttpStatusCode.NotFound, aliceClient.get("/api/games/$tricksId/contacts").status)
        assertEquals(HttpStatusCode.NotFound, aliceClient.get("/api/games/$tricksId/view").status)
        assertEquals(HttpStatusCode.NotFound, aliceClient.get("/api/games/$tricksId/logs").status)
    }
}
