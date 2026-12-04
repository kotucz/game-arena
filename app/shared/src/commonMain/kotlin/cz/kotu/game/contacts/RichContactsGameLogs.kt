package cz.kotu.game.contacts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.kotu.game.contacts.model.ContactsBoardState
import cz.kotu.game.contacts.model.ContactsGameDetails
import cz.kotu.game.contacts.model.GameLogEntry
import cz.kotu.game.contacts.model.LogToken
import cz.kotu.game.contacts.model.PlayerViewState
import cz.kotu.game.contacts.model.findContact
import cz.kotu.gamearena.PlayerAvatar
import kotlinx.serialization.json.Json

@Composable
fun RichGameLogItem(
    log: GameLogEntry,
    gameState: PlayerViewState,
    hoveredLogs: MutableState<List<LogToken>>,
    gameDetails: ContactsGameDetails? = null,
) {
    Row {
        // TODO move parsing from UI
        val logTokens: List<LogToken>? = remember(log.text) {
            runCatching {
                Json.decodeFromString<List<LogToken>>(log.text)
            }.getOrNull()
        }
        if (logTokens != null) {
            val interactionSource = remember { MutableInteractionSource() }
            val isHovered by interactionSource.collectIsHoveredAsState()

            LaunchedEffect(isHovered) {
                if (isHovered) {
                    hoveredLogs.value = hoveredLogs.value.plus(logTokens)
                } else {
                    hoveredLogs.value = hoveredLogs.value.minus(logTokens)
                }
            }

            FlowRow(
                modifier = Modifier.weight(1f).clickable(
                    interactionSource = interactionSource,
                    onClick = {},
                ),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                logTokens.forEach { token ->
                    when (token) {
                        is LogToken.Contact -> {
                            // logs may be loaded but game state not
                            val contact = gameState.findContact(token.contactId)
                            val value = contact?.value
                            Text(
                                text = value?.number?.toString() ?: "?",
                                modifier = Modifier.background(
                                    when (value?.type) {
                                        ContactsBoardState.ContactType.Yellow -> Color.Yellow
                                        ContactsBoardState.ContactType.Red -> Color.Red
                                        else -> MaterialTheme.colorScheme.secondaryContainer
                                    },
                                ).padding(horizontal = 4.dp),
                                color = if (value?.type == null) {
                                   MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                   Color.Black
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            contact?.hint?.let { hint ->
                                Text(
                                    text = hint,
                                    modifier = Modifier.background(MaterialTheme.colorScheme.secondaryContainer)
                                        .padding(horizontal = 4.dp),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        is LogToken.Player -> {
                            val profile = gameDetails?.player(token.playerId)
                            val playerIndex = gameState.players.indexOf(token.playerId)
                            val username = profile?.username
                                ?: if (playerIndex >= 0) "Player ${playerIndex + 1}" else "Player"
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                PlayerAvatar(
                                    pictureUrl = profile?.pictureUrl,
                                    username = username,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = username,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        is LogToken.Text -> Text(
                            text = token.text,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                        )
                    }
                }

                Text(
                    text = log.timestamp.formatLocalUi(),
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    textAlign = TextAlign.End,
                )
            }
        } else {
            Text(
                text = log.text,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
            )
        }

    }
}