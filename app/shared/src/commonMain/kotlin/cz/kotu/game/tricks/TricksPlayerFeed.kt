package cz.kotu.game.tricks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cz.kotu.common.BottomAnchoredFeedList
import cz.kotu.game.tricks.model.PlayedCard
import cz.kotu.game.tricks.model.Suit
import cz.kotu.game.tricks.model.Trick
import cz.kotu.game.tricks.model.TricksGamePhase
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.game.tricks.model.TricksPlayerViewState
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.tricks_current_trick
import gamearena.app.shared.generated.resources.tricks_empty_trick
import gamearena.app.shared.generated.resources.tricks_game_over
import gamearena.app.shared.generated.resources.tricks_lead_suit
import gamearena.app.shared.generated.resources.tricks_trick_won_by
import org.jetbrains.compose.resources.stringResource

private sealed interface TricksFeedEntry {
    val key: String

    data class TrickEntry(
        val trickNumber: Int,
        val trick: Trick,
        val winner: TricksPlayerId?,
        val isActive: Boolean,
    ) : TricksFeedEntry {
        override val key: String = "trick_$trickNumber"
    }

    data class GameOverEntry(
        val phase: TricksGamePhase.GameOver,
    ) : TricksFeedEntry {
        override val key: String = "game_over_card"
    }
}

@Composable
internal fun TricksFeedSection(
    state: TricksPlayerViewState,
    cardTracker: TricksCardTracker,
    sharedTransitionScope: SharedTransitionScope,
    animationDurationScale: Float,
    modifier: Modifier = Modifier,
) {
    val isGameOver = state.phase is TricksGamePhase.GameOver
    val activeTrickNumber = state.completedTricks.size + 1
    val entries = buildList {
        state.completedTricks.forEachIndexed { index, completedTrick ->
            add(
                TricksFeedEntry.TrickEntry(
                    trickNumber = index + 1,
                    trick = completedTrick.trick,
                    winner = completedTrick.winner,
                    isActive = false,
                ),
            )
        }
        if (isGameOver) {
            add(TricksFeedEntry.GameOverEntry(state.phase as TricksGamePhase.GameOver))
        } else if (state.phase !is TricksGamePhase.GoalSelection) {
            add(
                TricksFeedEntry.TrickEntry(
                    trickNumber = activeTrickNumber,
                    trick = state.currentTrick,
                    winner = null,
                    isActive = true,
                ),
            )
        }
    }

    BottomAnchoredFeedList(
        items = entries,
        itemKey = TricksFeedEntry::key,
        modifier = modifier,
        itemSpacing = 10.dp,
        animationDurationScale = animationDurationScale,
        shouldAnimateItemArrival = { entry ->
            entry !is TricksFeedEntry.TrickEntry || entry.isActive
        },
    ) { entry, itemModifier ->
        when (entry) {
            is TricksFeedEntry.TrickEntry -> {
                TrickItem(
                    trickNumber = entry.trickNumber,
                    trick = entry.trick,
                    winner = entry.winner,
                    isActive = entry.isActive,
                    state = state,
                    cardTracker = cardTracker,
                    sharedTransitionScope = sharedTransitionScope,
                    animationDurationScale = animationDurationScale,
                    modifier = itemModifier,
                )
            }

            is TricksFeedEntry.GameOverEntry -> {
                GameOverSummaryCard(
                    phase = entry.phase,
                    state = state,
                    modifier = itemModifier,
                )
            }
        }
    }
}

@Composable
private fun TrickItem(
    trickNumber: Int,
    trick: Trick,
    winner: TricksPlayerId?,
    isActive: Boolean,
    state: TricksPlayerViewState,
    cardTracker: TricksCardTracker,
    sharedTransitionScope: SharedTransitionScope,
    animationDurationScale: Float,
    modifier: Modifier = Modifier,
) {
    val allPlayersPlayed = trick.plays.size >= state.opponents.size + 1
    val winnerPlay = winner?.let { winnerId -> trick.plays.firstOrNull { it.player == winnerId } }
        ?: if (isActive && allPlayersPlayed) trick.evaluateWinner(state.trumpSuit) else null
    val winnerId = winner ?: winnerPlay?.player

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (winnerPlay != null) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            width = if (winnerPlay != null) 2.dp else 1.5.dp,
            color = if (winnerPlay != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(
                alpha = 0.4f,
            ),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isActive) {
                            stringResource(Res.string.tricks_current_trick, trickNumber)
                        } else {
                            stringResource(
                                Res.string.tricks_trick_won_by,
                                trickNumber,
                                winnerId?.let { playerName(it, state) }.orEmpty(),
                            )
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (isActive && winnerPlay != null) {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ) {
                            Text(
                                text = "🏆 Won by ${playerName(winnerPlay.player, state)}",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else if (isActive) {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Text(
                                text = "Current",
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                trick.leadSuit?.let { lead ->
                    Text(
                        text = stringResource(Res.string.tricks_lead_suit, lead.label),
                        style = MaterialTheme.typography.bodySmall,
                        color = suitColor(lead),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (trick.plays.isEmpty() && !isActive) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp)
                        .background(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(8.dp),
                        )
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(8.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(Res.string.tricks_empty_trick),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                AnimatedContent(
                    targetState = trick.plays,
                    transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                    label = "trick cards",
                ) { plays ->
                    val animatedVisibilityScope = this
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val firstPlayer = if (isActive) {
                            plays.firstOrNull()?.player
                                ?: (state.phase as? TricksGamePhase.PlayerTurn)?.activePlayer
                                ?: state.playerOrder.first()
                        } else {
                            plays.firstOrNull()?.player
                        }
                        val playerOrder = if (isActive) {
                            state.playerOrder.rotateFrom(firstPlayer ?: state.playerOrder.first())
                        } else {
                            plays.map { it.player }
                        }
                        val activePlayer = (state.phase as? TricksGamePhase.PlayerTurn)?.activePlayer

                        playerOrder.forEach { playerId ->
                            val play = plays.firstOrNull { it.player == playerId }
                            val cardModifier = play?.let {
                                val cardToken = cardTracker.tokenForPlayedCard(
                                    play.player,
                                    play.card,
                                    isMyPlayer = play.player == state.myPlayer.id,
                                )
                                with(sharedTransitionScope) {
                                    Modifier.sharedElement(
                                        sharedContentState = rememberSharedContentState(cardToken),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        boundsTransform = scaledBoundsTransform(animationDurationScale),
                                    )
                                }
                            }
                            TrickPlayerItem(
                                playerId = playerId,
                                play = play,
                                state = state,
                                modifier = cardModifier ?: Modifier,
                                isWinner = winnerId == playerId,
                                isActivePlayer = isActive && play == null && playerId == activePlayer,
                                leadSuit = trick.leadSuit,
                                animateFlip = isActive && play != null && play.player != state.myPlayer.id &&
                                        play == trick.plays.lastOrNull(),
                                animationDurationScale = animationDurationScale,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameOverSummaryCard(
    phase: TricksGamePhase.GameOver,
    state: TricksPlayerViewState,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "🏁 ${stringResource(Res.string.tricks_game_over)}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            val winnerEntry = phase.tricksWon.maxByOrNull { it.value }
            if (winnerEntry != null) {
                val winnerName = playerName(winnerEntry.key, state)
                Text(
                    text = "Winner: $winnerName (${winnerEntry.value} tricks) 🏆",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun TrickPlayerItem(
    playerId: TricksPlayerId,
    play: PlayedCard?,
    state: TricksPlayerViewState,
    modifier: Modifier = Modifier,
    isWinner: Boolean,
    isActivePlayer: Boolean,
    leadSuit: Suit?,
    animateFlip: Boolean = false,
    animationDurationScale: Float,
    width: Dp = 64.dp,
    height: Dp = 90.dp,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = playerName(playerId, state),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isWinner || isActivePlayer) FontWeight.Bold else FontWeight.Normal,
                color = if (isWinner || isActivePlayer) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isWinner) {
                Text("👑", style = MaterialTheme.typography.labelSmall)
            }
        }
        if (play != null) {
            TricksCardView(
                card = play.card,
                modifier = modifier,
                isFaceUp = true,
                animateFlip = animateFlip,
                isPlayable = false,
                isSelected = isWinner,
                isGoalCard = state.isGoalCard(play.card),
                width = width,
                height = height,
                flipDurationMillis = animationDurationMillis(350, animationDurationScale),
            )
        } else {
            val leadColor = leadSuit?.let(::suitColor)
            Box(
                modifier = Modifier
                    .size(width = width, height = height)
                    .background(
                        color = (leadColor ?: MaterialTheme.colorScheme.surface).copy(
                            alpha = if (leadColor == null) 0.25f else if (isActivePlayer) 0.2f else 0.1f,
                        ),
                        shape = RoundedCornerShape(8.dp),
                    )
                    .border(
                        width = if (isActivePlayer) 2.dp else 1.dp,
                        color = if (isActivePlayer) MaterialTheme.colorScheme.primary
                        else leadColor?.copy(alpha = 0.7f)
                            ?: MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(8.dp),
                    ),
            )
        }
    }
}

private fun <T> List<T>.rotateFrom(first: T): List<T> {
    val startIndex = indexOf(first).takeIf { it >= 0 } ?: return this
    return drop(startIndex) + take(startIndex)
}

private fun playerName(
    playerId: TricksPlayerId,
    state: TricksPlayerViewState,
): String = if (playerId == state.myPlayer.id) {
    state.myPlayer.displayName
} else {
    state.opponents.firstOrNull { it.player.id == playerId }?.player?.displayName
        ?: playerId.value
}
