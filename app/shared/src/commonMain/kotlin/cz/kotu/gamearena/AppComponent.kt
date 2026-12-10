package cz.kotu.gamearena

import com.russhwolf.settings.Settings
import cz.kotu.common.Notifications
import cz.kotu.game.contacts.ContactsGameViewModel
import cz.kotu.game.gotfive.GameViewModel
import cz.kotu.game.haunted.HauntedMultiPlayerViewModel
import cz.kotu.game.tricks.TricksMultiPlayerViewModel
import cz.kotu.tools.MultiPlayerViewModel
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import me.tatarka.inject.annotations.Component
import me.tatarka.inject.annotations.Provides
import me.tatarka.inject.annotations.Scope

@Scope
annotation class AppScope

@AppScope
@Component
abstract class AppComponent {
    abstract val httpClient: HttpClient
    abstract val authClient: AuthClient
    abstract val authManager: AuthManager
    abstract val aiClient: AiClient
    abstract val gamesClient: GamesClient
    abstract val notificationClient: NotificationClient
    abstract val notifications: Notifications
    abstract val settings: Settings
    abstract val gameViewModelFactory: () -> GameViewModel
    abstract val hauntedMultiPlayerViewModelFactory: () -> HauntedMultiPlayerViewModel
    abstract val tricksMultiPlayerViewModelFactory: () -> TricksMultiPlayerViewModel
    abstract val multiPlayerViewModelFactory: (String, (String) -> HttpClient) -> MultiPlayerViewModel

    // username parameter removed — ContactsGameViewModel now injects AuthManager directly
    abstract val contactsGameViewModelFactory: (String) -> ContactsGameViewModel
    abstract val gamesViewModelFactory: () -> GamesViewModel
    abstract val authViewModelFactory: () -> AuthViewModel

    /**
     * Application-wide coroutine scope used by [AuthManager] for background work
     * (observing 401 events, [kotlinx.coroutines.flow.stateIn]).
     */
    @Provides
    @AppScope
    fun provideAppScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Single shared event flow: the Ktor 401 interceptor emits into it, and
     * [AuthManager] exposes it as a read-only [SharedFlow]. No circular dependency —
     * both [HttpClient] and [AuthManager] depend on this flow, not on each other.
     */
    @Provides
    @AppScope
    fun provideUnauthorizedEvents(): MutableSharedFlow<Unit> =
        MutableSharedFlow(extraBufferCapacity = 1)

    @Provides
    @AppScope
    fun provideApiBaseUrl(): ApiBaseUrl = ApiBaseUrl(defaultApiBaseUrl())

    @Provides
    @AppScope
    fun provideSettings(): Settings = Settings()

    @Provides
    @AppScope
    fun provideTokenProvider(): TokenProvider = KmpAuthTokenProvider()

    @Provides
    @AppScope
    fun provideHttpClient(
        unauthorizedEvents: MutableSharedFlow<Unit>,
        baseUrl: ApiBaseUrl,
        tokenProvider: TokenProvider,
    ): HttpClient = createAuthHttpClient(
        baseUrl = baseUrl.value,
        tokenProvider = tokenProvider,
        onUnauthorized = { unauthorizedEvents.tryEmit(Unit) },
    )
}
