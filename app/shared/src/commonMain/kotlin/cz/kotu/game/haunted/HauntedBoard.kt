package cz.kotu.game.haunted

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HallwayOrientation
import cz.kotu.game.haunted.model.HauntedGameState

@Composable
internal fun HauntedBoard(
    gameState: HauntedGameState,
    modifier: Modifier = Modifier,
) {
    val corridorColor = MaterialTheme.colorScheme.tertiaryContainer
    val rooms = gameState.rooms.associateBy { it.row to it.col }
    val hallways = gameState.hallways.associateBy { Triple(it.orientation, it.row, it.col) }

    Column(modifier = modifier) {
        for (row in 0 until GridCoord.GRID_SIZE) {
            Row(modifier = Modifier.weight(1f)) {
                for (col in 0 until GridCoord.GRID_SIZE) {
                    val room = rooms.getValue(row to col)
                    HauntedRoom(room, Modifier.weight(1f).fillMaxHeight())
                    if (col < GridCoord.GRID_SIZE - 1) {
                        val hallway = hallways.getValue(Triple(HallwayOrientation.VERTICAL, row, col))
                        val color = when {
                            hallway.isBlocked -> MaterialTheme.colorScheme.errorContainer
                            hallway.pieces.isNotEmpty() -> MaterialTheme.colorScheme.secondaryContainer
                            else -> corridorColor
                        }
                        Corridor(Modifier.weight(CORRIDOR_WEIGHT).fillMaxHeight(), color)
                    }
                }
            }
            if (row < GridCoord.GRID_SIZE - 1) {
                Row(modifier = Modifier.weight(CORRIDOR_WEIGHT)) {
                    for (col in 0 until GridCoord.GRID_SIZE) {
                        val hallway = hallways.getValue(Triple(HallwayOrientation.HORIZONTAL, row, col))
                        val color = when {
                            hallway.isBlocked -> MaterialTheme.colorScheme.errorContainer
                            hallway.pieces.isNotEmpty() -> MaterialTheme.colorScheme.secondaryContainer
                            else -> corridorColor
                        }
                        Corridor(Modifier.weight(1f).fillMaxHeight(), color)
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
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "${room.row + 1}.${room.col + 1}",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun Corridor(
    modifier: Modifier,
    color: Color,
) {
    Box(modifier = modifier.background(color))
}

private const val CORRIDOR_WEIGHT = 0.18f
