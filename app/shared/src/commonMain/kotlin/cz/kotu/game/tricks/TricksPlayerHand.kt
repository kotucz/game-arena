package cz.kotu.game.tricks

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.kotu.game.tricks.model.Card
import cz.kotu.game.tricks.model.TricksPlayerViewState

@Composable
internal fun PlayerHandSection(
    state: TricksPlayerViewState,
    cardTracker: TricksCardTracker,
    actionInProgress: Boolean,
    onCardClick: (Card) -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    animationDurationScale: Float,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Your Hand (${state.myHand.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.myHand.forEach { card ->
                val isPlayable = state.isMyTurn &&
                        !actionInProgress &&
                        state.legalPlays.contains(card)
                val cardToken = cardTracker.tokenForPlayedCard(state.myPlayer.id, card, isMyPlayer = true)

                key(cardToken) {
                    TricksCardView(
                        card = card,
                        modifier = with(sharedTransitionScope) {
                            Modifier
                                .sharedElement(
                                    sharedContentState = rememberSharedContentState(cardToken),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = scaledBoundsTransform(animationDurationScale),
                                )
                                .alpha(if (isPlayable) 1f else 0.45f)
                        },
                        isPlayable = isPlayable,
                        isGoalCard = state.isGoalCard(card),
                        onClick = if (isPlayable) {
                            { onCardClick(card) }
                        } else null,
                    )
                }
            }
        }
    }
}
