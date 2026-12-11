package cz.kotu.game.haunted

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedGameState
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.PieceStrength
import cz.kotu.gamearena.AppComponent
import cz.kotu.tools.SideBySideScreens
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.arena_back_to_games
import gamearena.app.shared.generated.resources.arena_one_at_a_time
import gamearena.app.shared.generated.resources.arena_player_screen_layout
import gamearena.app.shared.generated.resources.arena_side_by_side
import gamearena.app.shared.generated.resources.haunted_gameplay_placeholder
import gamearena.app.shared.generated.resources.haunted_inspection_prompt
import gamearena.app.shared.generated.resources.haunted_inspection_waiting
import gamearena.app.shared.generated.resources.haunted_local_title
import gamearena.app.shared.generated.resources.haunted_new_game
import gamearena.app.shared.generated.resources.haunted_no_pieces_remaining
import gamearena.app.shared.generated.resources.haunted_piece_supply
import gamearena.app.shared.generated.resources.haunted_player_count
import gamearena.app.shared.generated.resources.haunted_player_screen_title
import gamearena.app.shared.generated.resources.haunted_supply_piece_accessibility
import gamearena.app.shared.generated.resources.haunted_viewing_as
import org.jetbrains.compose.resources.stringResource

@Composable
fun HauntedMultiPlayerScreen(
    appComponent: AppComponent,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: HauntedMultiPlayerViewModel = viewModel {
        appComponent.hauntedMultiPlayerViewModelFactory()
    }
    val game = viewModel.game
    val selectedPlayerId = viewModel.selectedPlayerId
    val selectedPlayer = game.players.first { it.id == selectedPlayerId }
    val playerColors = game.players.associate { it.id to it.color.color }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onBack) {
                Text(stringResource(Res.string.arena_back_to_games))
            }
            Text(
                text = stringResource(Res.string.haunted_local_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Button(onClick = { viewModel.startNewGame(game.players.size) }) {
                Text(stringResource(Res.string.haunted_new_game))
            }
        }

        Text(stringResource(Res.string.haunted_player_count))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            (HauntedGameState.MIN_PLAYER_COUNT..HauntedGameState.MAX_PLAYER_COUNT).forEachIndexed { index, count ->
                SegmentedButton(
                    selected = count == game.players.size,
                    onClick = { viewModel.startNewGame(count) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = HauntedGameState.MAX_PLAYER_COUNT - HauntedGameState.MIN_PLAYER_COUNT + 1,
                    ),
                ) {
                    Text(count.toString())
                }
            }
        }

        Text(stringResource(Res.string.arena_player_screen_layout))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf(false, true).forEachIndexed { index, sideBySide ->
                SegmentedButton(
                    selected = sideBySide == viewModel.showSideBySide,
                    onClick = { viewModel.updateLayout(sideBySide) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                ) {
                    Text(
                        stringResource(
                            if (sideBySide) Res.string.arena_side_by_side
                            else Res.string.arena_one_at_a_time,
                        ),
                    )
                }
            }
        }

        if (viewModel.showSideBySide) {
            SideBySideScreens(
                items = game.players,
                itemKey = { "${game.generation}:${it.id.value}" },
                modifier = Modifier.weight(1f),
            ) { player ->
                HauntedPlayerPanel(
                    player, game.state, playerColors,
                    onSelectHallway = { hallwayId ->
                        viewModel.selectHallway(player.id, hallwayId)
                    },
                    onInspectRoom = { room, selectedPieces ->
                        viewModel.inspectRoom(player.id, room, selectedPieces)
                    },
                )
            }
        } else {
            Text(stringResource(Res.string.haunted_viewing_as))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                game.players.forEachIndexed { index, player ->
                    SegmentedButton(
                        selected = player.id == selectedPlayerId,
                        onClick = { viewModel.selectPlayer(player.id) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = game.players.size),
                    ) {
                        Text(player.displayName)
                    }
                }
            }

            key(selectedPlayerId) {
                HauntedPlayerPanel(
                    selectedPlayer,
                    game.state,
                    playerColors,
                    onSelectHallway = { hallwayId -> viewModel.selectHallway(selectedPlayer.id, hallwayId) },
                    onInspectRoom = { room, selectedPieces ->
                        viewModel.inspectRoom(selectedPlayer.id, room, selectedPieces)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HauntedPlayerPanel(
    player: HauntedLocalPlayer,
    gameState: HauntedGameState,
    playerColors: Map<HauntedPlayerId, Color>,
    onSelectHallway: (String) -> Unit,
    onInspectRoom: (GridCoord, List<PieceStrength>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pieceSupply = gameState.pieceSupplies.getValue(player.id)
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(Res.string.haunted_player_screen_title, player.displayName),
                style = MaterialTheme.typography.titleLarge,
            )
            // Selected pieces are placed when the room inspection is committed;
            // the selection resets whenever this player's supply changes
            // (e.g. after a successful placement).
            var selectedPieceIndexes by remember(player.id, pieceSupply) {
                mutableStateOf(emptySet<Int>())
            }
            Text(
                text = stringResource(Res.string.haunted_piece_supply),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (pieceSupply.isEmpty()) {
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
                    pieceSupply.forEachIndexed { index, piece ->
                        HauntedSupplyPiece(
                            piece = piece,
                            selected = index in selectedPieceIndexes,
                            onSelectedChange = { selected ->
                                selectedPieceIndexes = if (selected) {
                                    selectedPieceIndexes + index
                                } else {
                                    selectedPieceIndexes - index
                                }
                            },
                        )
                    }
                }
            }
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                val boardSize = minOf(maxWidth * 0.65f, maxHeight)
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HauntedBoard(
                        gameState = gameState,
                        playerId = player.id,
                        playerColors = playerColors,
                        onSelectHallway = onSelectHallway,
                        onInspectRoom = { room ->
                            onInspectRoom(
                                room,
                                selectedPieceIndexes.sorted().map { pieceSupply[it] },
                            )
                        },
                        modifier = Modifier.size(boardSize),
                    )
                    HauntedRoomCardBoard(
                        gameState = gameState,
                        playerId = player.id,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
            Text(
                text = stringResource(
                    when {
                        gameState.pendingRoomInspection?.playerId == player.id -> Res.string.haunted_inspection_prompt
                        gameState.pendingRoomInspection != null -> Res.string.haunted_inspection_waiting
                        else -> Res.string.haunted_gameplay_placeholder
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun HauntedSupplyPiece(
    piece: PieceStrength,
    selected: Boolean,
    onSelectedChange: (Boolean) -> Unit,
) {
    val contentDescription = stringResource(
        Res.string.haunted_supply_piece_accessibility,
        piece.value,
    )
    Surface(
        modifier = Modifier
            .toggleable(
                value = selected,
                role = Role.Checkbox,
                onValueChange = onSelectedChange,
            )
            .semantics {
                this.contentDescription = contentDescription
            },
        shape = RoundedCornerShape(8.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
    ) {
        Text(
            text = piece.value.toString(),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}