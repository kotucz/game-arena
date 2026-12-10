package cz.kotu.game.haunted.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HauntedGameStateTest {
    @Test
    fun createSupportsTwoToFourPlayers() {
        (HauntedGameState.MIN_PLAYER_COUNT..HauntedGameState.MAX_PLAYER_COUNT).forEach { playerCount ->
            val gameState = HauntedGameState.create(playerCount)

            assertEquals(playerCount, gameState.players.size)
            assertEquals(playerCount, gameState.players.toSet().size)
        }
    }

    @Test
    fun createRejectsUnsupportedPlayerCounts() {
        assertFailsWith<IllegalArgumentException> {
            HauntedGameState.create(HauntedGameState.MIN_PLAYER_COUNT - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            HauntedGameState.create(HauntedGameState.MAX_PLAYER_COUNT + 1)
        }
    }
}