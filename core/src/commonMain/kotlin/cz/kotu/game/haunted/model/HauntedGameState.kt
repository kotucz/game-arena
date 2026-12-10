package cz.kotu.game.haunted.model

import kotlin.jvm.JvmInline

@JvmInline
value class HauntedPlayerId(val value: String)

@ConsistentCopyVisibility
data class HauntedGameState private constructor(
    val players: List<HauntedPlayerId>,
) {
    companion object {
        const val MIN_PLAYER_COUNT = 2
        const val MAX_PLAYER_COUNT = 4

        fun create(playerCount: Int): HauntedGameState {
            require(playerCount in MIN_PLAYER_COUNT..MAX_PLAYER_COUNT) {
                "Haunted games require 2 to 4 players."
            }
            return HauntedGameState(
                players = (1..playerCount).map { number ->
                    HauntedPlayerId("haunted-player-$number")
                },
            )
        }
    }
}