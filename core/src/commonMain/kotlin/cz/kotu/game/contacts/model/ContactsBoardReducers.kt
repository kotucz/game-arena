package cz.kotu.game.contacts.model

// Reducers and action executors operating on immutable ContactsBoardState

fun ContactsBoardState.handleAddHint(
    playerId: ContactsBoardState.PlayerId,
    playerContacts: Set<ContactsBoardState.Contact>,
): ActionExecutionResult.Success {
    if (playerContacts.size != 1) throw InvalidActionException("Invalid number of selected contacts")
    val playerContact = playerContacts.single()
    if (!isOwnedBy(
            playerId,
            playerContact,
        )
    ) throw InvalidActionException("Player does not own the selected contact")
    if (isSolved(playerContact)) throw InvalidActionException("Selected contact is already solved")
    if (!hasAvailableHintBonus(playerId)) throw InvalidActionException("No Hint bonus available")
    val newState = this.withConsumedHintBonus(playerId)
        .withHintFor(playerContact)
        .withLastActionResult(ContactsBoardState.ActionResult())
    return ActionExecutionResult.Success(newState, Next.EndOfTurn(playerId)) {
        player(playerId)
        text("hinted")
        contact(playerContact)
    }
}

fun ContactsBoardState.handleStandardConnect(
    playerId: ContactsBoardState.PlayerId,
    playerContact: ContactsBoardState.Contact,
    otherContact: ContactsBoardState.Contact,
): ActionExecutionResult.Success {
    // basic validation
    if (playerContact.type == ContactsBoardState.ContactType.Red) throw InvalidActionException("Red contacts cannot be connected")
    if (!isOwnedBy(
            playerId,
            playerContact,
        )
    ) throw InvalidActionException("Player does not own the selected contact")
    if (!isOwnedByAnotherPlayer(
            playerId,
            otherContact,
        )
    ) throw InvalidActionException("Selected opposing contact is not owned by another player")
    if (isSolved(playerContact) || isSolved(otherContact)) throw InvalidActionException("Selected contact is already solved")

    // mismatch -> fault
    if (!contactsMatch(playerContact, otherContact)) {
        val boom = otherContact.type == ContactsBoardState.ContactType.Red
        val newState = withFaultFor(otherContact)
            .withLastActionResult(ContactsBoardState.ActionResult(errorContacts = setOf(otherContact.id)))
        // TODO game over: too many faults
        return ActionExecutionResult.Success(
            newState,
            next = if (boom) {
                Next.GameOver(ContactsGameOverReason.RedConnected)
            } else {
                Next.EndOfTurn(playerId)
            },
        ) {
            player(playerId)
            text("mismatched")
            text(playerContact.matchKey)
            text("with")
            contact(otherContact)
            if (boom) text("BOOM! Red Connected! [Game Over]") else text("FAILURE!")
        }
    }

    val newState = withSolvedContacts(playerContact, otherContact)
        .withLastActionResult(ContactsBoardState.ActionResult())
    return ActionExecutionResult.Success(newState, next = Next.EndOfTurn(playerId)) {
        player(playerId)
        text("connected")
        contact(playerContact)
        text("with")
        contact(otherContact)
        text("SUCCESS!")
    }
}

fun ContactsBoardState.handleMultiConnect(
    playerId: ContactsBoardState.PlayerId,
    actionType: ContactsBoardState.ActionType,
    playerContact: ContactsBoardState.Contact,
    otherContacts: Set<ContactsBoardState.Contact>,
): ActionExecutionResult.Success {
    // basic validation
    if (!actionType.matches(
            1,
            otherContacts.size,
        )
    ) throw InvalidActionException("Invalid number of selected contacts")
    if (!isOwnedBy(
            playerId,
            playerContact,
        )
    ) throw InvalidActionException("Player does not own the selected contact")
    if (playerContact.type == ContactsBoardState.ContactType.Red) throw InvalidActionException("Red contacts cannot be connected")
    if (otherContacts.any {
            !isOwnedByAnotherPlayer(
                playerId,
                it,
            )
        }) throw InvalidActionException("Selected opposing contact is not owned by another player")
    if (playerContact.run { isSolved(this) } || otherContacts.any(::isSolved)) throw InvalidActionException("Selected contact is already solved")

    val bonusType = when (actionType) {
        ContactsBoardState.ActionType.DoubleConnect -> ContactsBoardState.BonusType.OtherDouble
        ContactsBoardState.ActionType.TripleConnect -> ContactsBoardState.BonusType.OtherTriple
        else -> throw InvalidActionException("Unsupported multi-connect action type: $actionType")
    }
    if (!hasAvailableBonus(playerId, bonusType)) throw InvalidActionException("No ${bonusType.name} bonus available")

    val targetRack = racks.singleOrNull { rack -> otherContacts.all { it.id in rack.contactIds } }
        ?: throw InvalidActionException("Selected opposing contacts must belong to one rack")

    val newState = withConsumedBonus(playerId, bonusType)
    return ActionExecutionResult.Success(
        newState,
        next = Next.ResolveMultiConnect(
            resolveMultiConnect = ContactsBoardState.ResolveMultiConnect(
                originalPlayerId = playerId,
                targetPlayerId = targetRack.owner,
                originalContact = playerContact.id,
                targetContacts = otherContacts.map { it.id }.toSet(),
            ),
        ),
    ) {
        player(playerId)
        text("connecting")
        text(playerContact.matchKey)
        text("with")
        contacts(otherContacts)
        text("from")
        player(targetRack.owner)
        text("chooses")
    }
}

fun ContactsBoardState.handleMyDoubleConnect(
    playerId: ContactsBoardState.PlayerId,
    actionType: ContactsBoardState.ActionType,
    playerContacts: Set<ContactsBoardState.Contact>,
    otherContact: ContactsBoardState.Contact,
): ActionExecutionResult.Success {
    if (!actionType.matches(playerContacts.size, 1)) {
        throw InvalidActionException("Invalid number of selected contacts")
    }
    if (playerContacts.any {
            !isOwnedBy(
                playerId,
                it,
            )
        }) throw InvalidActionException("Player does not own the selected contact")
    if (!isOwnedByAnotherPlayer(
            playerId,
            otherContact,
        )
    ) throw InvalidActionException("Selected opposing contact is not owned by another player")
    if (playerContacts.any(::isSolved) || isSolved(otherContact)) throw InvalidActionException("Selected contact is already solved")
    if (!hasAvailableMyDoubleBonus(playerId)) throw InvalidActionException("No MyDouble bonus available")

    val playerContact = playerContacts.firstOrNull { contactsMatch(it, otherContact) } ?: playerContacts.first()
    // Consume bonus then delegate to standard connect handler
    return withConsumedMyDoubleBonus(playerId).handleStandardConnect(playerId, playerContact, otherContact)
}

fun ContactsBoardState.handleSoloConnectRest(
    playerId: ContactsBoardState.PlayerId,
    playerContacts: Set<ContactsBoardState.Contact>,
): ActionExecutionResult.Success {
    // replicate previous solo connect validation
    if (playerContacts.isEmpty()) throw InvalidActionException("Invalid number of selected contacts")
    if (playerContacts.any { it.type == ContactsBoardState.ContactType.Red }) throw InvalidActionException("Selected not be red. Use FinishRed action")
    if (playerContacts.map { it.matchKey }
            .toSet().size != 1) throw InvalidActionException("Selected contacts must have the same number or all yellow")
    if (playerContacts.any {
            !isOwnedBy(
                playerId,
                it,
            ) || isSolved(it)
        }) throw InvalidActionException("Selected contact must be an unsolved contact owned by the player")
    val selectedContact = playerContacts.first()
    if (!canSoloConnectRest(playerId, selectedContact)) throw InvalidActionException("Some other player still has that contact")
    val remainingOwnedContacts = with(this) {
        contacts().ownedBy(playerId).unsolved().matching(selectedContact).toSet()
    }
    if (playerContacts != remainingOwnedContacts) throw InvalidActionException("All remaining contacts with the number must be selected")

    val newState = withSolvedContacts(playerContacts)
        .withLastActionResult(ContactsBoardState.ActionResult())
    return ActionExecutionResult.Success(newState, Next.EndOfTurn(playerId)) {
        player(playerId)
        text("solo connected")
        contacts(playerContacts)
    }
}

fun ContactsBoardState.handleFinishReds(
    playerId: ContactsBoardState.PlayerId,
    playerContacts: Set<ContactsBoardState.Contact>,
): ActionExecutionResult.Success {
    // replicate previous finish reds validation
    if (playerContacts.isEmpty()) throw InvalidActionException("Invalid number of selected contacts")
    if (playerContacts.any { it.type != ContactsBoardState.ContactType.Red }) throw InvalidActionException("All selected contacts must be red")
    if (playerContacts.any {
            !isOwnedBy(
                playerId,
                it,
            ) || isSolved(it)
        }) throw InvalidActionException("Selected contact must be an unsolved contact owned by the player")
    if (!canFinishReds(playerId)) throw InvalidActionException("All other contacts must be solved")
    if (playerContacts != unsolvedContacts(playerId).toSet()) throw InvalidActionException("All remaining red contacts must be selected")

    val newState = withSolvedContacts(playerContacts)
        .withLastActionResult(ContactsBoardState.ActionResult())
    return ActionExecutionResult.Success(newState, Next.EndOfTurn(playerId)) {
        player(playerId)
        text("finished reds")
        contacts(playerContacts)
    }
}

fun ContactsBoardState.handleResolveMultiConnect(
    playerId: ContactsBoardState.PlayerId,
    targetContact: ContactsBoardState.ContactId,
    resolveMultiConnect: ContactsBoardState.ResolveMultiConnect,
): ActionExecutionResult.Success {
    if (resolveMultiConnect.targetPlayerId != playerId) throw InvalidActionException("Only the target player can resolve the multi-connect")
    if (targetContact !in resolveMultiConnect.targetContacts) throw InvalidActionException("Selected contact is not a multi-connect target")

    val originalContact = requireContact(resolveMultiConnect.originalContact)
    // determine original player
    val originalPlayer = resolveMultiConnect.originalPlayerId

    // Resolve with exactly same validation/result as a normal StandardConnect made by the original contact's owner
    return handleStandardConnect(originalPlayer, originalContact, requireContact(targetContact))
}

fun ContactsBoardState.applyActionIds(
    playerId: ContactsBoardState.PlayerId,
    actionType: ContactsBoardState.ActionType,
    playerContacts: Set<ContactsBoardState.ContactId>,
    otherContacts: Set<ContactsBoardState.ContactId>,
): ActionExecutionResult.Success {
    return applyAction(
        playerId = playerId,
        actionType = actionType,
        playerContacts = playerContacts.map { requireContact(it) }.toSet(),
        otherContacts = otherContacts.map { requireContact(it) }.toSet(),
    )
}

fun ContactsBoardState.applyAction(
    playerId: ContactsBoardState.PlayerId,
    actionType: ContactsBoardState.ActionType,
    playerContacts: Set<ContactsBoardState.Contact>,
    otherContacts: Set<ContactsBoardState.Contact>,
): ActionExecutionResult.Success {
    // Arity checks per-dimension to support wildcard (-1) counts such as SoloConnectRest/FinishReds.
    val playerExpected = actionType.playerContactsCount
    val otherExpected = actionType.otherContactsCount
    val playerMismatch = playerExpected != -1 && playerContacts.size != playerExpected
    val otherMismatch = otherExpected != -1 && otherContacts.size != otherExpected
    if (playerMismatch || otherMismatch) {
        throw InvalidActionException(
            "Invalid number of selected contacts: player (${playerContacts.size}/${playerExpected}) other (${otherContacts.size}/${otherExpected})",
        )
    }

    return when (actionType) {
        ContactsBoardState.ActionType.AddHint -> handleAddHint(playerId, playerContacts)
        ContactsBoardState.ActionType.StandardConnect -> handleStandardConnect(
            playerId,
            playerContacts.single(),
            otherContacts.single(),
        )

        ContactsBoardState.ActionType.DoubleConnect,
        ContactsBoardState.ActionType.TripleConnect,
            -> handleMultiConnect(playerId, actionType, playerContacts.single(), otherContacts)

        ContactsBoardState.ActionType.MyDoubleConnect -> handleMyDoubleConnect(
            playerId,
            actionType,
            playerContacts,
            otherContacts.single(),
        )

        ContactsBoardState.ActionType.SoloConnectRest -> handleSoloConnectRest(playerId, playerContacts)
        ContactsBoardState.ActionType.FinishReds -> handleFinishReds(playerId, playerContacts)
        ContactsBoardState.ActionType.ResolveMultiConnect -> throw InvalidActionException("Use handleResolveMultiConnect")
    }
}
