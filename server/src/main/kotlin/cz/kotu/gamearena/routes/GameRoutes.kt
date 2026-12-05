package cz.kotu.gamearena.routes

import cz.kotu.game.contacts.model.ContactsBoardState
import cz.kotu.game.tricks.model.TricksGameConfig
import cz.kotu.gamearena.GamesManager
import cz.kotu.gamearena.ManagedGame
import cz.kotu.gamearena.RunningGamesResponseMapper
import cz.kotu.gamearena.UnknownPlayerException
import cz.kotu.gamearena.UserPrincipal
import cz.kotu.gamearena.model.CreateGameRequest
import cz.kotu.gamearena.model.GameTypes
import cz.kotu.gamearena.model.RunningGame
import io.github.aakira.napier.Napier
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.PathSegmentParameterRouteSelector
import io.ktor.server.routing.Route
import io.ktor.server.routing.RouteSelector
import io.ktor.server.routing.RouteSelectorEvaluation
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.RoutingResolveContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.sse.heartbeat
import io.ktor.server.sse.sse
import io.ktor.sse.ServerSentEvent
import io.ktor.util.AttributeKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

private data class ResolvedGameLookup(val game: ManagedGame?)

private val ResolvedGameLookupAttributeKey = AttributeKey<ResolvedGameLookup>("ResolvedGameLookup")

internal val ApplicationCall.resolvedManagedGame: ManagedGame?
    get() = attributes.getOrNull(ResolvedGameLookupAttributeKey)?.game

fun Route.gameRoutes(
    gamesManager: GamesManager,
    runningGamesResponseMapper: RunningGamesResponseMapper,
) {
    authenticate("auth-firebase") {
        route("/api/games") {
            get {
                call.respond(runningGamesResponseMapper.toResponses(gamesManager.runningGames()))
            }

            sse("/events") {
                heartbeat {
                    period = 15.seconds
                    event = ServerSentEvent(comments = "heartbeat")
                }

                try {
                    gamesManager.runningGames.collect { games ->
                        send(
                            ServerSentEvent(
                                Json.encodeToString(
                                    ListSerializer(RunningGame.serializer()),
                                    runningGamesResponseMapper.toResponses(games),
                                ),
                            ),
                        )
                    }
                } catch (e: CancellationException) {
                    // SSE client disconnected — normal behavior, don't log as error
                } catch (e: Exception) {
                    Napier.e("Unexpected exception in /api/games/events SSE stream", e)
                    throw e
                }
            }

            post {
                val request = call.receive<CreateGameRequest>()
                if (request.players.isEmpty()) {
                    call.respond(HttpStatusCode.BadRequest, "At least one player is required")
                    return@post
                }
                val game = try {
                    when (request.type) {
                        GameTypes.CONTACTS -> {
                            val config = Json.decodeFromString(
                                ContactsBoardState.ContactsGameConfig.serializer(),
                                request.config,
                            )
                            val contactsGame = gamesManager.createContactsGame(request.players, config)
                            runningGamesResponseMapper.toResponse(
                                contactsGame.metadata,
                                contactsGame.status.first(),
                                contactsGame.playerIdsByUid,
                            )
                        }

                        GameTypes.TRICKS -> {
                            val config = Json.decodeFromString(TricksGameConfig.serializer(), request.config)
                            val tricksGame = gamesManager.createTricksGame(request.players, config)
                            runningGamesResponseMapper.toResponse(
                                tricksGame.metadata,
                                tricksGame.status.first(),
                                tricksGame.playerIdsByUid,
                            )
                        }

                        else -> {
                            call.respond(HttpStatusCode.BadRequest, "Unsupported game type")
                            return@post
                        }
                    }
                } catch (_: SerializationException) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid game configuration")
                    return@post
                } catch (e: UnknownPlayerException) {
                    call.respond(HttpStatusCode.BadRequest, e.message ?: "Unknown player")
                    return@post
                } catch (e: IllegalArgumentException) {
                    call.respond(HttpStatusCode.BadRequest, e.message ?: "Invalid game request")
                    return@post
                }
                call.respond(HttpStatusCode.Created, game)
            }

            resolveGameById(gamesManager) {
                get {
                    val game = call.resolvedManagedGame
                    if (game == null) {
                        call.respond(HttpStatusCode.NotFound, "Game not found")
                    } else if (call.principal<UserPrincipal>()?.firebaseUid !in game.metadata.playerUids) {
                        call.respond(HttpStatusCode.Forbidden, "User is not a player in this game")
                    } else {
                        call.respond(
                            runningGamesResponseMapper.toResponse(
                                game.metadata,
                                game.status.first(),
                                game.playerIdsByUid,
                            ),
                        )
                    }
                }

                forGameType(GameTypes.CONTACTS) {
                    contactsGameRoutes(runningGamesResponseMapper)
                }

                forGameType(GameTypes.TRICKS) {
                    tricksGameRoutes(gamesManager)
                }

                whenGameMissing {
                    call.respond(HttpStatusCode.NotFound, "Game not found")
                }
            }
        }
    }
}

private fun Route.resolveGameById(
    gamesManager: GamesManager,
    build: Route.() -> Unit,
): Route = createChild(GameIdRouteSelector(gamesManager)).apply(build)

private fun Route.forGameType(
    type: String,
    build: Route.() -> Unit,
): Route = createChild(GameTypeRouteSelector(type)).apply(build)

private fun Route.whenGameMissing(
    handler: suspend RoutingContext.() -> Unit,
): Route = createChild(MissingGameRouteSelector).apply {
    handle(handler)
}

private class GameIdRouteSelector(
    private val gamesManager: GamesManager,
) : RouteSelector() {
    private val delegate = PathSegmentParameterRouteSelector("gameId")

    override suspend fun evaluate(context: RoutingResolveContext, segmentIndex: Int): RouteSelectorEvaluation {
        val result = delegate.evaluate(context, segmentIndex)
        if (result !is RouteSelectorEvaluation.Success) return result
        val gameId = result.parameters["gameId"] ?: return RouteSelectorEvaluation.FailedPath
        if (!context.call.attributes.contains(ResolvedGameLookupAttributeKey)) {
            context.call.attributes.put(
                ResolvedGameLookupAttributeKey,
                ResolvedGameLookup(gamesManager.game(gameId)),
            )
        }
        return result
    }

    override fun toString(): String = delegate.toString()
}

private class GameTypeRouteSelector(
    private val type: String,
) : RouteSelector() {
    override suspend fun evaluate(context: RoutingResolveContext, segmentIndex: Int): RouteSelectorEvaluation {
        val game = context.call.attributes.getOrNull(ResolvedGameLookupAttributeKey)?.game
        return if (game?.metadata?.type == type) {
            RouteSelectorEvaluation.Transparent
        } else {
            RouteSelectorEvaluation.Failed
        }
    }

    override fun toString(): String = "gameType($type)"
}

private object MissingGameRouteSelector : RouteSelector() {
    override suspend fun evaluate(context: RoutingResolveContext, segmentIndex: Int): RouteSelectorEvaluation {
        val game = context.call.attributes.getOrNull(ResolvedGameLookupAttributeKey)?.game
        if (game != null) return RouteSelectorEvaluation.Failed
        return RouteSelectorEvaluation.Success(
            quality = RouteSelectorEvaluation.qualityTailcard,
            segmentIncrement = context.segments.size - segmentIndex,
        )
    }

    override fun toString(): String = "{missing-game...}"
}
