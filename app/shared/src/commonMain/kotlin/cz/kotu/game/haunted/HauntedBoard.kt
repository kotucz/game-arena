package cz.kotu.game.haunted

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HallwayOrientation
import cz.kotu.game.haunted.model.HallwaySlot
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.HauntedPlayerViewState
import cz.kotu.game.haunted.model.HauntedRoomAward
import cz.kotu.game.haunted.model.KnownRoomFind
import cz.kotu.game.haunted.model.PlacedPiece
import cz.kotu.game.haunted.model.RoomCard
import cz.kotu.game.haunted.model.RoomCardFind
import cz.kotu.game.haunted.model.RoomCardPointer
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.haunted_curse
import gamearena.app.shared.generated.resources.haunted_gem
import gamearena.app.shared.generated.resources.haunted_inspect_room
import gamearena.app.shared.generated.resources.haunted_place_piece
import gamearena.app.shared.generated.resources.haunted_room_card
import gamearena.app.shared.generated.resources.haunted_room_content
import gamearena.app.shared.generated.resources.haunted_room_find_from
import gamearena.app.shared.generated.resources.haunted_select_hallway
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HauntedBoard(
    viewState: HauntedPlayerViewState,
    playerColors: Map<HauntedPlayerId, Color>,
    selectedHallwayId: String?,
    onSelectHallway: (String) -> Unit,
    onInspectRoom: (GridCoord) -> Unit,
    modifier: Modifier = Modifier,
    showFullBoard: Boolean = false,
    highlightedSourceRoom: GridCoord? = null,
    highlightedTargetRoom: GridCoord? = null,
    onHoverFind: (GridCoord?, GridCoord?) -> Unit = { _, _ -> },
    onHoverRoomCard: (RoomCard?, GridCoord?) -> Unit = { _, _ -> },
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val corridorColor = MaterialTheme.colorScheme.tertiaryContainer
    val rooms = viewState.rooms.associateBy { it.row to it.col }
    val hallways = viewState.hallways.associateBy { Triple(it.orientation, it.row, it.col) }
    val hasPieces = viewState.mySupply.isNotEmpty()
    // Hallway selection is client-only (held by the player ViewModel); the
    // game only sees it when the room inspection commits the whole turn.
    // Only the active player may build and commit a turn.
    val inspectableRooms = if (!viewState.isMyTurn) {
        emptySet()
    } else {
        selectedHallwayId
            ?.let { hallwayId -> viewState.hallways.firstOrNull { it.id == hallwayId } }
            ?.adjacentRooms?.toList()?.toSet()
            .orEmpty()
    }
    val curseLabel = stringResource(Res.string.haunted_curse)
    val inspectRoomLabel = stringResource(Res.string.haunted_inspect_room)
    val hallwayActionLabel = stringResource(
        if (selectedHallwayId != null) Res.string.haunted_select_hallway
        else Res.string.haunted_place_piece,
    )
    fun isHallwayCursed(hallway: HallwaySlot): Boolean =
        hallway.adjacentRooms.toList().any { room ->
            viewState.knownRoomFinds(room, showFullBoard).any { it.find == RoomCardFind.CURSE }
        }

    Column(modifier = modifier) {
        for (row in 0 until GridCoord.GRID_SIZE) {
            Row(modifier = Modifier.weight(1f)) {
                for (col in 0 until GridCoord.GRID_SIZE) {
                    val room = rooms.getValue(row to col)
                    HauntedRoom(
                        room = room,
                        roomCard = viewState.revealedRoomCard(room, showFullBoard),
                        knownFinds = viewState.knownRoomFinds(room, showFullBoard),
                        awards = viewState.roomAwards(room, showFullBoard),
                        playerColors = playerColors,
                        canInspect = room in inspectableRooms,
                        isSourceHighlighted = room == highlightedSourceRoom,
                        highlightedFindSourceRoom = highlightedSourceRoom.takeIf { room == highlightedTargetRoom },
                        onHoverFind = onHoverFind,
                        onHoverRoomCard = onHoverRoomCard,
                        inspectRoomLabel = inspectRoomLabel,
                        onInspectRoom = { onInspectRoom(room) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    if (col < GridCoord.GRID_SIZE - 1) {
                        val hallway = hallways.getValue(Triple(HallwayOrientation.VERTICAL, row, col))
                        val color = when {
                            hallway.isBlocked -> MaterialTheme.colorScheme.errorContainer
                            hallway.id == selectedHallwayId -> MaterialTheme.colorScheme.primaryContainer
                            hallway.pieces.isNotEmpty() -> MaterialTheme.colorScheme.secondaryContainer
                            else -> corridorColor
                        }
                        HallwayCorridor(
                            hallway = hallway,
                            color = color,
                            playerColors = playerColors,
                            isCursed = isHallwayCursed(hallway),
                            curseLabel = curseLabel,
                            canSelect = viewState.isMyTurn && hasPieces && !hallway.isBlocked &&
                                    hallway.strengthOf(viewState.playerId) == 0,
                            actionLabel = hallwayActionLabel,
                            onClick = { onSelectHallway(hallway.id) },
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            modifier = Modifier.weight(CORRIDOR_WEIGHT).fillMaxHeight(),
                        )
                    }
                }
            }
            if (row < GridCoord.GRID_SIZE - 1) {
                Row(modifier = Modifier.weight(CORRIDOR_WEIGHT)) {
                    for (col in 0 until GridCoord.GRID_SIZE) {
                        val hallway = hallways.getValue(Triple(HallwayOrientation.HORIZONTAL, row, col))
                        val color = when {
                            hallway.isBlocked -> MaterialTheme.colorScheme.errorContainer
                            hallway.id == selectedHallwayId -> MaterialTheme.colorScheme.primaryContainer
                            hallway.pieces.isNotEmpty() -> MaterialTheme.colorScheme.secondaryContainer
                            else -> corridorColor
                        }
                        HallwayCorridor(
                            hallway = hallway,
                            color = color,
                            playerColors = playerColors,
                            isCursed = isHallwayCursed(hallway),
                            curseLabel = curseLabel,
                            canSelect = viewState.isMyTurn && hasPieces && !hallway.isBlocked &&
                                    hallway.strengthOf(viewState.playerId) == 0,
                            actionLabel = hallwayActionLabel,
                            onClick = { onSelectHallway(hallway.id) },
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        if (col < GridCoord.GRID_SIZE - 1) {
                            Spacer(modifier = Modifier.weight(CORRIDOR_WEIGHT).fillMaxHeight())
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HauntedRoom(
    room: GridCoord,
    roomCard: RoomCard?,
    knownFinds: List<KnownRoomFind>,
    awards: List<HauntedRoomAward>,
    playerColors: Map<HauntedPlayerId, Color>,
    canInspect: Boolean,
    isSourceHighlighted: Boolean,
    highlightedFindSourceRoom: GridCoord?,
    onHoverFind: (GridCoord?, GridCoord?) -> Unit,
    onHoverRoomCard: (RoomCard?, GridCoord?) -> Unit,
    inspectRoomLabel: String,
    onInspectRoom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gemLabel = stringResource(Res.string.haunted_gem)
    val curseLabel = stringResource(Res.string.haunted_curse)
    val tooltipLines = buildList {
        roomCard?.let { card ->
            add(stringResource(Res.string.haunted_room_card, card.id))
        }
        if (knownFinds.isNotEmpty()) {
            add(stringResource(Res.string.haunted_room_content))
            knownFinds.forEach { knownFind ->
                val findLabel = when (knownFind.find) {
                    RoomCardFind.GEM -> gemLabel
                    RoomCardFind.CURSE -> curseLabel
                }
                add(
                    stringResource(
                        Res.string.haunted_room_find_from,
                        findLabel,
                        knownFind.sourceRoom.row + 1,
                        knownFind.sourceRoom.col + 1,
                    ),
                )
            }
        }
    }

    val roomSurface: @Composable (Modifier) -> Unit = { surfaceModifier ->
        Surface(
            modifier = surfaceModifier.clickable(
                enabled = canInspect,
                onClickLabel = inspectRoomLabel,
                role = Role.Button,
                onClick = onInspectRoom,
            ),
            shape = RoundedCornerShape(8.dp),
            color = if (canInspect) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Text(text = "${room.row + 1}.${room.col + 1}", style = MaterialTheme.typography.labelLarge)
                    Box(
                        modifier = Modifier.height(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        roomCard?.let { card ->
                            val cardInfoInteractionSource = remember { MutableInteractionSource() }
                            val isCardInfoHovered by cardInfoInteractionSource.collectIsHoveredAsState()
                            LaunchedEffect(isCardInfoHovered, card, room) {
                                if (isCardInfoHovered) {
                                    onHoverRoomCard(card, room)
                                } else if (isSourceHighlighted) {
                                    onHoverRoomCard(null, null)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .hoverable(cardInfoInteractionSource)
                                    .then(
                                        if (isSourceHighlighted) {
                                            Modifier
                                                .background(
                                                    MaterialTheme.colorScheme.primaryContainer,
                                                    RoundedCornerShape(4.dp),
                                                )
                                                .border(
                                                    1.5.dp,
                                                    MaterialTheme.colorScheme.primary,
                                                    RoundedCornerShape(4.dp),
                                                )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = card.pointer.icon,
                                    contentDescription = card.pointer.name,
                                    modifier = Modifier.rotate(if (card.pointer == RoomCardPointer.MIRROR) 90f else 0f),
                                )
                                RoomCardFindIcon(
                                    find = card.find,
                                    contentDescription = when (card.find) {
                                        RoomCardFind.GEM -> gemLabel
                                        RoomCardFind.CURSE -> curseLabel
                                    },
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier.height(26.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (knownFinds.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                knownFinds.forEach { knownFind ->
                                    val findInteractionSource = remember { MutableInteractionSource() }
                                    val isFindHovered by findInteractionSource.collectIsHoveredAsState()
                                    LaunchedEffect(isFindHovered, knownFind.sourceRoom, room) {
                                        if (isFindHovered) {
                                            onHoverFind(knownFind.sourceRoom, room)
                                        } else if (highlightedFindSourceRoom == knownFind.sourceRoom) {
                                            onHoverFind(null, null)
                                        }
                                    }
                                    val isFindHighlighted = knownFind.sourceRoom == highlightedFindSourceRoom
                                    Box(
                                        modifier = Modifier
                                            .hoverable(findInteractionSource)
                                            .then(
                                                if (isFindHighlighted) {
                                                    Modifier
                                                        .background(
                                                            MaterialTheme.colorScheme.tertiaryContainer,
                                                            RoundedCornerShape(4.dp),
                                                        )
                                                        .border(
                                                            1.5.dp,
                                                            MaterialTheme.colorScheme.tertiary,
                                                            RoundedCornerShape(4.dp),
                                                        )
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .padding(2.dp),
                                    ) {
                                        RoomCardFindIcon(
                                            find = knownFind.find,
                                            contentDescription = when (knownFind.find) {
                                                RoomCardFind.GEM -> gemLabel
                                                RoomCardFind.CURSE -> curseLabel
                                            },
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                awards.forEach { award ->
                    val edgeAlignment = roomEdgeAlignmentForHallway(room, award.hallwayId) ?: return@forEach
                    val ownerColor = playerColors[award.playerId] ?: MaterialTheme.colorScheme.primary
                    Surface(
                        color = ownerColor,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .align(edgeAlignment)
                            .padding(2.dp),
                    ) {
                        Text(
                            text = award.points.toString(),
                            color = if (ownerColor.luminance() > 0.6f) Color.Black else Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
        }
    }

    Box(modifier = modifier) {
        if (tooltipLines.isEmpty()) {
            roomSurface(Modifier.fillMaxSize())
        } else {
            val tooltipState = rememberTooltipState()
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = {
                    PlainTooltip {
                        Text(tooltipLines.joinToString("\n"))
                    }
                },
                state = tooltipState,
                modifier = Modifier.fillMaxSize(),
            ) {
                roomSurface(Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun HallwayCorridor(
    hallway: HallwaySlot,
    modifier: Modifier,
    color: Color,
    playerColors: Map<HauntedPlayerId, Color>,
    isCursed: Boolean,
    curseLabel: String,
    canSelect: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    Box(
        modifier = modifier
            .background(color)
            .clickable(
                enabled = canSelect,
                onClickLabel = actionLabel,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isCursed || hallway.pieces.isNotEmpty()) {
            val content: @Composable () -> Unit = {
                if (isCursed) {
                    RoomCardFindIcon(
                        find = RoomCardFind.CURSE,
                        contentDescription = curseLabel,
                        modifier = Modifier.size(14.dp),
                    )
                }
                hallway.pieces.forEach { piece ->
                    HauntedPlacedPiece(
                        piece = piece,
                        ownerColor = playerColors.getValue(piece.ownerId),
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
            }
            // Placed pieces use the same supply-piece chip style (filled with
            // the owner's player color), but are not selectable.
            if (hallway.orientation == HallwayOrientation.HORIZONTAL) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    content()
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun HauntedPlacedPiece(
    piece: PlacedPiece,
    ownerColor: Color,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val sharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(hauntedPieceToken(piece)),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = hauntedPieceBoundsTransform(),
            )
        }
    } else {
        Modifier
    }
    HauntedPiece(
        piece = piece.strength,
        ownerColor = ownerColor,
        placed = true,
        modifier = sharedModifier,
    )
}

private fun roomEdgeAlignmentForHallway(room: GridCoord, hallwayId: String): Alignment? = when (hallwayId) {
    "H_${room.row - 1}_${room.col}" -> Alignment.TopCenter
    "H_${room.row}_${room.col}" -> Alignment.BottomCenter
    "V_${room.row}_${room.col - 1}" -> Alignment.CenterStart
    "V_${room.row}_${room.col}" -> Alignment.CenterEnd
    else -> null
}

private const val CORRIDOR_WEIGHT = 0.18f
