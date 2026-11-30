package cz.kotu.game.tricks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cz.kotu.game.tricks.model.PlayerGoalStatus
import cz.kotu.game.tricks.model.PlayerGoalsView
import cz.kotu.game.tricks.model.TricksGamePhase
import cz.kotu.game.tricks.model.TricksGoal
import cz.kotu.game.tricks.model.TricksPlayerId
import cz.kotu.game.tricks.model.TricksPlayerViewState
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

private data class GoalPresentationState(
    val availableGoals: List<TricksGoal>,
    val assignedGoals: Map<TricksPlayerId, List<TricksGoal>>,
    val selectionPhase: TricksGamePhase.GoalSelection?,
)

/**
 * @param animationDurationScale multiplier for animation durations; values above 1 slow them down for debugging.
 */
@Composable
fun TricksPlayerScreen(
    viewModel: TricksPlayerViewModel,
    modifier: Modifier = Modifier,
    animationDurationScale: Float = 1f,
) {
    require(animationDurationScale.isFinite() && animationDurationScale >= 1f) {
        "animationDurationScale must be finite and at least 1"
    }

    val viewState by viewModel.viewState.collectAsState()
    val errorMessage = viewModel.errorMessage
    var lastAvailableState by remember { mutableStateOf<TricksPlayerViewState?>(null) }
    LaunchedEffect(viewState) {
        if (viewState != null) lastAvailableState = viewState
    }
    val state = viewState ?: lastAvailableState

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        if (state == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Loading game state…", style = MaterialTheme.typography.bodyLarge)
            }
            return@Surface
        }

        SharedTransitionLayout {
            val sharedTransitionScope = this
            val cardTracker = remember(state.myPlayer.id) { TricksCardTracker() }
            cardTracker.sync(state.completedTricks.size, state.currentTrick.plays.size)

            var previousState by remember(state.myPlayer.id) { mutableStateOf(state) }
            var displayedState by remember(state.myPlayer.id) { mutableStateOf(state) }
            LaunchedEffect(state) {
                val oldState = previousState
                previousState = state

                val justCompletedTrick = state.completedTricks.lastOrNull()?.takeIf { completed ->
                    state.currentTrick.plays.isEmpty() &&
                            completed !in oldState.completedTricks
                }
                if (justCompletedTrick != null) {
                    displayedState = state.copy(
                        currentTrick = justCompletedTrick.trick,
                        completedTricks = oldState.completedTricks,
                    )
                    delay(animationDurationMillis(750, animationDurationScale).milliseconds)
                    displayedState = state
                } else {
                    displayedState = state
                }
            }
            val state = displayedState
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HeaderSection(state = state)

                val currentGoalPresentation = GoalPresentationState(
                    availableGoals = state.availableGoals,
                    assignedGoals = state.playerGoals.associate { playerGoals ->
                        playerGoals.player.id to playerGoals.goals.map { it.goal }
                    },
                    selectionPhase = state.phase as? TricksGamePhase.GoalSelection,
                )
                AnimatedContent(
                    targetState = currentGoalPresentation,
                    transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                    label = "goal assignment",
                ) { goalPresentation ->
                    val goalAnimatedVisibilityScope = this
                    val goalState = state.copy(
                        availableGoals = goalPresentation.availableGoals,
                        phase = goalPresentation.selectionPhase ?: state.phase,
                        playerGoals = state.playerGoals.map { currentPlayerGoals ->
                            PlayerGoalsView(
                                player = currentPlayerGoals.player,
                                goals = goalPresentation.assignedGoals[currentPlayerGoals.player.id]
                                    .orEmpty()
                                    .map { goal ->
                                        PlayerGoalStatus(
                                            goal = goal,
                                            achieved = currentPlayerGoals.goals
                                                .firstOrNull { it.goal == goal }
                                                ?.achieved,
                                        )
                                    },
                            )
                        },
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GoalSelectionSection(
                            state = goalState,
                            actionInProgress = viewModel.actionInProgress ||
                                    goalPresentation != currentGoalPresentation,
                            onSelectGoal = viewModel::chooseGoal,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = goalAnimatedVisibilityScope,
                            animationDurationScale = animationDurationScale,
                        )

                        if (state.opponents.isNotEmpty()) {
                            AnimatedContent(
                                targetState = state.opponents,
                                transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                                label = "opponent cards",
                            ) { opponents ->
                                OpponentsSection(
                                    state = goalState.copy(opponents = opponents),
                                    cardTracker = cardTracker,
                                    sharedTransitionScope = sharedTransitionScope,
                                    goalAnimatedVisibilityScope = goalAnimatedVisibilityScope,
                                    animatedVisibilityScope = this,
                                    animationDurationScale = animationDurationScale,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                TricksFeedSection(
                    state = state,
                    cardTracker = cardTracker,
                    sharedTransitionScope = sharedTransitionScope,
                    animationDurationScale = animationDurationScale,
                    modifier = Modifier.weight(1f),
                )

                if (errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = errorMessage,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(onClick = viewModel::clearError) {
                                Text("Dismiss", color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                    }
                }

                HorizontalDivider()

                AnimatedContent(
                    targetState = state.myHand,
                    transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                    label = "player hand cards",
                ) { myHand ->
                    PlayerHandSection(
                        state = state.copy(myHand = myHand),
                        cardTracker = cardTracker,
                        actionInProgress = viewModel.actionInProgress,
                        onCardClick = viewModel::playCard,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = this,
                        animationDurationScale = animationDurationScale,
                    )
                }
            }
        }
    }
}
