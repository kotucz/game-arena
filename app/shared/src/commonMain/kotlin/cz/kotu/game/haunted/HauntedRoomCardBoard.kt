package cz.kotu.game.haunted

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cz.kotu.game.haunted.model.HauntedGameState
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.RoomCard
import cz.kotu.game.haunted.model.RoomCardFind
import cz.kotu.game.haunted.model.RoomCardPointer
import cz.kotu.game.haunted.model.RoomCardSet
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.haunted_curse
import gamearena.app.shared.generated.resources.haunted_gem
import gamearena.app.shared.generated.resources.haunted_room_card_board
import gamearena.app.shared.generated.resources.haunted_room_card_hidden_accessibility
import gamearena.app.shared.generated.resources.haunted_room_card_revealed_accessibility
import gamearena.app.shared.generated.resources.haunted_room_card_set_header
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HauntedRoomCardBoard(
    gameState: HauntedGameState,
    playerId: HauntedPlayerId,
    modifier: Modifier = Modifier,
) {
    val cardsBySet = RoomCard.all()
        .sortedWith(compareBy({ it.set.ordinal }, { it.pointer.ordinal }))
        .groupBy(RoomCard::set)
    val revealedCardIds = gameState.rooms.mapNotNull { room ->
        gameState.revealedRoomCard(playerId, room)?.id
    }.toSet()

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(Res.string.haunted_room_card_board),
            style = MaterialTheme.typography.labelMedium,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.haunted_room_card_set_header),
                modifier = Modifier.weight(0.65f),
                style = MaterialTheme.typography.labelSmall,
            )
            RoomCardPointer.entries.sortedBy { it.ordinal }.forEach { pointer ->
                Icon(
                    imageVector = pointer.icon,
                    contentDescription = pointer.name,
                    modifier = Modifier
                        .weight(1f)
                        .padding(2.dp)
                        .rotate(if (pointer == RoomCardPointer.MIRROR) 90f else 0f),
                )
            }
        }
        RoomCardSet.entries.sortedBy { it.ordinal }.forEach { set ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = set.name,
                    modifier = Modifier.weight(0.65f),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                )
                RoomCardPointer.entries.sortedBy { it.ordinal }.forEach { pointer ->
                    val card = cardsBySet.getValue(set).first { it.pointer == pointer }
                    val isRevealed = card.id in revealedCardIds
                    val findLabel = stringResource(
                        when (card.find) {
                            RoomCardFind.GEM -> Res.string.haunted_gem
                            RoomCardFind.CURSE -> Res.string.haunted_curse
                        },
                    )
                    val accessibilityLabel = stringResource(
                        if (isRevealed) Res.string.haunted_room_card_revealed_accessibility
                        else Res.string.haunted_room_card_hidden_accessibility,
                        card.set.name,
                        card.pointer.name,
                        findLabel,
                    )

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .padding(1.dp)
                            .semantics { contentDescription = accessibilityLabel },
                        shape = RoundedCornerShape(4.dp),
                        color = if (isRevealed) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            RoomCardFindIcon(
                                find = card.find,
                                contentDescription = null,
                            )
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
