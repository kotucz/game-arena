package cz.kotu.gamearena.routes

import cz.kotu.game.contacts.ai.AiCommandRequest
import cz.kotu.game.contacts.model.ContactsNetworkAction
import cz.kotu.gamearena.RunningGamesResponseMapper
import cz.kotu.gamearena.UserPrincipal
import cz.kotu.gamearena.contacts.ContactsGame
import cz.kotu.gamearena.contacts.UnknownGamePlayerException
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.sse.heartbeat
import io.ktor.server.sse.sse
import io.ktor.sse.ServerSentEvent
import kotlin.time.Duration.Companion.seconds

internal fun Route.contactsGameRoutes(
    runningGamesResponseMapper: RunningGamesResponseMapper,
) {
    get("/contacts") {
        call.respond(
            runningGamesResponseMapper.toContactsGameDetails(call.contactsGameForCall()),
        )
    }

    sse("/contacts/events") {
        heartbeat {
            period = 15.seconds
            event = ServerSentEvent(comments = "heartbeat")
        }
        val principal = call.principal<UserPrincipal>()!!
        val facade = try {
            call.contactsGameForCall().forUser(principal.firebaseUid)
        } catch (_: UnknownGamePlayerException) {
            call.respond(HttpStatusCode.Forbidden, "User is not a player in this game")
            return@sse
        }
        facade.handleEvents(this)
    }

    post("/contacts/actions") {
        val principal = call.principal<UserPrincipal>()!!
        val game = call.contactsGameForCall()
        val action = call.receive<ContactsNetworkAction>()
        val facade = try {
            game.forUser(principal.firebaseUid)
        } catch (_: UnknownGamePlayerException) {
            call.respond(HttpStatusCode.Forbidden, "User is not a player in this game")
            return@post
        }
        val result = facade.handleAction(action)
        if (result.isSuccess) {
            call.respond(HttpStatusCode.Accepted)
        } else {
            call.respond(HttpStatusCode.BadRequest, result.exceptionOrNull()?.message ?: "Invalid action")
        }
    }

    sse("/logs") {
        heartbeat {
            period = 15.seconds
            event = ServerSentEvent(comments = "heartbeat")
        }
        val principal = call.principal<UserPrincipal>()!!
        val lastSentLogIndex = call.request.queryParameters["lastSentLogIndex"]?.toIntOrNull() ?: -1
        val facade = try {
            call.contactsGameForCall().forUser(principal.firebaseUid)
        } catch (_: UnknownGamePlayerException) {
            call.respond(HttpStatusCode.Forbidden, "User is not a player in this game")
            return@sse
        }
        facade.handleLogs(this, lastSentLogIndex)
    }

    post("/ai/{id}/command") {
        val aiId = call.parameters["id"] ?: run {
            call.respond(HttpStatusCode.BadRequest, "Missing AI player ID")
            return@post
        }
        val request = call.receive<AiCommandRequest>()
        if (request.prompt.isBlank()) {
            call.respond(HttpStatusCode.BadRequest, "Prompt must not be empty")
        } else {
            val game = call.contactsGameForCall()
            val found = game.commandAiPlayer(aiId, request.prompt)
            if (found) {
                call.respond(HttpStatusCode.Accepted)
            } else {
                call.respond(HttpStatusCode.NotFound, "AI player not found: $aiId")
            }
        }

    }
}

private fun ApplicationCall.contactsGameForCall(): ContactsGame {
    return requireNotNull(resolvedManagedGame as? ContactsGame) {
        "Expected resolved game to be ContactsGame"
    }
}
