package cz.kotu.game.tricks

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionDefaults
import androidx.compose.animation.core.tween
import cz.kotu.game.tricks.model.Card
import cz.kotu.game.tricks.model.TricksPlayerId
import kotlin.math.roundToInt

internal class TricksCardTracker {
    private val opponentHandTokens = mutableMapOf<TricksPlayerId, MutableList<String>>()
    private val playedCardTokens = mutableMapOf<Card, String>()
    private val nextTokenIndex = mutableMapOf<TricksPlayerId, Int>()

    fun sync(completedTricksCount: Int, activePlaysCount: Int) {
        if (completedTricksCount == 0 && activePlaysCount == 0 && playedCardTokens.isNotEmpty()) {
            opponentHandTokens.clear()
            playedCardTokens.clear()
            nextTokenIndex.clear()
        }
    }

    fun tokenForHandCard(player: TricksPlayerId, slotIndex: Int): String {
        val list = opponentHandTokens.getOrPut(player) { mutableListOf() }
        while (list.size <= slotIndex) {
            val idx = nextTokenIndex.getOrPut(player) { 0 }
            nextTokenIndex[player] = idx + 1
            list.add("opp_${player.value}_c$idx")
        }
        return list[slotIndex]
    }

    fun tokenForPlayedCard(player: TricksPlayerId, card: Card, isMyPlayer: Boolean): String {
        if (isMyPlayer) return card.toString()
        return playedCardTokens.getOrPut(card) {
            val list = opponentHandTokens[player]
            if (!list.isNullOrEmpty()) {
                list.removeLast()
            } else {
                val idx = nextTokenIndex.getOrPut(player) { 0 }
                nextTokenIndex[player] = idx + 1
                "opp_${player.value}_c$idx"
            }
        }
    }
}

internal fun animationDurationMillis(durationMillis: Int, scale: Float): Int =
    (durationMillis * scale).roundToInt().coerceAtLeast(1)

internal fun scaledBoundsTransform(scale: Float) =
    if (scale == 1f) {
        SharedTransitionDefaults.BoundsTransform
    } else {
        BoundsTransform { _, _ ->
            tween(durationMillis = animationDurationMillis(500, scale))
        }
    }
