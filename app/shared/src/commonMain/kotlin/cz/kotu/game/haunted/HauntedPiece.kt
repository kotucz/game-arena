package cz.kotu.game.haunted

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.kotu.game.haunted.model.PieceStrength
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.haunted_placed_piece_accessibility
import gamearena.app.shared.generated.resources.haunted_supply_piece_accessibility
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HauntedPiece(
    piece: PieceStrength,
    modifier: Modifier = Modifier,
    ownerColor: Color? = null,
    selected: Boolean = false,
    onSelectedChange: ((Boolean) -> Unit)? = null,
    enabled: Boolean = true,
    compact: Boolean = false,
    placed: Boolean = false,
) {
    val contentDescription = if (placed) {
        stringResource(Res.string.haunted_placed_piece_accessibility, piece.value)
    } else {
        stringResource(
            Res.string.haunted_supply_piece_accessibility,
            piece.value,
        )
    }
    val chipModifier = if (onSelectedChange != null) {
        modifier.toggleable(
            value = selected,
            enabled = enabled,
            role = Role.Checkbox,
            onValueChange = onSelectedChange,
        )
    } else {
        modifier
    }
    Surface(
        modifier = chipModifier
            .semantics {
                this.contentDescription = contentDescription
            },
        shape = RoundedCornerShape(if (compact) 6.dp else 8.dp),
        // Unselected pieces are filled with their owner's player color (as
        // placed pieces are tinted on the board); selection keeps its
        // primary-container highlight so it stays easy to spot.
        color = when {
            selected -> MaterialTheme.colorScheme.primaryContainer
            ownerColor != null -> ownerColor
            else -> MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = when {
                selected -> MaterialTheme.colorScheme.primary
                ownerColor != null -> ownerColor
                else -> MaterialTheme.colorScheme.outline
            },
        ),
    ) {
        Text(
            text = piece.value.toString(),
            color = when {
                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                ownerColor != null -> if (ownerColor.luminance() > 0.6f) Color.Black else Color.White
                else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.padding(
                horizontal = when {
                    placed -> 3.dp
                    compact -> 8.dp
                    else -> 12.dp
                },
                vertical = when {
                    placed -> 0.dp
                    compact -> 4.dp
                    else -> 8.dp
                },
            ),
            style = when {
                placed -> MaterialTheme.typography.labelSmall
                compact -> MaterialTheme.typography.bodySmall
                else -> MaterialTheme.typography.bodyMedium
            },
            fontWeight = FontWeight.Bold,
        )
    }
}
