package cz.kotu.gamearena

import cz.kotu.game.contacts.ai.ContactsAiStart
import cz.kotu.gamearena.contacts.ContactsServerGamePlugin
import cz.kotu.gamearena.tricks.TricksServerGamePlugin
import me.tatarka.inject.annotations.IntoSet
import me.tatarka.inject.annotations.Provides
import me.tatarka.inject.annotations.Scope

@Scope
annotation class ServerScope

@ServerScope
interface ServerBindings {
    val database: AppDatabase
    val gamesManager: GamesManager
    val notificationService: PushNotificationService
    val serverConfig: ServerConfig
    val tokenVerifier: TokenVerifier

    @Provides
    @ServerScope
    fun provideGamesManager(
        database: AppDatabase,
        plugins: Set<ServerGamePlugin>,
    ): GamesManager = GamesManager(
        gameDao = database.gameDao(),
        userDao = database.userDao(),
        plugins = plugins,
    )

    @Provides
    @IntoSet
    @ServerScope
    fun provideTricksServerGamePlugin(): ServerGamePlugin = TricksServerGamePlugin()

    @Provides
    @IntoSet
    @ServerScope
    fun provideContactsServerGamePlugin(
        notificationService: PushNotificationService,
        contactsAi: ContactsAiStart,
    ): ServerGamePlugin = ContactsServerGamePlugin(notificationService, contactsAi)

}
