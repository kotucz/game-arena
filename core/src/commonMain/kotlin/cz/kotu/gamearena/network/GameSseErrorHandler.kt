package cz.kotu.gamearena.network

import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal suspend fun handleGameSseError(
    error: Throwable,
    status: HttpStatusCode?,
    onGameNotFound: (() -> Unit)?,
    onUnauthorized: (() -> Unit)?,
    awaitLogin: (suspend () -> Unit)?,
    onError: (Throwable) -> Unit,
    retryDelay: Duration = 1.seconds,
): Boolean = when (status) {
    HttpStatusCode.NotFound -> {
        onGameNotFound?.invoke()
        false
    }

    HttpStatusCode.Unauthorized -> {
        onUnauthorized?.invoke()
        if (awaitLogin != null) {
            awaitLogin()
        } else {
            delay(retryDelay)
        }
        true
    }

    else -> {
        onError(error)
        delay(retryDelay)
        true
    }
}
