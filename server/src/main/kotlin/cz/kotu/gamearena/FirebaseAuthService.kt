package cz.kotu.gamearena

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import cz.kotu.gamearena.model.FirebaseUid
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

data class FirebaseUserClaims(
    val uid: FirebaseUid,
    val email: String?,
    val name: String?,
    val picture: String? = null,
)

interface TokenVerifier {
    suspend fun verify(idToken: String): FirebaseUserClaims?
}

class FirebaseTokenVerifier(
    private val serverConfig: ServerConfig,
) : TokenVerifier {
    private val firebaseAuth: FirebaseAuth? = runCatching {
        ensureFirebaseInitialized(serverConfig.firebaseConfigFile)
        FirebaseAuth.getInstance()
    }.onFailure {
        Napier.w("Firebase auth verification unavailable", it)
    }.getOrNull()

    override suspend fun verify(idToken: String): FirebaseUserClaims? =
        withContext(Dispatchers.IO) {
            if (idToken.isBlank()) return@withContext null
            val auth = firebaseAuth ?: return@withContext null
            runCatching {
                val token = auth.verifyIdToken(idToken)
                FirebaseUserClaims(
                    uid = FirebaseUid(token.uid),
                    email = token.email,
                    name = token.name,
                    picture = token.picture,
                )
            }.onFailure {
                Napier.w("Firebase ID token verification failed", it)
            }.getOrNull()
        }

    private fun ensureFirebaseInitialized(config: File) {
        if (!config.exists() || !config.isFile()) {
            throw IllegalStateException("Firebase config file not found: ${config.absolutePath}")
        }
        if (FirebaseApp.getApps().isNotEmpty()) return

        val credentials = GoogleCredentials.fromStream(FileInputStream(config))
        val options = FirebaseOptions.builder()
            .setCredentials(credentials)
            .build()
        FirebaseApp.initializeApp(options)
    }
}
