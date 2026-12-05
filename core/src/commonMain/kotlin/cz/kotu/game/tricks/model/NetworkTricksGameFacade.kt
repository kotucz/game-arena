package cz.kotu.game.tricks.model

import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.plugins.sse.SSEClientException
import io.ktor.client.plugins.sse.sse
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

class NetworkTricksGameFacade(
    override val player: TricksPlayer,
    private val httpClient: HttpClient,
    gameId: String,
    private val json: Json = Json { ignoreUnknownKeys = true; classDiscriminator = "type" },
    private val onGameNotFound: (() -> Unit)? = null,
    private val awaitLogin: (suspend () -> Unit)? = null,
) : TricksPlayerFacade {
    private val eventsEndpoint = "/api/games/$gameId/events"
    private val actionsEndpoint = "/api/games/$gameId/actions"

    override val viewState: Flow<TricksPlayerViewState> = playerEvents()

    override suspend fun chooseGoal(goal: TricksGoal): Result<Unit> =
        submitAction(TricksNetworkAction.ChooseGoal(goal))

    override suspend fun playCard(card: Card): Result<Unit> =
        submitAction(TricksNetworkAction.PlayCard(card))

    private suspend fun submitAction(action: TricksNetworkAction): Result<Unit> =
        runCatching {
            val response = httpClient.post(actionsEndpoint) {
                contentType(ContentType.Application.Json)
                setBody(action)
            }
            if (response.status == HttpStatusCode.NotFound) {
                onGameNotFound?.invoke()
                error("Game not found")
            }
            if (!response.status.isSuccess()) {
                error(response.bodyAsText().ifBlank { "Action failed: ${response.status}" })
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
            Napier.w(error) { "Tricks action failed for game endpoint $actionsEndpoint" }
        }

    private fun playerEvents(): Flow<TricksPlayerViewState> = flow {
        while (currentCoroutineContext().isActive) {
            try {
                httpClient.sse(eventsEndpoint) {
                    incoming.collect { event ->
                        event.data?.let { data ->
                            emit(json.decodeFromString<TricksPlayerViewState>(data))
                        }
                    }
                }
                delay(1.seconds)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (!handleSseError(error)) return@flow
            }
        }
    }

    private suspend fun handleSseError(error: Throwable): Boolean {
        if (error is SSEClientException) {
            when (error.response?.status) {
                HttpStatusCode.NotFound -> {
                    onGameNotFound?.invoke()
                    return false
                }

                HttpStatusCode.Unauthorized -> {
                    if (awaitLogin != null) {
                        awaitLogin.invoke()
                    } else {
                        delay(1.seconds)
                    }
                    return true
                }

                else -> Unit
            }
        }
        Napier.w(error) { "Tricks game event stream failed for $eventsEndpoint" }
        delay(1.seconds)
        return true
    }
}
