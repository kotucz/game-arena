package cz.kotu.gamearena.routes

import cz.kotu.game.tricks.model.TricksNetworkAction
import cz.kotu.gamearena.GamesManager
import cz.kotu.gamearena.ServerTricksGame
import cz.kotu.gamearena.ServerTricksGameFacade
import cz.kotu.gamearena.UnknownTricksGamePlayerException
import cz.kotu.gamearena.UserPrincipal
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

@Suppress("BlockingMethodInNonBlockingContext")
internal fun Route.tricksGameRoutes(gamesManager: GamesManager) {
    get("/api/games/{gameId}") {
        val game = call.findTricksGame(gamesManager) ?: return@get
        val facade = call.playerFacadeOrRespond(game) ?: return@get
        call.respond(facade.viewState.first())
    }

    get("/api/games/{gameId}/events") {
        val game = call.findTricksGame(gamesManager) ?: return@get
        val facade = call.playerFacadeOrRespond(game) ?: return@get
        call.respondTextWriter(contentType = ContentType.Text.EventStream) {
            val heartbeats = flow {
                while (currentCoroutineContext().isActive) {
                    delay(15.seconds)
                    emit(": heartbeat\n\n")
                }
            }
            merge(
                facade.viewState.map { state -> "data: ${Json.encodeToString(state)}\n\n" },
                heartbeats,
            ).collect { event ->
                write(event)
                flush()
            }
        }
    }

    post("/api/games/{gameId}/actions") {
        val game = call.findTricksGame(gamesManager) ?: return@post
        val facade = call.playerFacadeOrRespond(game) ?: return@post
        val action = call.receive<TricksNetworkAction>()
        val result = facade.handleAction(action)
        result.fold(
            onSuccess = {
                gamesManager.persistTricksGame(game)
                call.respond(HttpStatusCode.Accepted)
            },
            onFailure = { error ->
                call.respond(HttpStatusCode.BadRequest, error.message ?: "Invalid action")
            },
        )
    }
}

private suspend fun io.ktor.server.application.ApplicationCall.findTricksGame(
    gamesManager: GamesManager,
): ServerTricksGame? {
    val gameId = parameters["gameId"]
    val game = gameId?.let(gamesManager::tricksGame)
    if (game == null) {
        respond(HttpStatusCode.NotFound, "Game not found")
    }
    return game
}

private suspend fun io.ktor.server.application.ApplicationCall.playerFacadeOrRespond(
    game: ServerTricksGame,
): ServerTricksGameFacade? {
    val firebaseUid = principal<UserPrincipal>()?.firebaseUid
        ?: run {
            respond(HttpStatusCode.Unauthorized, "Authentication required")
            return null
        }
    return try {
        game.forFirebaseUid(firebaseUid)
    } catch (_: UnknownTricksGamePlayerException) {
        respond(HttpStatusCode.Forbidden, "User is not a player in this game")
        null
    }
}
