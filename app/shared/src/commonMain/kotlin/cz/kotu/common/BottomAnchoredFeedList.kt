package cz.kotu.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * A bottom-anchored, chat-like vertical feed list for chronological [items] (oldest first, newest last).
 *
 * - Keeps content anchored at the bottom when shorter than the viewport.
 * - Slides newly added bottom items in from below the viewport edge when at the bottom.
 * - Allows manual scrolling through history when overflowing without auto-follow overriding the user's position.
 */
@Composable
fun <T> BottomAnchoredFeedList(
    items: List<T>,
    itemKey: (T) -> Any,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    itemSpacing: Dp = 8.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    animationDurationMillis: Int = 350,
    animationDurationScale: Float = 1f,
    shouldAnimateItemArrival: (T) -> Boolean = { true },
    itemContent: @Composable LazyItemScope.(item: T, itemModifier: Modifier) -> Unit,
) {
    val headItem = items.lastOrNull()
    val headKey = headItem?.let(itemKey)

    val spacingPx = with(LocalDensity.current) { itemSpacing.toPx() }
    val scaledDurationMillis = (animationDurationMillis * animationDurationScale)
        .roundToInt()
        .coerceAtLeast(1)

    var hasComposed by remember { mutableStateOf(false) }
    var autoFollowEnabled by remember { mutableStateOf(true) }
    var isAnimatingAutoFollow by remember { mutableStateOf(false) }

    val shouldAnimateArrival = remember(headKey) {
        val animate = hasComposed &&
            headItem != null &&
            shouldAnimateItemArrival(headItem) &&
            autoFollowEnabled
        hasComposed = true
        animate
    }

    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress to state.canScrollBackward }
            .collect { (scrolling, canScrollBackward) ->
                if (!isAnimatingAutoFollow) {
                    if (!canScrollBackward) {
                        autoFollowEnabled = true
                    } else if (scrolling) {
                        autoFollowEnabled = false
                    }
                }
            }
    }

    LaunchedEffect(headKey, items.size) {
        if (headKey == null) {
            autoFollowEnabled = true
            return@LaunchedEffect
        }
        if (!autoFollowEnabled) return@LaunchedEffect

        snapshotFlow { state.layoutInfo }
            .first { it.totalItemsCount == items.size && it.visibleItemsInfo.isNotEmpty() }

        if (state.canScrollBackward) {
            isAnimatingAutoFollow = true
            try {
                withContext(
                    object : MotionDurationScale {
                        override val scaleFactor = animationDurationScale
                    },
                ) {
                    state.animateScrollToItem(0)
                }
            } finally {
                isAnimatingAutoFollow = false
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        state = state,
        contentPadding = contentPadding,
        reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(itemSpacing, Alignment.Bottom),
    ) {
        if (headItem != null && headKey != null) {
            item(key = headKey) {
                val itemModifier = Modifier
                    .animateItem(
                        fadeInSpec = null,
                        placementSpec = tween(durationMillis = scaledDurationMillis),
                        fadeOutSpec = null,
                    )
                    .arriveFromBottom(
                        key = headKey,
                        enabled = shouldAnimateArrival,
                        listState = state,
                        spacingPx = spacingPx,
                        durationMillis = scaledDurationMillis,
                    )
                itemContent(headItem, itemModifier)
            }
        }

        if (items.size > 1) {
            val olderCount = items.size - 1
            items(
                count = olderCount,
                key = { reversedIndex ->
                    val item = items[olderCount - 1 - reversedIndex]
                    itemKey(item)
                },
            ) { reversedIndex ->
                val item = items[olderCount - 1 - reversedIndex]
                itemContent(
                    item,
                    Modifier.animateItem(
                        fadeInSpec = null,
                        placementSpec = tween(durationMillis = scaledDurationMillis),
                        fadeOutSpec = null,
                    ),
                )
            }
        }
    }
}

@Composable
private fun Modifier.arriveFromBottom(
    key: Any,
    enabled: Boolean,
    listState: LazyListState,
    spacingPx: Float,
    durationMillis: Int,
): Modifier {
    if (!enabled) return this
    val progress = remember(key) { Animatable(1f) }
    val initialOffsetPx = remember(key) { floatArrayOf(-1f) }
    LaunchedEffect(key) {
        progress.animateTo(0f, tween(durationMillis = durationMillis))
    }
    return this.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                if (initialOffsetPx[0] < 0f) {
                    initialOffsetPx[0] =
                        if (!listState.isScrollInProgress && listState.firstVisibleItemIndex == 0) {
                            (placeable.height + spacingPx - listState.firstVisibleItemScrollOffset)
                                .coerceAtLeast(0f)
                        } else {
                            0f
                        }
                }
                translationY = initialOffsetPx[0] * progress.value
            }
        }
    }
}
