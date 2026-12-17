package cz.kotu.game.haunted

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.RoomCard

@Stable
internal class HauntedCrossHighlightState(
    private val roomCardIn: (GridCoord) -> RoomCard?,
) {
    var sourceRoom: GridCoord? by mutableStateOf(null)
        private set
    var targetRoom: GridCoord? by mutableStateOf(null)
        private set
    var cardId: String? by mutableStateOf(null)
        private set

    fun hoverCard(card: RoomCard, room: GridCoord) {
        sourceRoom = room
        targetRoom = card.pointer.targetFrom(room)
        cardId = card.id
    }

    fun hoverFind(source: GridCoord, target: GridCoord) {
        sourceRoom = source
        targetRoom = target
        cardId = roomCardIn(source)?.id
    }

    fun clearCard(card: RoomCard, room: GridCoord) {
        if (sourceRoom == room && cardId == card.id) {
            clear()
        }
    }

    fun clearFind(source: GridCoord, target: GridCoord) {
        if (sourceRoom == source && targetRoom == target) {
            clear()
        }
    }

    private fun clear() {
        sourceRoom = null
        targetRoom = null
        cardId = null
    }
}

@Composable
internal fun rememberHauntedCrossHighlightState(
    roomCardIn: (GridCoord) -> RoomCard?,
): HauntedCrossHighlightState {
    val latestRoomCardIn by rememberUpdatedState(roomCardIn)
    return remember {
        HauntedCrossHighlightState { room -> latestRoomCardIn(room) }
    }
}

@Composable
internal fun Modifier.hauntedCrossHover(
    isHighlighted: Boolean,
    onHoverEnter: () -> Unit,
    onHoverExit: () -> Unit,
    highlightBackground: Color = Color.Unspecified,
    highlightBorder: Color = Color.Unspecified,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val latestOnEnter by rememberUpdatedState(onHoverEnter)
    val latestOnExit by rememberUpdatedState(onHoverExit)
    LaunchedEffect(isHovered) {
        if (isHovered) {
            latestOnEnter()
        } else {
            latestOnExit()
        }
    }
    return this
        .hoverable(interactionSource)
        .then(
            if (isHighlighted && highlightBorder != Color.Unspecified) {
                Modifier
                    .then(
                        if (highlightBackground != Color.Unspecified) {
                            Modifier.background(highlightBackground, RoundedCornerShape(4.dp))
                        } else {
                            Modifier
                        },
                    )
                    .border(1.5.dp, highlightBorder, RoundedCornerShape(4.dp))
            } else {
                Modifier
            },
        )
}
