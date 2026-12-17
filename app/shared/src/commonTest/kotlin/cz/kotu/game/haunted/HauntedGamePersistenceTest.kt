package cz.kotu.game.haunted

import com.russhwolf.settings.Settings
import cz.kotu.game.haunted.model.HauntedGameFacadeImpl
import cz.kotu.game.haunted.model.HauntedGameState
import cz.kotu.game.haunted.model.HauntedPlayerId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HauntedGamePersistenceTest {
    private val settings = Settings()
    private val persistence = HauntedGamePersistence(settings)

    @Test
    fun savesAndRestoresCompleteGameState() {
        val state = HauntedGameState.create(playerCount = 2, random = Random(42))

        try {
            persistence.save(state)
            assertEquals(state, persistence.restore())
        } finally {
            settings.remove(GAME_STATE_KEY)
        }
    }

    @Test
    fun malformedSavedJsonIsIgnored() {
        try {
            settings.putString(GAME_STATE_KEY, "{not valid json")
            assertNull(persistence.restore())
        } finally {
            settings.remove(GAME_STATE_KEY)
        }
    }

    @Test
    fun successfulActionsPersistUpdatedState() = kotlinx.coroutines.test.runTest {
        val initialState = HauntedGameState.create(playerCount = 2, random = Random(42))
        val delegate = HauntedGameFacadeImpl(initialState)
        val facade = PersistingHauntedGameFacade(delegate) {
            persistence.save(delegate.gameState.value)
        }

        try {
            assertEquals(Result.success(Unit), facade.passTurn(HauntedPlayerId("haunted-player-1")))
            assertEquals(delegate.gameState.value, persistence.restore())
        } finally {
            settings.remove(GAME_STATE_KEY)
        }
    }

    private companion object {
        const val GAME_STATE_KEY = "haunted_local_game_state"
    }
}
