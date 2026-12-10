package cz.kotu.gamearena

import cz.kotu.gamearena.model.FirebaseUid

/** Session principal-like holder exposed to handlers after Firebase Authentication. */
data class UserPrincipal(
    val firebaseUid: FirebaseUid,
    val username: String,
    val pictureUrl: String?,
)
