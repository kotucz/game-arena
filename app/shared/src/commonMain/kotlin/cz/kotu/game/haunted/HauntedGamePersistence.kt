package cz.kotu.game.haunted

import com.russhwolf.settings.Settings
import cz.kotu.game.haunted.model.HauntedGameState
import io.github.aakira.napier.Napier
import kotlinx.serialization.json.Json

internal class HauntedGamePersistence(
    private val settings: Settings,
    private val json: Json = Json { allowStructuredMapKeys = true },
) {
    fun restore(): HauntedGameState? {
        val savedJson = settings.getStringOrNull(GAME_STATE_KEY) ?: return null
        return try {
            json.decodeFromString(savedJson)
        } catch (error: Exception) {
            Napier.e("Failed to restore Haunted game JSON:\n$savedJson", error)
            null
        }
    }

    fun save(state: HauntedGameState) {
        try {
            val savedJson = json.encodeToString(state)
            settings.putString(GAME_STATE_KEY, savedJson)
        } catch (error: Exception) {
            Napier.e("Failed to save Haunted game state", error)
        }
    }

    companion object {
        private const val GAME_STATE_KEY = "haunted_local_game_state"
    }
}
