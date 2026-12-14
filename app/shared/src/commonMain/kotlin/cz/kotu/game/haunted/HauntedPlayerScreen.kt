package cz.kotu.game.haunted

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.PieceStrength
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.haunted_gameplay_placeholder
import gamearena.app.shared.generated.resources.haunted_inspection_prompt
import gamearena.app.shared.generated.resources.haunted_no_pieces_remaining
import gamearena.app.shared.generated.resources.haunted_other_piece_supplies
import gamearena.app.shared.generated.resources.haunted_piece_supply
import gamearena.app.shared.generated.resources.haunted_player_piece_supply
import gamearena.app.shared.generated.resources.haunted_player_screen_title
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HauntedPlayerScreen(
    player: HauntedLocalPlayer,
    players: List<HauntedLocalPlayer>,
    playerViewModel: HauntedPlayerViewModel,
    playerColors: Map<HauntedPlayerId, Color>,
    modifier: Modifier = Modifier,
) {
    val gameState by playerViewModel.gameState.collectAsState()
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
                    HauntedOtherPlayerSupply(
                        player = otherPlayer,
                        supply = gameState.pieceSupplies[otherPlayer.id].orEmpty(),
                        color = playerColors[otherPlayer.id],
                    )
                }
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
                        HauntedPiece(
                            piece = piece,
                            ownerColor = player.color.color,
                            selected = index in playerViewModel.selectedPieceIndexes,
                            onSelectedChange = { selected ->
                                playerViewModel.setPieceSelected(index, selected)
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
                        selectedHallwayId = playerViewModel.selectedHallwayId,
                        onSelectHallway = playerViewModel::selectHallway,
                        onInspectRoom = playerViewModel::inspectRoom,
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
                text = playerViewModel.errorMessage ?: stringResource(
                    when {
                        playerViewModel.selectedHallwayId != null -> Res.string.haunted_inspection_prompt
                        else -> Res.string.haunted_gameplay_placeholder
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun HauntedOtherPlayerSupply(
    player: HauntedLocalPlayer,
    supply: List<PieceStrength>,
    color: Color?,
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
                    HauntedPiece(piece = piece, ownerColor = color, compact = true)
                }
            }
        }
    }
}
