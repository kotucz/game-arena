package cz.kotu.game.tricks.model

import kotlinx.serialization.Serializable

@Serializable
sealed class TricksGoal {
    @Serializable
    data class CaptureCard(val card: Card) : TricksGoal()

    @Serializable
    data class TricksWon(
        val comparison: TricksCountComparison,
        val count: Int,
    ) : TricksGoal() {
        fun isAchievedBy(tricksWon: Int): Boolean = when (comparison) {
            TricksCountComparison.Exactly -> tricksWon == count
            TricksCountComparison.FewerThan -> tricksWon < count
            TricksCountComparison.MoreThan -> tricksWon > count
        }
    }
}

@Serializable
enum class TricksCountComparison {
    Exactly,
    FewerThan,
    MoreThan,
}
