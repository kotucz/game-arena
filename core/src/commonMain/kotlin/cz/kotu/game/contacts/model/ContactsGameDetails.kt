package cz.kotu.game.contacts.model

import cz.kotu.gamearena.model.FirebaseUid
import kotlinx.serialization.Serializable

@Serializable
data class ContactsGameDetails(
    val gameId: String,
    val players: List<ContactsGamePlayer>,
) {
    fun player(uid: FirebaseUid): ContactsGamePlayer? = players.firstOrNull { it.uid == uid }

    fun player(playerId: ContactsBoardState.PlayerId): ContactsGamePlayer? =
        players.firstOrNull { it.playerId == playerId }
}

@Serializable
data class ContactsGamePlayer(
    val playerId: ContactsBoardState.PlayerId,
    val uid: FirebaseUid,
    val username: String,
    val pictureUrl: String? = null,
    val isAi: Boolean = false,
)
