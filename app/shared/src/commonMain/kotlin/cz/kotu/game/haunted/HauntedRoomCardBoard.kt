package cz.kotu.game.haunted

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedPlayerViewState
import cz.kotu.game.haunted.model.RoomCard
import cz.kotu.game.haunted.model.RoomCardFind
import cz.kotu.game.haunted.model.RoomCardPointer
import cz.kotu.game.haunted.model.RoomCardSet
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.haunted_curse
import gamearena.app.shared.generated.resources.haunted_gem
import gamearena.app.shared.generated.resources.haunted_room_card_board
import gamearena.app.shared.generated.resources.haunted_room_card_hidden_accessibility
import gamearena.app.shared.generated.resources.haunted_room_card_move_row_down
import gamearena.app.shared.generated.resources.haunted_room_card_move_row_up
import gamearena.app.shared.generated.resources.haunted_room_card_reorder_row
import gamearena.app.shared.generated.resources.haunted_room_card_revealed_accessibility
import gamearena.app.shared.generated.resources.haunted_room_card_room_identifier
import gamearena.app.shared.generated.resources.haunted_room_card_set_header
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
internal fun HauntedRoomCardBoard(
    viewState: HauntedPlayerViewState,
    rowOrder: List<RoomCardSet>,
    onMoveRow: (RoomCardSet, Int) -> Unit,
    modifier: Modifier = Modifier,
    showFullBoard: Boolean = false,
    highlightedCardId: String? = null,
    onHoverCard: (RoomCard?, GridCoord?) -> Unit = { _, _ -> },
) {
    val cardsBySet = RoomCard.all()
        .sortedWith(compareBy({ it.set.ordinal }, { it.pointer.ordinal }))
        .groupBy(RoomCard::set)
    val revealedRoomsByCardId = viewState.displayedRoomCards(showFullBoard).entries.associate { (room, card) ->
        card.id to room
    }
    val pointers = RoomCardPointer.entries.sortedBy { it.ordinal }
    val latestRowOrder = rememberUpdatedState(rowOrder)
    val latestOnMoveRow = rememberUpdatedState(onMoveRow)
    val moveRowUpLabel = stringResource(Res.string.haunted_room_card_move_row_up)
    val moveRowDownLabel = stringResource(Res.string.haunted_room_card_move_row_down)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(Res.string.haunted_room_card_board),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            val labelWidth = minOf(48.dp, maxWidth * 0.25f)
            val cardSize = minOf(
                (maxWidth - labelWidth).coerceAtLeast(0.dp) / pointers.size.toFloat(),
                maxHeight / (rowOrder.size + 1).toFloat(),
            )

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.width(labelWidth).height(cardSize),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(Res.string.haunted_room_card_set_header),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    pointers.forEach { pointer ->
                        Box(
                            modifier = Modifier.size(cardSize),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = pointer.icon,
                                contentDescription = pointer.name,
                                modifier = Modifier
                                    .size(minOf(24.dp, cardSize * 0.6f))
                                    .rotate(if (pointer == RoomCardPointer.MIRROR) 90f else 0f),
                            )
                        }
                    }
                }
                rowOrder.forEachIndexed { rowIndex, set ->
                    key(set) {
                        val rowDescription = stringResource(
                            Res.string.haunted_room_card_reorder_row,
                            set.name,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(cardSize)
                                .pointerInput(set, cardSize) {
                                    var dragStartIndex = 0
                                    var dragDistance = 0f
                                    var lastTargetIndex = 0

                                    detectDragGestures(
                                        onDragStart = {
                                            dragStartIndex = latestRowOrder.value.indexOf(set)
                                            dragDistance = 0f
                                            lastTargetIndex = dragStartIndex
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragDistance += dragAmount.y
                                            if (size.height > 0 && dragStartIndex >= 0) {
                                                val targetIndex = (
                                                        dragStartIndex + (dragDistance / size.height).roundToInt()
                                                        ).coerceIn(0, latestRowOrder.value.lastIndex)
                                                if (targetIndex != lastTargetIndex) {
                                                    latestOnMoveRow.value(set, targetIndex)
                                                    lastTargetIndex = targetIndex
                                                }
                                            }
                                        },
                                    )
                                }
                                .semantics {
                                    contentDescription = rowDescription
                                    customActions = buildList {
                                        if (rowIndex > 0) {
                                            add(
                                                CustomAccessibilityAction(moveRowUpLabel) {
                                                    onMoveRow(set, rowIndex - 1)
                                                    true
                                                },
                                            )
                                        }
                                        if (rowIndex < rowOrder.lastIndex) {
                                            add(
                                                CustomAccessibilityAction(moveRowDownLabel) {
                                                    onMoveRow(set, rowIndex + 1)
                                                    true
                                                },
                                            )
                                        }
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.width(labelWidth).height(cardSize),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = set.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.DragHandle,
                                        contentDescription = null,
                                        modifier = Modifier.size(minOf(14.dp, cardSize * 0.55f)),
                                    )
                                }
                            }
                            pointers.forEach { pointer ->
                                val card = cardsBySet.getValue(set).first { it.pointer == pointer }
                                val revealedRoom = revealedRoomsByCardId[card.id]
                                val findLabel = stringResource(
                                    when (card.find) {
                                        RoomCardFind.GEM -> Res.string.haunted_gem
                                        RoomCardFind.CURSE -> Res.string.haunted_curse
                                    },
                                )
                                val accessibilityLabel = if (revealedRoom == null) {
                                    stringResource(
                                        Res.string.haunted_room_card_hidden_accessibility,
                                        card.set.name,
                                        card.pointer.name,
                                        findLabel,
                                    )
                                } else {
                                    stringResource(
                                        Res.string.haunted_room_card_revealed_accessibility,
                                        card.set.name,
                                        card.pointer.name,
                                        revealedRoom.row + 1,
                                        revealedRoom.col + 1,
                                        findLabel,
                                    )
                                }

                                val cardInteractionSource = remember { MutableInteractionSource() }
                                val isCardHovered by cardInteractionSource.collectIsHoveredAsState()
                                LaunchedEffect(isCardHovered, revealedRoom) {
                                    if (isCardHovered && revealedRoom != null) {
                                        onHoverCard(card, revealedRoom)
                                    } else if (!isCardHovered && highlightedCardId == card.id) {
                                        onHoverCard(null, null)
                                    }
                                }
                                val isPrimaryHighlighted = card.id == highlightedCardId

                                Surface(
                                    modifier = Modifier
                                        .size(cardSize)
                                        .padding(2.dp)
                                        .hoverable(cardInteractionSource)
                                        .semantics { contentDescription = accessibilityLabel },
                                    shape = RoundedCornerShape(4.dp),
                                    color = if (revealedRoom != null) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = if (isPrimaryHighlighted) {
                                        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    } else {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    },
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        RoomCardFindIcon(
                                            find = card.find,
                                            contentDescription = null,
                                            modifier = Modifier.size(
                                                minOf(20.dp, (cardSize - 16.dp).coerceAtLeast(0.dp)),
                                            ),
                                        )
                                        if (revealedRoom != null) {
                                            Text(
                                                text = stringResource(
                                                    Res.string.haunted_room_card_room_identifier,
                                                    revealedRoom.row + 1,
                                                    revealedRoom.col + 1,
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Clip,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal val RoomCardPointer.icon: ImageVector
    get() = when (this) {
        RoomCardPointer.DIAGONAL -> Icons.AutoMirrored.Filled.CallMade
        RoomCardPointer.QUADRANT -> Icons.Filled.GridView
        RoomCardPointer.CLOCKWISE -> Icons.AutoMirrored.Filled.RotateRight
        RoomCardPointer.MIRROR -> Icons.Filled.Flip
    }

@Composable
internal fun RoomCardFindIcon(
    find: RoomCardFind,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    when (find) {
        RoomCardFind.GEM -> Icon(
            imageVector = Icons.Filled.Diamond,
            contentDescription = contentDescription,
            modifier = modifier,
            tint = find.tint,
        )

        RoomCardFind.CURSE -> Icon(
            imageVector = HauntedSkullIcon,
            contentDescription = contentDescription,
            modifier = modifier,
            tint = find.tint,
        )
    }
}

internal val RoomCardFind.tint
    @Composable get() = when (this) {
        RoomCardFind.GEM -> MaterialTheme.colorScheme.tertiary
        RoomCardFind.CURSE -> MaterialTheme.colorScheme.error
    }
