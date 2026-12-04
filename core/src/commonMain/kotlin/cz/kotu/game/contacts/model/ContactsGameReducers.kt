package cz.kotu.game.contacts.model

import cz.kotu.game.contacts.model.ContactsGameState.GamePhase.GameOver
import cz.kotu.game.contacts.model.ContactsGameState.GamePhase.ResolveMultiConnect
import cz.kotu.game.contacts.model.ContactsGameState.GamePhase.StandardTurn

internal fun ContactsGameState.applyAction(
    playerId: ContactsBoardState.PlayerId,
    actionType: ContactsBoardState.ActionType,
    playerContacts: Set<ContactsBoardState.ContactId>,
    otherContacts: Set<ContactsBoardState.ContactId>,
    addRichGameLog: (LogBuilder.() -> Unit) -> Unit,
): ContactsGameState {
    when (gamePhase) {
        is StandardTurn -> {
            when (actionType) {
                ContactsBoardState.ActionType.StandardConnect,
                ContactsBoardState.ActionType.AddHint,
                ContactsBoardState.ActionType.MyDoubleConnect,
                ContactsBoardState.ActionType.SoloConnectRest,
                ContactsBoardState.ActionType.FinishReds,
                ContactsBoardState.ActionType.DoubleConnect,
                ContactsBoardState.ActionType.TripleConnect,
                    -> {
                    // TODO verify player is active

                    val result = board.applyActionIds(playerId, actionType, playerContacts, otherContacts)
                    addRichGameLog(result.logBuilder)
                    return copy(
                        board = result.state,
                        gamePhase = nextGamePhase(newBoard = result.state, result.next),
                    )
                }

                ContactsBoardState.ActionType.ResolveMultiConnect -> throw InvalidActionException("Not in ResolveMultiConnect phase")
            }
        }

        is ResolveMultiConnect -> {
            when (actionType) {
                ContactsBoardState.ActionType.ResolveMultiConnect -> {
                    val result =
                        board.handleResolveMultiConnect(playerId, playerContacts.single(), gamePhase.resolveMultiConnect)
                    addRichGameLog(result.logBuilder)
                    return copy(
                        board = result.state,
                        gamePhase = nextGamePhase(result.state, result.next),
                    )
                }

                else -> throw InvalidActionException("Only ResolveMultiConnect")
            }
        }

        is GameOver -> {
            throw InvalidActionException("Game is over - no actions")
        }
    }
}

private fun ContactsGameState.nextGamePhase(
    newBoard: ContactsBoardState,
    next: Next,
): ContactsGameState.GamePhase {
    return when (next) {
        is Next.EndOfTurn -> {
            nextPhase(newBoard, afterPlayerId = next.playerId)
        }

        is Next.ResolveMultiConnect -> {
            ResolveMultiConnect(
                resolveMultiConnect = next.resolveMultiConnect,
            )
        }

        is Next.GameOver -> {
            GameOver(reason = next.reason)
        }
    }
}

private fun ContactsGameState.nextPhase(
    newBoard: ContactsBoardState,
    afterPlayerId: ContactsBoardState.PlayerId,
): ContactsGameState.GamePhase {
    val playerIds = players
    val afterIndex = playerIds.indexOf(afterPlayerId)
    check(afterIndex >= 0) { "Player ${afterPlayerId.value} is missing from the Contacts roster" }
    for (i in players.indices) {
        val playerId = players[(afterIndex + 1 + i) % players.size]
        if (newBoard.hasUnsolvedContacts(playerId)) {
            return StandardTurn(playerId)
        }
    }
    return GameOver(reason = ContactsGameOverReason.AllContactsSolved)
}