package cz.kotu.game.haunted

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedGameState
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.PlacedPiece
import cz.kotu.game.haunted.model.RoomCard
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.haunted_connecting
import gamearena.app.shared.generated.resources.haunted_game_over
import gamearena.app.shared.generated.resources.haunted_gameplay_placeholder
import gamearena.app.shared.generated.resources.haunted_inspection_prompt
import gamearena.app.shared.generated.resources.haunted_no_pieces_remaining
import gamearena.app.shared.generated.resources.haunted_other_piece_supplies
import gamearena.app.shared.generated.resources.haunted_pass_turn
import gamearena.app.shared.generated.resources.haunted_piece_supply
import gamearena.app.shared.generated.resources.haunted_player_piece_supply
import gamearena.app.shared.generated.resources.haunted_player_score
import gamearena.app.shared.generated.resources.haunted_player_screen_title
import gamearena.app.shared.generated.resources.haunted_view_full_board
import gamearena.app.shared.generated.resources.haunted_view_known_info
import gamearena.app.shared.generated.resources.haunted_waiting_for_turn
import gamearena.app.shared.generated.resources.haunted_your_turn
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HauntedPlayerScreen(
    player: HauntedLocalPlayer,
    players: List<HauntedLocalPlayer>,
    playerViewModel: HauntedPlayerViewModel,
    playerColors: Map<HauntedPlayerId, Color>,
    modifier: Modifier = Modifier,
) {
    val currentViewState by playerViewModel.viewState.collectAsState()

    if (currentViewState == null) {
        // No state yet: a local facade emits immediately, but a network-backed
        // one has nothing to show until the server sends the first state.
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(Res.string.haunted_connecting))
        }
        return
    }

    val viewState = currentViewState!!
    // Placed pieces fly from the supply row to their hallway slot via Compose
    // shared elements (same approach as flying cards in Tricks): the supply
    // and board are each wrapped in AnimatedContent keyed on the game state,
    // so the outgoing supply chip stays composed during the transition and
    // animates into the incoming hallway piece — no manual position tracking.
    // A piece's shared-element token is stable across the placement (see
    // HauntedPieceTokens.kt), which pairs each chip with the piece it becomes.
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        SharedTransitionLayout {
            val sharedTransitionScope = this
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(Res.string.haunted_player_screen_title, player.displayName),
                    style = MaterialTheme.typography.titleLarge,
                )
                val activePlayerName = players.firstOrNull { it.id == viewState.activePlayerId }
                    ?.displayName ?: viewState.activePlayerId.value
                Box(
                    modifier = Modifier.heightIn(min = 80.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    if (viewState.isGameOver) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.haunted_game_over),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val scores = viewState.scores
                            if (scores != null) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    val pointsPerStrength =
                                        HauntedGameState.supplyPointsPerStrength(viewState.players.size)
                                    players.sortedByDescending { scores[it.id]?.totalPoints ?: 0 }
                                        .forEach { scoredPlayer ->
                                            val score = scores[scoredPlayer.id] ?: return@forEach
                                            val supplyStrength = viewState.supplyOf(scoredPlayer.id)
                                                .sumOf { it.strength.value }
                                            Text(
                                                text = stringResource(
                                                    Res.string.haunted_player_score,
                                                    scoredPlayer.displayName,
                                                    score.gemPoints,
                                                    supplyStrength,
                                                    pointsPerStrength,
                                                    score.totalPoints,
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                }
                            }
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                listOf(true, false).forEachIndexed { index, fullBoard ->
                                    SegmentedButton(
                                        selected = playerViewModel.showFullBoardOnGameOver == fullBoard,
                                        onClick = { playerViewModel.updateShowFullBoardOnGameOver(fullBoard) },
                                        shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (fullBoard) Res.string.haunted_view_full_board
                                                else Res.string.haunted_view_known_info,
                                            ),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    } else if (viewState.isMyTurn) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.haunted_your_turn),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = playerViewModel::passTurn,
                                enabled = !playerViewModel.actionInProgress,
                            ) {
                                Text(stringResource(Res.string.haunted_pass_turn))
                            }
                        }
                    }
                }
                // Piece supply is public information: show every other player's
                // remaining pieces individually, but they are not selectable here.
                val otherPlayers = players.filter { it.id != player.id }
                if (otherPlayers.isNotEmpty()) {
                    Text(
                        text = stringResource(Res.string.haunted_other_piece_supplies),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    otherPlayers.forEach { otherPlayer ->
                        AnimatedContent(
                            targetState = viewState.supplyOf(otherPlayer.id),
                            transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                            label = "haunted opponent piece supply",
                        ) { phaseSupply ->
                            HauntedOtherPlayerSupply(
                                player = otherPlayer,
                                supply = phaseSupply,
                                color = playerColors[otherPlayer.id],
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = this,
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(Res.string.haunted_piece_supply),
                    style = MaterialTheme.typography.bodyMedium,
                )
                key(playerViewModel) {
                    AnimatedContent(
                        targetState = viewState,
                        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                        label = "haunted piece supply",
                    ) { phaseState ->
                        val supplyScope = this
                        val phaseSupply = phaseState.mySupply
                        if (phaseSupply.isEmpty()) {
                            Text(
                                text = stringResource(Res.string.haunted_no_pieces_remaining),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                phaseSupply.forEach { piece ->
                                    val token = hauntedPieceToken(piece)
                                    key(token) {
                                        HauntedPiece(
                                            piece = piece.strength,
                                            ownerColor = player.color.color,
                                            selected = piece in playerViewModel.selectedPieces,
                                            enabled = phaseState.isMyTurn,
                                            onSelectedChange = { selected ->
                                                playerViewModel.setPieceSelected(piece, selected)
                                            },
                                            modifier = with(sharedTransitionScope) {
                                                Modifier.sharedElement(
                                                    sharedContentState = rememberSharedContentState(token),
                                                    animatedVisibilityScope = supplyScope,
                                                    boundsTransform = hauntedPieceBoundsTransform(),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    val boardSize = minOf(maxWidth * 0.65f, maxHeight)
                    val showFullBoard = playerViewModel.showFullBoardOnGameOver
                    var hoveredCard by remember { mutableStateOf<Pair<RoomCard, GridCoord>?>(null) }
                    var hoveredFind by remember { mutableStateOf<Pair<GridCoord, GridCoord>?>(null) }
                    val highlightedSourceRoom = hoveredCard?.second ?: hoveredFind?.first
                    val highlightedTargetRoom = hoveredCard?.let { (card, room) ->
                        card.pointer.targetFrom(room)
                    } ?: hoveredFind?.second
                    val highlightedCardId = hoveredCard?.first?.id ?: hoveredFind?.first?.let { sourceRoom ->
                        viewState.revealedRoomCard(sourceRoom, showFullBoard)?.id
                    }
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        key(playerViewModel) {
                            AnimatedContent(
                                targetState = viewState,
                                transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                                label = "haunted board",
                            ) { phaseState ->
                                HauntedBoard(
                                    viewState = phaseState,
                                    playerColors = playerColors,
                                    selectedHallwayId = playerViewModel.selectedHallwayId,
                                    onSelectHallway = playerViewModel::selectHallway,
                                    onInspectRoom = playerViewModel::inspectRoom,
                                    showFullBoard = showFullBoard,
                                    highlightedSourceRoom = highlightedSourceRoom,
                                    highlightedTargetRoom = highlightedTargetRoom,
                                    onHoverFind = { sourceRoom, targetRoom ->
                                        hoveredFind = if (sourceRoom != null && targetRoom != null) {
                                            sourceRoom to targetRoom
                                        } else {
                                            null
                                        }
                                    },
                                    onHoverRoomCard = { card, room ->
                                        hoveredCard = if (card != null && room != null) card to room else null
                                    },
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = this,
                                    modifier = Modifier.size(boardSize),
                                )
                            }
                        }
                        HauntedRoomCardBoard(
                            viewState = viewState,
                            rowOrder = playerViewModel.roomCardRowOrder,
                            onMoveRow = playerViewModel::moveRoomCardRow,
                            showFullBoard = showFullBoard,
                            highlightedCardId = highlightedCardId,
                            onHoverCard = { card, room ->
                                hoveredCard = if (card != null && room != null) card to room else null
                            },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
                Text(
                    text = playerViewModel.errorMessage ?: if (viewState.isGameOver) {
                        stringResource(Res.string.haunted_game_over)
                    } else if (!viewState.isMyTurn) {
                        stringResource(Res.string.haunted_waiting_for_turn, activePlayerName)
                    } else if (playerViewModel.selectedHallwayId != null) {
                        stringResource(Res.string.haunted_inspection_prompt)
                    } else {
                        stringResource(Res.string.haunted_gameplay_placeholder)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun HauntedOtherPlayerSupply(
    player: HauntedLocalPlayer,
    supply: List<PlacedPiece>,
    color: Color?,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(Res.string.haunted_player_piece_supply, player.displayName),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (supply.isEmpty()) {
            Text(
                text = stringResource(Res.string.haunted_no_pieces_remaining),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                supply.forEach { piece ->
                    val token = hauntedPieceToken(piece)
                    key(token) {
                        HauntedPiece(
                            piece = piece.strength,
                            ownerColor = color,
                            compact = true,
                            modifier = with(sharedTransitionScope) {
                                Modifier.sharedElement(
                                    sharedContentState = rememberSharedContentState(token),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = hauntedPieceBoundsTransform(),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
