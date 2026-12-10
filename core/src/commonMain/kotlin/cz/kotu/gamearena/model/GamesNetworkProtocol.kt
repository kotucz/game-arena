package cz.kotu.gamearena.model

import cz.kotu.game.contacts.model.ContactsBoardState
import cz.kotu.game.contacts.model.ContactsGameOverReason
import kotlinx.serialization.Serializable
import kotlin.time.Instant

// not enum - for forward compatibility
object GameTypes {
    const val CONTACTS = "contacts"
    const val TRICKS = "tricks"
}

/** JSON DTOs shared by clients and the game server. */
@Serializable
data class GamePlayer(val uid: FirebaseUid)

@Serializable
data class CreateGameRequest(
    val type: String,
    val players: List<GamePlayer>,
    val config: String,
)

@Serializable
data class RunningGame(
    val id: String,
    val type: String,
    val players: List<RunningGamePlayer>,
    val createdAt: Instant,
    val status: RunningGameStatus,
)

@Serializable
sealed class RunningGameStatus {
    @Serializable
    data class ContactsPlayerTurn(val playerId: ContactsBoardState.PlayerId) : RunningGameStatus()

    @Serializable
    data class ContactsMultiConnectResolution(val playerId: ContactsBoardState.PlayerId) : RunningGameStatus()

    @Serializable
    data class ContactsGameOver(val reason: ContactsGameOverReason) : RunningGameStatus()

    @Serializable
    data object Unknown : RunningGameStatus()
}

@Serializable
data class RunningGamePlayer(
    val playerId: String? = null,
    val uid: FirebaseUid? = null,
    val username: String,
    val pictureUrl: String? = null,
)

@Serializable
data class RegisterTokenRequest(
    /** Stable service discriminator: "fcm" | "webpush" */
    val service: String,
    val token: String,
)

@Serializable
data class RegisterUserRequest(
    val username: String,
    val email: String? = null,
    val idToken: String? = null,
)

@Serializable
data class AvailablePlayer(
    val uid: FirebaseUid,
    val username: String,
    val pictureUrl: String? = null,
)

@Serializable
data class LoggedUser(
    val uid: FirebaseUid,
    val username: String,
    val pictureUrl: String? = null,
)
