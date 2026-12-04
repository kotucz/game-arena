package cz.kotu.game.contacts.model

import cz.kotu.game.contacts.model.ContactsBoardState.ActionType
import cz.kotu.game.contacts.model.ContactsBoardState.Bonus
import cz.kotu.game.contacts.model.ContactsBoardState.BonusState
import cz.kotu.game.contacts.model.ContactsBoardState.BonusType
import cz.kotu.game.contacts.model.ContactsBoardState.Contact
import cz.kotu.game.contacts.model.ContactsBoardState.ContactId
import cz.kotu.game.contacts.model.ContactsBoardState.ContactType
import cz.kotu.game.contacts.model.ContactsBoardState.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ContactsBoardStateTest {
    @Test
    fun emptyCreatesAPlaceholderStateWithoutPlayers() {
        val state = ContactsBoardState.empty()

        assertEquals(emptyList(), state.pool)
        assertEquals(emptyList(), state.racks)
        assertEquals(emptySet(), state.solved)
        assertEquals(0, state.faults)
        assertEquals(emptyList(), state.bonuses)
    }

    @Test
    fun bonusHoldsTypeAndStateAndSupportsTransitions() {
        val bonus = Bonus(type = BonusType.Hint, state = BonusState.Locked)
        assertEquals(BonusType.Hint, bonus.type)
        assertEquals(BonusState.Locked, bonus.state)

        val readyBonus = bonus.copy(state = BonusState.Ready)
        assertEquals(BonusState.Ready, readyBonus.state)

        val usedBonus = readyBonus.copy(state = BonusState.Used)
        assertEquals(BonusState.Used, usedBonus.state)

        val board = ContactsBoardState.empty().withBonuses(listOf(bonus, readyBonus, usedBonus))
        assertEquals(listOf(bonus, readyBonus, usedBonus), board.bonuses)
    }

    @Test
    fun createBuildsAndDistributesTheFullContactPool() {
        val playerIds = listOf(
            PlayerId("alice"),
            PlayerId("bob"),
            PlayerId("carol"),
            PlayerId("dave"),
        )

        val state = ContactsBoardState.create(playerIds, ContactsBoardState.ContactsGameConfig())

        assertEquals(48, state.pool.size)
        val expectedContactIds = (1..48).map { ContactId(it) }.toSet()
        assertEquals(expectedContactIds, state.pool.map { it.id }.toSet())
        assertEquals(
            (1..12).associateWith { 4 },
            state.pool.groupingBy { it.number }.eachCount(),
        )

        assertEquals(playerIds, state.racks.map { it.owner })
        assertEquals(listOf(12, 12, 12, 12), state.racks.map { it.contactIds.size })
        state.racks.forEach { rack ->
            assertEquals(state.rackContacts(rack).sorted(), state.rackContacts(rack))
        }
        assertEquals(
            expectedContactIds,
            state.racks.flatMap { it.contactIds }.toSet(),
        )
        assertEquals(emptySet(), state.solved)

        val lockedBonuses = state.bonuses.filter { it.state == BonusState.Locked }
        assertEquals(playerIds.size, lockedBonuses.size)
        assertTrue(lockedBonuses.all { it.playerId == null })
        val unlockNumbers = lockedBonuses.map { it.unlockNumber }
        assertEquals(playerIds.size, unlockNumbers.toSet().size)
        assertTrue(unlockNumbers.all { it != null && it in 1..12 })
        assertEquals(playerIds.size, lockedBonuses.map { it.type }.toSet().size)

        playerIds.forEach { player ->
            val playerBonuses = state.bonuses.filter { it.playerId == player }
            val hintBonuses = playerBonuses.filter { it.type == BonusType.Hint }
            val otherDoubleBonuses = playerBonuses.filter { it.type == BonusType.OtherDouble }
            val rackCount = state.racks.count { it.owner == player }
            assertEquals(rackCount, hintBonuses.size)
            assertEquals(1, otherDoubleBonuses.size)
            assertTrue(playerBonuses.all { it.state == BonusState.Ready && it.unlockNumber == null })
        }
    }

    @Test
    fun createAssignsOwnersCyclicallyWhenThereAreFewerThanFourPlayers() {
        val playerIds = listOf(
            PlayerId("alice"),
            PlayerId("bob"),
        )

        val state = ContactsBoardState.create(playerIds, ContactsBoardState.ContactsGameConfig())

        assertEquals(
            listOf(playerIds[0], playerIds[1], playerIds[0], playerIds[1]),
            state.racks.map { it.owner },
        )
        // With 2 players and 4 racks, each player owns 2 racks -> 2 Hint bonuses each
        playerIds.forEach { player ->
            val playerBonuses = state.bonuses.filter { it.playerId == player }
            val hintBonuses = playerBonuses.filter { it.type == BonusType.Hint }
            val otherDoubleBonuses = playerBonuses.filter { it.type == BonusType.OtherDouble }
            assertEquals(2, hintBonuses.size)
            assertEquals(1, otherDoubleBonuses.size)
            assertTrue(playerBonuses.all { it.state == BonusState.Ready && it.unlockNumber == null })
        }
    }

    @Test
    fun createAddsConfiguredSpecialContactsWithUniqueNumbersInRange() {
        val state = ContactsBoardState.create(
            playerIds = listOf(PlayerId("alice")),
            ContactsBoardState.ContactsGameConfig(
                yellowCount = 3,
                redCount = 2,
            ),
        )

        assertEquals(3, state.pool.count { it.type == ContactType.Yellow })
        assertEquals(2, state.pool.count { it.type == ContactType.Red })
        val specialNumbers = state.pool.filter { it.type != ContactType.Blue }.map { it.number }
        assertEquals(specialNumbers.size, specialNumbers.toSet().size)
        assertEquals(true, specialNumbers.all { it in 1..12 })
        assertEquals(48, state.pool.count { it.type == ContactType.Blue })
        assertEquals(
            (1..12).associateWith { 4 },
            state.pool.filter { it.type == ContactType.Blue }
                .groupingBy { it.number }
                .eachCount(),
        )
    }

    @Test
    fun contactsWithEqualNumbersAreSortedByContactType() {
        val contacts = ContactType.entries.mapIndexed { index, type ->
            Contact(
                id = ContactId(index + 1),
                number = 1,
                type = type,
            )
        }.reversed()

        assertEquals(
            ContactType.entries,
            contacts.sorted().map { it.type },
        )
    }

    @Test
    fun contactsMatchRequiresTheSameType() {
        val state = ContactsBoardState.empty()
        val blue = Contact(ContactId(1), 7, ContactType.Blue)
        val yellow =
            Contact(ContactId(2), 7, ContactType.Yellow)

        assertEquals(false, state.contactsMatch(blue, yellow))
    }

    @Test
    fun contactMatchKeyUsesYForYellowAndNumberForOtherContacts() {
        assertEquals(
            "Y",
            Contact(ContactId(1), 7, ContactType.Yellow).matchKey,
        )
        assertEquals(
            "7",
            Contact(ContactId(2), 7, ContactType.Blue).matchKey,
        )
        assertEquals(
            "R",
            Contact(ContactId(3), 7, ContactType.Red).matchKey,
        )
    }

    @Test
    fun blueContactsMatchOnlyWhenNumbersMatch() {
        val state = ContactsBoardState.empty()
        val first = Contact(ContactId(1), 7, ContactType.Blue)
        val sameNumber =
            Contact(ContactId(2), 7, ContactType.Blue)
        val differentNumber =
            Contact(ContactId(3), 8, ContactType.Blue)

        assertEquals(true, state.contactsMatch(first, sameNumber))
        assertEquals(false, state.contactsMatch(first, differentNumber))
    }

    @Test
    fun yellowContactsMatchRegardlessOfNumber() {
        val state = ContactsBoardState.empty()
        val first =
            Contact(ContactId(1), 7, ContactType.Yellow)
        val second =
            Contact(ContactId(2), 8, ContactType.Yellow)

        assertEquals(true, state.contactsMatch(first, second))
    }

    @Test // todo obsolete test
    fun isActionLegalReturnsNullForAValidConnect() {
        val (state, alice, _, aliceContact, bobContact) = validationState()

        val result = state.applyAction(
            alice,
            ActionType.StandardConnect,
            setOf(aliceContact),
            setOf(bobContact),
        )
        assertIs<ActionExecutionResult.Success>(result)
    }

    @Test
    fun isActionLegalExplainsInvalidSelectionAndOwnership() {
        val (state, alice, bob, aliceContact, bobContact) = validationState()

        val result1 = assertFailsWith<InvalidActionException> {
            state.applyAction(alice, ActionType.StandardConnect, emptySet(), setOf(bobContact))
        }
        assertEquals("Invalid number of selected contacts: player (0/1) other (1/1)", result1.message)

        val result2 = assertFailsWith<InvalidActionException> {
            state.applyAction(bob, ActionType.StandardConnect, setOf(aliceContact), setOf(bobContact))
        }
        assertEquals("Player does not own the selected contact", result2.message)
    }

    @Test
    fun errorSelectingSolvedContact() {
        val (state, alice, _, aliceContact, bobContact) = validationState()

        val result1 = assertFailsWith<InvalidActionException> {
            state.withSolvedContacts(aliceContact).applyAction(
                alice,
                ActionType.StandardConnect,
                setOf(aliceContact),
                setOf(bobContact),
            )
        }
        assertEquals("Selected contact is already solved", result1.message)
    }

    @Test
    fun soloConnectRestRequiresContactsWithTheSameNumberOrAllYellow() {
        val alice = PlayerId("alice")
        val blue = Contact(
            ContactId(1),
            number = 1,
            type = ContactType.Blue,
        )
        val red = Contact(
            ContactId(2),
            number = 2,
            type = ContactType.Blue,
        )
        val state = ContactsBoardState(
            pool = listOf(blue, red),
            racks = listOf(ContactsBoardState.Rack(alice, listOf(blue.id, red.id))),
            solved = emptySet(),
        )

        val result = assertFailsWith<InvalidActionException> {
            state.applyAction(
                alice,
                ActionType.SoloConnectRest,
                setOf(blue, red),
                emptySet(),
            )
        }
        assertEquals("Selected contacts must have the same number or all yellow", result.message)
    }

    @Test
    fun myDoubleConnectSolvesWhenEitherPlayerContactMatches() {
        val alice = PlayerId("alice")
        val bob = PlayerId("bob")
        val aliceContact = Contact(ContactId(1), 7)
        val aliceOtherContact = Contact(ContactId(2), 8)
        val bobContact = Contact(ContactId(3), 7)
        val state = ContactsBoardState(
            pool = listOf(aliceContact, aliceOtherContact, bobContact),
            racks = listOf(
                ContactsBoardState.Rack(alice, listOf(aliceContact.id, aliceOtherContact.id)),
                ContactsBoardState.Rack(bob, listOf(bobContact.id)),
            ),
            solved = emptySet(),
            bonuses = listOf(
                Bonus(type = BonusType.MyDouble, state = BonusState.Ready, playerId = alice),
            ),
        )

        val result = state.applyAction(
            alice,
            ActionType.MyDoubleConnect,
            setOf(aliceOtherContact, aliceContact),
            setOf(bobContact),
        )

        assertIs<ActionExecutionResult.Success>(result)
        assertEquals(setOf(aliceContact.id, bobContact.id), result.state.solved)
        assertEquals(0, result.state.faults)
    }

    @Test
    fun myDoubleConnectUsesStandardConnectResultWhenNeitherContactMatches() {
        val alice = PlayerId("alice")
        val bob = PlayerId("bob")
        val aliceOtherContact = Contact(ContactId(2), 8)
        val aliceMatchingContact = Contact(ContactId(5), 7)
        val bobOtherContact = Contact(ContactId(4), 9)
        val state = ContactsBoardState(
            pool = listOf(aliceOtherContact, aliceMatchingContact, bobOtherContact),
            racks = listOf(
                ContactsBoardState.Rack(alice, listOf(aliceOtherContact.id, aliceMatchingContact.id)),
                ContactsBoardState.Rack(bob, listOf(bobOtherContact.id)),
            ),
            solved = emptySet(),
            bonuses = listOf(
                Bonus(type = BonusType.MyDouble, state = BonusState.Ready, playerId = alice),
            ),
        )

        val result = state.applyAction(
            alice,
            ActionType.MyDoubleConnect,
            setOf(aliceOtherContact, aliceMatchingContact),
            setOf(bobOtherContact),
        )

        assertIs<ActionExecutionResult.Success>(result)
        assertEquals(emptySet(), result.state.solved)
        assertEquals(1, result.state.faults)
        assertEquals(bobOtherContact.number.toString(), result.state.racks[1].hint(bobOtherContact))
    }

    @Test
    fun targetPlayerResolvesMultiConnectUsingStandardConnectResult() {
        val alice = PlayerId("alice")
        val bob = PlayerId("bob")
        val aliceContact = Contact(ContactId(1), 7)
        val bobContact = Contact(ContactId(3), 7)
        val bobOtherContact = Contact(ContactId(4), 9)
        val state = ContactsBoardState(
            pool = listOf(aliceContact, bobContact, bobOtherContact),
            racks = listOf(
                ContactsBoardState.Rack(alice, listOf(aliceContact.id)),
                ContactsBoardState.Rack(bob, listOf(bobContact.id, bobOtherContact.id)),
            ),
            solved = emptySet(),
            bonuses = listOf(
                Bonus(type = BonusType.OtherDouble, state = BonusState.Ready, playerId = alice),
            ),
        )

        val first = state.applyAction(
            alice, ActionType.DoubleConnect, setOf(aliceContact), setOf(bobContact, bobOtherContact),
        )
        assertIs<ActionExecutionResult.Success>(first)
        assertIs<Next.ResolveMultiConnect>(first.next)

        val second = first.state.handleResolveMultiConnect(bob, bobContact.id, first.next.resolveMultiConnect)

        assertIs<ActionExecutionResult.Success>(second)
        assertEquals(setOf(aliceContact.id, bobContact.id), second.state.solved)
        assertIs<Next.EndOfTurn>(second.next)
        assertEquals(alice, second.next.playerId)
    }

    @Test
    fun targetPlayerResolvesMismatchUsingStandardConnectResult() {
        val alice = PlayerId("alice")
        val bob = PlayerId("bob")
        val aliceContact = Contact(ContactId(1), 7)
        val bobContact = Contact(ContactId(3), 7)
        val bobOtherContact = Contact(ContactId(4), 9)
        val state = ContactsBoardState(
            pool = listOf(aliceContact, bobContact, bobOtherContact),
            racks = listOf(
                ContactsBoardState.Rack(alice, listOf(aliceContact.id)),
                ContactsBoardState.Rack(bob, listOf(bobContact.id, bobOtherContact.id)),
            ),
            solved = emptySet(),
            bonuses = listOf(
                Bonus(type = BonusType.OtherDouble, state = BonusState.Ready, playerId = alice),
            ),
        )

        val first = state.applyAction(
            alice, ActionType.DoubleConnect, setOf(aliceContact), setOf(bobContact, bobOtherContact),
        )
        assertIs<ActionExecutionResult.Success>(first)
        assertIs<Next.ResolveMultiConnect>(first.next)

        val second = first.state.handleResolveMultiConnect(bob, bobOtherContact.id, first.next.resolveMultiConnect)

        assertIs<ActionExecutionResult.Success>(second)
        assertEquals(emptySet(), second.state.solved)
        assertEquals(1, second.state.faults)
        assertEquals(bobOtherContact.number.toString(), second.state.racks[1].hint(bobOtherContact))
        assertIs<Next.EndOfTurn>(second.next)
        assertEquals(alice, second.next.playerId)
    }

    @Test
    fun onlyTargetPlayerCanResolveMultiConnect() {
        val alice = PlayerId("alice")
        val bob = PlayerId("bob")
        val aliceContact = Contact(ContactId(1), 7)
        val bobContact = Contact(ContactId(3), 7)
        val bobOtherContact = Contact(ContactId(4), 9)
        val state = ContactsBoardState(
            pool = listOf(aliceContact, bobContact, bobOtherContact),
            racks = listOf(
                ContactsBoardState.Rack(alice, listOf(aliceContact.id)),
                ContactsBoardState.Rack(bob, listOf(bobContact.id, bobOtherContact.id)),
            ),
            solved = emptySet(),
            bonuses = listOf(
                Bonus(type = BonusType.OtherDouble, state = BonusState.Ready, playerId = alice),
            ),
        )

        val first = state.applyAction(
            alice, ActionType.DoubleConnect, setOf(aliceContact), setOf(bobContact, bobOtherContact),
        )
        assertIs<ActionExecutionResult.Success>(first)
        assertIs<Next.ResolveMultiConnect>(first.next)

        val second = assertFailsWith<InvalidActionException> {
            first.state.handleResolveMultiConnect(alice, bobContact.id, first.next.resolveMultiConnect)
        }

        assertEquals("Only the target player can resolve the multi-connect", second.message)
        assertEquals(2, first.next.resolveMultiConnect.targetContacts.size)
    }

    @Test
    fun soloConnectRestSolvesAllRemainingSameNumberContactsAcrossRacks() {
        val alice = PlayerId("alice")
        val aliceContact = Contact(ContactId(1), 7)
        val aliceOtherContact = Contact(ContactId(2), 8)
        val aliceMatchingContact = Contact(ContactId(5), 7)
        val aliceMatchingSoloContact = Contact(ContactId(6), 8)
        val bob = PlayerId("bob")
        val bobContact = Contact(ContactId(3), 7)
        val bobOtherContact = Contact(ContactId(4), 9)
        val state = ContactsBoardState(
            pool = listOf(aliceContact, aliceOtherContact, aliceMatchingContact, aliceMatchingSoloContact, bobContact, bobOtherContact),
            racks = listOf(
                ContactsBoardState.Rack(alice, listOf(aliceContact.id, aliceOtherContact.id, aliceMatchingSoloContact.id)),
                ContactsBoardState.Rack(alice, listOf(aliceMatchingContact.id)),
                ContactsBoardState.Rack(bob, listOf(bobContact.id, bobOtherContact.id)),
            ),
            solved = emptySet(),
        )

        val result = state.applyAction(
            alice,
            ActionType.SoloConnectRest,
            setOf(aliceOtherContact, aliceMatchingSoloContact),
            emptySet(),
        )

        assertIs<ActionExecutionResult.Success>(result)
        assertEquals(setOf(aliceOtherContact.id, aliceMatchingSoloContact.id), result.state.solved)
    }

    @Test
    fun finishRedsSolvesAllRemainingRedContacts() {
        val alice = PlayerId("alice")
        val bob = PlayerId("bob")
        val aliceOtherContact = Contact(ContactId(2), 8)
        val redContact = Contact(ContactId(1), 7, ContactType.Red)
        val otherRedContact = Contact(ContactId(3), 7, ContactType.Red)
        val state = ContactsBoardState(
            pool = listOf(redContact, otherRedContact, aliceOtherContact),
            racks = listOf(
                ContactsBoardState.Rack(alice, listOf(redContact.id, otherRedContact.id)),
                ContactsBoardState.Rack(bob, listOf(aliceOtherContact.id)),
            ),
            solved = setOf(aliceOtherContact.id),
        )

        val result = state.applyAction(
            alice,
            ActionType.FinishReds,
            setOf(redContact, otherRedContact),
            emptySet(),
        )

        assertIs<ActionExecutionResult.Success>(result)
        assertEquals(setOf(aliceOtherContact.id, redContact.id, otherRedContact.id), result.state.solved)
    }

    @Test
    fun finishRedsRejectsWhenAnyOtherUnsolvedContactRemains() {
        val alice = PlayerId("alice")
        val aliceOtherContact = Contact(ContactId(2), 8)
        val redContact = Contact(ContactId(1), 7, ContactType.Red)
        val state = ContactsBoardState(
            pool = listOf(redContact, aliceOtherContact),
            racks = listOf(
                ContactsBoardState.Rack(alice, listOf(redContact.id, aliceOtherContact.id)),
            ),
            solved = emptySet(),
        )

        val result = assertFailsWith<InvalidActionException> {
            state.applyAction(
                alice,
                ActionType.FinishReds,
                setOf(redContact),
                emptySet(),
            )
        }

        assertEquals("All other contacts must be solved", result.message)
    }

    @Test
    fun connectingBlueContactsUnlocksLockedBonusWithMatchingUnlockNumber() {
        val lockedBonus5 = Bonus(type = BonusType.OtherDouble, state = BonusState.Locked, unlockNumber = 5)
        val lockedBonus8 = Bonus(type = BonusType.Hint, state = BonusState.Locked, unlockNumber = 8)
        val blue5A = Contact(ContactId(1), number = 5, type = ContactType.Blue)
        val blue5B = Contact(ContactId(2), number = 5, type = ContactType.Blue)

        val board = ContactsBoardState.empty().withBonuses(listOf(lockedBonus5, lockedBonus8))
        val nextBoard = board.withSolvedContacts(blue5A, blue5B)

        assertEquals(BonusState.Ready, nextBoard.bonuses[0].state)
        assertEquals(5, nextBoard.bonuses[0].unlockNumber)
        assertEquals(BonusState.Locked, nextBoard.bonuses[1].state)
        assertEquals(8, nextBoard.bonuses[1].unlockNumber)
    }

    @Test
    fun secondTimeConnectingSameNumberDoesNotRestoreUsedBonus() {
        val alice = PlayerId("alice")
        val lockedBonus5 = Bonus(type = BonusType.OtherDouble, state = BonusState.Locked, unlockNumber = 5)
        val blue5A = Contact(ContactId(1), number = 5, type = ContactType.Blue)
        val blue5B = Contact(ContactId(2), number = 5, type = ContactType.Blue)
        val blue5C = Contact(ContactId(3), number = 5, type = ContactType.Blue)
        val blue5D = Contact(ContactId(4), number = 5, type = ContactType.Blue)

        val board = ContactsBoardState.empty().withBonuses(listOf(lockedBonus5))

        // First connection: unlocks bonus
        val afterFirstConnect = board.withSolvedContacts(blue5A, blue5B)
        assertEquals(BonusState.Ready, afterFirstConnect.bonuses.single().state)

        // Bonus is used
        val afterUsed = afterFirstConnect.withConsumedOtherDoubleBonus(alice)
        assertEquals(BonusState.Used, afterUsed.bonuses.single().state)

        // Second connection with same number: should NOT restore bonus
        val afterSecondConnect = afterUsed.withSolvedContacts(blue5C, blue5D)
        assertEquals(BonusState.Used, afterSecondConnect.bonuses.single().state)
    }

    @Test
    fun secondTimeConnectingSameNumberLeavesUnusedReadyBonusAsReady() {
        val lockedBonus5 = Bonus(type = BonusType.OtherDouble, state = BonusState.Locked, unlockNumber = 5)
        val blue5A = Contact(ContactId(1), number = 5, type = ContactType.Blue)
        val blue5B = Contact(ContactId(2), number = 5, type = ContactType.Blue)
        val blue5C = Contact(ContactId(3), number = 5, type = ContactType.Blue)
        val blue5D = Contact(ContactId(4), number = 5, type = ContactType.Blue)

        val board = ContactsBoardState.empty().withBonuses(listOf(lockedBonus5))

        val afterFirstConnect = board.withSolvedContacts(blue5A, blue5B)
        assertEquals(BonusState.Ready, afterFirstConnect.bonuses.single().state)

        val afterSecondConnect = afterFirstConnect.withSolvedContacts(blue5C, blue5D)
        assertEquals(BonusState.Ready, afterSecondConnect.bonuses.single().state)
    }

    @Test
    fun connectingYellowOrRedContactsDoesNotUnlockBonus() {
        val lockedBonus5 = Bonus(type = BonusType.OtherDouble, state = BonusState.Locked, unlockNumber = 5)
        val yellow5 = Contact(ContactId(1), number = 5, type = ContactType.Yellow)
        val red5 = Contact(ContactId(2), number = 5, type = ContactType.Red)

        val board = ContactsBoardState.empty().withBonuses(listOf(lockedBonus5))

        val afterYellow = board.withSolvedContacts(yellow5)
        assertEquals(BonusState.Locked, afterYellow.bonuses.single().state)

        val afterRed = afterYellow.withSolvedContacts(red5)
        assertEquals(BonusState.Locked, afterRed.bonuses.single().state)
    }

    @Test
    fun standardConnectActionUnlocksMatchingBonus() {
        val alice = PlayerId("alice")
        val bob = PlayerId("bob")
        val alice5 = Contact(ContactId(1), number = 5, type = ContactType.Blue)
        val bob5 = Contact(ContactId(2), number = 5, type = ContactType.Blue)
        val lockedBonus5 = Bonus(type = BonusType.OtherDouble, state = BonusState.Locked, unlockNumber = 5)

        val state = ContactsBoardState(
            pool = listOf(alice5, bob5),
            racks = listOf(
                ContactsBoardState.Rack(alice, listOf(alice5.id)),
                ContactsBoardState.Rack(bob, listOf(bob5.id)),
            ),
            solved = emptySet(),
            bonuses = listOf(lockedBonus5),
        )

        val result = state.applyAction(alice, ActionType.StandardConnect, setOf(alice5), setOf(bob5))
        assertIs<ActionExecutionResult.Success>(result)
        assertEquals(BonusState.Ready, result.state.bonuses.single().state)
    }

    private fun validationState(): ValidationState {
        val alice = PlayerId("alice")
        val bob = PlayerId("bob")
        val aliceContact = Contact(ContactId(1), 1)
        val bobContact = Contact(ContactId(2), 2)
        return ValidationState(
            ContactsBoardState(
                pool = listOf(aliceContact, bobContact),
                racks = listOf(
                    ContactsBoardState.Rack(alice, listOf(aliceContact.id)),
                    ContactsBoardState.Rack(bob, listOf(bobContact.id)),
                ),
                solved = emptySet(),
            ),
            alice,
            bob,
            aliceContact,
            bobContact,
        )
    }

    private data class ValidationState(
        val state: ContactsBoardState,
        val alice: PlayerId,
        val bob: PlayerId,
        val aliceContact: Contact,
        val bobContact: Contact,
    )
}
