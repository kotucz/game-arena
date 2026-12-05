package cz.kotu.gamearena.network

import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GameSseErrorHandlerTest {
    @Test
    fun notFoundNotifiesAndStopsRetrying() = runTest {
        var notFoundCalls = 0
        var errorCalls = 0
        val result = handleGameSseError(
            error = IllegalStateException("missing"),
            status = HttpStatusCode.NotFound,
            onGameNotFound = { notFoundCalls++ },
            onUnauthorized = null,
            awaitLogin = { error("Login should not be requested") },
            onError = { errorCalls++ },
        )

        assertFalse(result)
        assertEquals(1, notFoundCalls)
        assertEquals(0, errorCalls)
    }

    @Test
    fun unauthorizedAwaitsLoginAndRetries() = runTest {
        var unauthorizedCalls = 0
        var loginCalls = 0
        val result = handleGameSseError(
            error = IllegalStateException("unauthorized"),
            status = HttpStatusCode.Unauthorized,
            onGameNotFound = null,
            onUnauthorized = { unauthorizedCalls++ },
            awaitLogin = { loginCalls++ },
            onError = { error("Unauthorized should not be reported as a generic error") },
        )

        assertTrue(result)
        assertEquals(1, unauthorizedCalls)
        assertEquals(1, loginCalls)
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun unauthorizedWithoutLoginCallbackRetriesAfterDelay() = runTest {
        var errorCalls = 0
        val result = handleGameSseError(
            error = IllegalStateException("unauthorized"),
            status = HttpStatusCode.Unauthorized,
            onGameNotFound = null,
            onUnauthorized = null,
            awaitLogin = null,
            onError = { errorCalls++ },
        )

        assertTrue(result)
        assertEquals(0, errorCalls)
        assertEquals(1_000L, testScheduler.currentTime)
    }

    @Test
    fun otherErrorsAreReportedAndRetried() = runTest {
        val failure = IllegalStateException("connection failed")
        var reportedError: Throwable? = null
        val result = handleGameSseError(
            error = failure,
            status = HttpStatusCode.ServiceUnavailable,
            onGameNotFound = null,
            onUnauthorized = null,
            awaitLogin = null,
            onError = { reportedError = it },
        )

        assertTrue(result)
        assertEquals(failure, reportedError)
    }
}
