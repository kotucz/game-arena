package cz.kotu.game.tricks

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kotu.game.tricks.model.PlayerGoalsView
import cz.kotu.game.tricks.model.PlayerGoalStatus
import cz.kotu.game.tricks.model.Rank
import cz.kotu.game.tricks.model.Suit
import cz.kotu.game.tricks.model.TricksCountComparison
import cz.kotu.game.tricks.model.TricksGamePhase
import cz.kotu.game.tricks.model.TricksGoal
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.game.tricks.model.TricksPlayerViewState
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.tricks_game_over
import gamearena.app.shared.generated.resources.tricks_goal_achieved
import gamearena.app.shared.generated.resources.tricks_goal_capture_card_prefix
import gamearena.app.shared.generated.resources.tricks_goal_not_achieved
import gamearena.app.shared.generated.resources.tricks_goal_selection_title
import gamearena.app.shared.generated.resources.tricks_goal_title
import gamearena.app.shared.generated.resources.tricks_goal_tricks_exactly
import gamearena.app.shared.generated.resources.tricks_goal_tricks_fewer_than
import gamearena.app.shared.generated.resources.tricks_goal_tricks_more_than
import gamearena.app.shared.generated.resources.tricks_no_goals
import gamearena.app.shared.generated.resources.tricks_no_trump
import gamearena.app.shared.generated.resources.tricks_tricks_won
import gamearena.app.shared.generated.resources.tricks_trump
import gamearena.app.shared.generated.resources.tricks_waiting_for_turn
import gamearena.app.shared.generated.resources.tricks_your_turn
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun GoalSelectionSection(
    state: TricksPlayerViewState,
    actionInProgress: Boolean,
    onSelectGoal: (TricksGoal) -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    animationDurationScale: Float,
) {
    if (state.availableGoals.isEmpty()) return
    val phase = state.phase as? TricksGamePhase.GoalSelection
    val choosingPlayer = phase?.activePlayer?.let { activePlayer ->
        state.playerGoals.firstOrNull { it.player.id == activePlayer }?.player
    }
    val isMySelection = phase?.activePlayer == state.myPlayer.id

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (phase != null) {
                Text(
                    text = stringResource(
                        Res.string.tricks_goal_selection_title,
                        choosingPlayer?.displayName ?: phase.activePlayer.value,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            state.availableGoals.forEach { goal ->
                with(sharedTransitionScope) {
                    Button(
                        onClick = { onSelectGoal(goal) },
                        enabled = isMySelection && !actionInProgress,
                        modifier = Modifier
                            .fillMaxWidth()
                            .sharedElement(
                                sharedContentState = rememberSharedContentState(goalTransitionKey(goal)),
                                animatedVisibilityScope = animatedVisibilityScope,
                                boundsTransform = scaledBoundsTransform(animationDurationScale),
                            ),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (goal is TricksGoal.CaptureCard) {
                                Text(stringResource(Res.string.tricks_goal_capture_card_prefix))
                                CaptureGoalCard(goal.card.suit, goal.card.rank, small = true)
                            } else {
                                Text(goalDescription(goal))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun goalDescription(goal: TricksGoal): String = when (goal) {
    is TricksGoal.CaptureCard ->
        "${stringResource(Res.string.tricks_goal_capture_card_prefix)} ${goal.card.suit.label} ${goal.card.rank}"

    is TricksGoal.TricksWon -> {
        val resource = when (goal.comparison) {
            TricksCountComparison.Exactly -> Res.string.tricks_goal_tricks_exactly
            TricksCountComparison.FewerThan -> Res.string.tricks_goal_tricks_fewer_than
            TricksCountComparison.MoreThan -> Res.string.tricks_goal_tricks_more_than
        }
        stringResource(resource, goal.count)
    }
}

private fun goalTransitionKey(goal: TricksGoal): String = "tricks-goal-$goal"

@Composable
internal fun HeaderSection(state: TricksPlayerViewState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (state.isMyTurn) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.myPlayer.displayName.take(1).uppercase(),
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = state.myPlayer.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                val trumpSuit = state.trumpSuit
                val trumpText = if (trumpSuit != null) {
                    stringResource(Res.string.tricks_trump, trumpSuit.label)
                } else {
                    stringResource(Res.string.tricks_no_trump)
                }
                Badge(
                    containerColor = trumpSuit?.let { suitColor(it) } ?: MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.surface,
                ) {
                    Text(
                        text = trumpText,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val statusText = when (val phase = state.phase) {
                    is TricksGamePhase.GoalSelection -> null
                    is TricksGamePhase.PlayerTurn -> {
                        if (phase.activePlayer == state.myPlayer.id) {
                            stringResource(Res.string.tricks_your_turn)
                        } else {
                            val activeName =
                                state.opponents.firstOrNull {
                                    it.player.id == phase.activePlayer
                                }?.player?.displayName ?: phase.activePlayer.value
                            stringResource(Res.string.tricks_waiting_for_turn, activeName)
                        }
                    }

                    is TricksGamePhase.GameOver -> stringResource(Res.string.tricks_game_over)
                }

                if (statusText != null) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (state.isMyTurn) FontWeight.Bold else FontWeight.Normal,
                        color = if (state.isMyTurn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val myTricksWon = state.completedTricks.count { it.winner == state.myPlayer.id }
                Text(
                    text = stringResource(Res.string.tricks_tricks_won, myTricksWon),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun PlayerGoalsSection(
    playerGoals: PlayerGoalsView,
    goalSlotCount: Int,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    animationDurationScale: Float,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(Res.string.tricks_goal_title),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
        repeat(goalSlotCount) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
            ) {
                val goalStatus = playerGoals.goals.getOrNull(index)
                if (goalStatus != null) {
                    PlayerGoalChip(
                        goalStatus = goalStatus,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        animationDurationScale = animationDurationScale,
                    )
                } else if (index == 0 && playerGoals.goals.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.tricks_no_goals),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerGoalChip(
    goalStatus: PlayerGoalStatus,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    animationDurationScale: Float,
) {
    val goal = goalStatus.goal
    val description = when (goal) {
        is TricksGoal.CaptureCard -> null
        is TricksGoal.TricksWon -> {
            val resource = when (goal.comparison) {
                TricksCountComparison.Exactly -> Res.string.tricks_goal_tricks_exactly
                TricksCountComparison.FewerThan -> Res.string.tricks_goal_tricks_fewer_than
                TricksCountComparison.MoreThan -> Res.string.tricks_goal_tricks_more_than
            }
            stringResource(resource, goal.count)
        }
    }
    val status = when (goalStatus.achieved) {
        true -> stringResource(Res.string.tricks_goal_achieved)
        false -> stringResource(Res.string.tricks_goal_not_achieved)
        null -> null
    }
    Surface(
        modifier = with(sharedTransitionScope) {
            Modifier
                .fillMaxWidth()
                .sharedElement(
                    sharedContentState = rememberSharedContentState(goalTransitionKey(goal)),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = scaledBoundsTransform(animationDurationScale),
                )
        },
        shape = RoundedCornerShape(6.dp),
        color = when (goalStatus.achieved) {
            true -> MaterialTheme.colorScheme.primaryContainer
            false -> MaterialTheme.colorScheme.errorContainer
            null -> MaterialTheme.colorScheme.surface
        },
    ) {
        if (goal is TricksGoal.CaptureCard) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.tricks_goal_capture_card_prefix),
                    style = MaterialTheme.typography.bodySmall,
                )
                CaptureGoalCard(goal.card.suit, goal.card.rank, small = true)
                if (status != null) {
                    Text("·", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = description.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (status != null) {
                    Text("· $status", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun CaptureGoalCard(suit: Suit, rank: Rank, small: Boolean = false) {
    val color = suitColor(suit)
    Surface(
        modifier = Modifier.size(
            width = if (small) 20.dp else 28.dp,
            height = if (small) 26.dp else 36.dp,
        ),
        shape = RoundedCornerShape(5.dp),
        color = if (small) MaterialTheme.colorScheme.surface else color.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, if (small) color else color.copy(alpha = 0.75f)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = rank.value.toString(),
                    color = if (small) MaterialTheme.colorScheme.onSurface else color,
                    fontSize = if (small) 11.sp else 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
        }
    }
}

@Composable
internal fun OpponentsSection(
    state: TricksPlayerViewState,
    cardTracker: TricksCardTracker,
    sharedTransitionScope: SharedTransitionScope,
    goalAnimatedVisibilityScope: AnimatedVisibilityScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    animationDurationScale: Float,
) {
    val playerCount = state.playerGoals.size
    val assignedGoalCount = state.playerGoals.sumOf { it.goals.size }
    val totalGoalCount = state.availableGoals.size + assignedGoalCount
    val goalSlotCount = maxOf(
        state.playerGoals.maxOfOrNull { it.goals.size } ?: 0,
        if (playerCount == 0) 0 else (totalGoalCount + playerCount - 1) / playerCount,
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier.height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.playerGoals.forEach { playerGoals ->
                    val player = playerGoals.player
                    val isViewedPlayer = player.id == state.myPlayer.id
                    val opponent = state.opponents.firstOrNull { it.player.id == player.id }
                    val phase = state.phase
                    val isActivePlayer = phase is TricksGamePhase.PlayerTurn && phase.activePlayer == player.id
                    val tricksWon = opponent?.tricksWon
                        ?: state.completedTricks.count { it.winner == player.id }

                    Surface(
                        modifier = Modifier
                            .width(240.dp)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(8.dp),
                        color = if (isActivePlayer) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            width = if (isActivePlayer) 2.dp else 1.dp,
                            color = if (isActivePlayer) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = player.displayName,
                                    fontWeight = if (isActivePlayer) FontWeight.Bold else FontWeight.Medium,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = stringResource(Res.string.tricks_tricks_won, tricksWon),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            PlayerGoalsSection(
                                playerGoals = playerGoals,
                                goalSlotCount = goalSlotCount,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = goalAnimatedVisibilityScope,
                                animationDurationScale = animationDurationScale,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            if (!isViewedPlayer && opponent != null) {
                                OpponentMiniHand(
                                    playerId = player.id,
                                    cardCount = opponent.cardCount,
                                    cardTracker = cardTracker,
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    animationDurationScale = animationDurationScale,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpponentMiniHand(
    playerId: TricksPlayerId,
    cardCount: Int,
    cardTracker: TricksCardTracker,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    animationDurationScale: Float,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.height(26.dp),
        horizontalArrangement = Arrangement.spacedBy((-11).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until cardCount) {
            val token = cardTracker.tokenForHandCard(playerId, i)
            key(token) {
                with(sharedTransitionScope) {
                    TricksCardView(
                        card = null,
                        modifier = Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState(token),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = scaledBoundsTransform(animationDurationScale),
                        ),
                        isFaceUp = false,
                        width = 18.dp,
                        height = 26.dp,
                    )
                }
            }
        }
    }
}
