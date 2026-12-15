package cz.kotu.game.haunted

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HallwayOrientation
import cz.kotu.game.haunted.model.HallwaySlot
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.HauntedPlayerViewState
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
    val inspectRoomLabel = stringResource(Res.string.haunted_inspect_room)
    val hallwayActionLabel = stringResource(
        if (selectedHallwayId != null) Res.string.haunted_select_hallway
        else Res.string.haunted_place_piece,
    )

    Column(modifier = modifier) {
        for (row in 0 until GridCoord.GRID_SIZE) {
            Row(modifier = Modifier.weight(1f)) {
                for (col in 0 until GridCoord.GRID_SIZE) {
                    val room = rooms.getValue(row to col)
                    HauntedRoom(
                        room = room,
                        roomCard = viewState.revealedRoomCard(room),
                        knownFinds = viewState.knownRoomFinds(room),
                        canInspect = room in inspectableRooms,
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
                            canSelect = viewState.isMyTurn && hasPieces && !hallway.isBlocked &&
                                    hallway.strengthOf(viewState.playerId) == 0,
                            actionLabel = hallwayActionLabel,
                            onClick = { onSelectHallway(hallway.id) },
                            viewState = viewState,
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
                            canSelect = viewState.isMyTurn && hasPieces && !hallway.isBlocked &&
                                    hallway.strengthOf(viewState.playerId) == 0,
                            actionLabel = hallwayActionLabel,
                            onClick = { onSelectHallway(hallway.id) },
                            viewState = viewState,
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

@Composable
private fun HauntedRoom(
    room: GridCoord,
    roomCard: RoomCard?,
    knownFinds: List<KnownRoomFind>,
    canInspect: Boolean,
    inspectRoomLabel: String,
    onInspectRoom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.clickable(
            enabled = canInspect,
            onClickLabel = inspectRoomLabel,
            role = Role.Button,
            onClick = onInspectRoom,
        ),
        shape = RoundedCornerShape(8.dp),
        color = if (canInspect) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(text = "${room.row + 1}.${room.col + 1}", style = MaterialTheme.typography.labelLarge)
            roomCard?.let { card ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = card.pointer.icon,
                        contentDescription = card.pointer.name,
                        modifier = Modifier.rotate(if (card.pointer == RoomCardPointer.MIRROR) 90f else 0f),
                    )
                    RoomCardFindIcon(
                        find = card.find,
                        contentDescription = stringResource(
                            when (card.find) {
                                RoomCardFind.GEM -> Res.string.haunted_gem
                                RoomCardFind.CURSE -> Res.string.haunted_curse
                            },
                        ),
                    )
                }
                Text(
                    text = stringResource(Res.string.haunted_room_card, card.id),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (knownFinds.isNotEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(Res.string.haunted_room_content),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    knownFinds.forEach { knownFind ->
                        val findLabel = stringResource(
                            when (knownFind.find) {
                                RoomCardFind.GEM -> Res.string.haunted_gem
                                RoomCardFind.CURSE -> Res.string.haunted_curse
                            },
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RoomCardFindIcon(
                                find = knownFind.find,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(
                                    Res.string.haunted_room_find_from,
                                    findLabel,
                                    knownFind.sourceRoom.row + 1,
                                    knownFind.sourceRoom.col + 1,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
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
    canSelect: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    viewState: HauntedPlayerViewState,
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
        if (hallway.pieces.isNotEmpty()) {
            // Placed pieces use the same supply-piece chip style (filled with
            // the owner's player color), but are not selectable.
            if (hallway.orientation == HallwayOrientation.HORIZONTAL) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    hallway.pieces.forEach { piece ->
                        HauntedPlacedPiece(
                            piece = piece,
                            ownerColor = playerColors.getValue(piece.ownerId),
                            viewState = viewState,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    hallway.pieces.forEach { piece ->
                        HauntedPlacedPiece(
                            piece = piece,
                            ownerColor = playerColors.getValue(piece.ownerId),
                            viewState = viewState,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HauntedPlacedPiece(
    piece: PlacedPiece,
    ownerColor: Color,
    viewState: HauntedPlayerViewState,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val sharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(hauntedPlacedPieceToken(viewState, piece)),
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

private const val CORRIDOR_WEIGHT = 0.18f
