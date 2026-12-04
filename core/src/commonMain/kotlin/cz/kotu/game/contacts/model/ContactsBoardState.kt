package cz.kotu.game.contacts.model

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline

internal typealias ContactQuery = Sequence<ContactsBoardState.Contact>

// internal constructor for testing
@Serializable
@ConsistentCopyVisibility
data class ContactsBoardState internal constructor(
    val pool: List<Contact>,
    val racks: List<Rack>,

    val solved: Set<ContactId>,

    val faults: Int = 0,

    val bonuses: List<Bonus> = emptyList(),

    val lastActionResult: ActionResult = ActionResult(),
) {
    @Serializable
    enum class BonusType {
        Hint,
        OtherDouble,
        OtherTriple,
        MyDouble,
    }

    @Serializable
    enum class BonusState {
        Locked,
        Ready,
        Used,
    }

    @Serializable
    @JvmInline
    value class PlayerId(
        val value: String,
    )

    @Serializable
    data class Bonus(
        val type: BonusType,
        val state: BonusState = BonusState.Locked,
        val unlockNumber: Int? = null,
        val playerId: PlayerId? = null,
    )

    @Serializable
    data class ContactsGameConfig(
        val blueCount: Int = 12, // x4
        val yellowCount: Int = 0,
        val redCount: Int = 0,
    )

    @Serializable
    enum class ActionType(
        val playerContactsCount: Int,
        val otherContactsCount: Int,
    ) {
        AddHint(1, 0),
        StandardConnect(1, 1),
        DoubleConnect(1, 2),
        TripleConnect(1, 3),
        MyDoubleConnect(2, 1),
        SoloConnectRest(-1, 0),
        FinishReds(-1, 0),
        ResolveMultiConnect(1, 0),
        ;

        fun matches(playerContactsCount: Int, otherContactsCount: Int): Boolean {
            return this.playerContactsCount == playerContactsCount && this.otherContactsCount == otherContactsCount
        }
    }

    @JvmInline
    @Serializable
    value class ContactId(
        val value: Int,
    ) : Comparable<ContactId> {
        override fun compareTo(other: ContactId): Int = value.compareTo(other.value)
    }

    enum class ContactType {
        Blue,
        Yellow,
        Red,
    }

    @Serializable
    data class Contact(
        val id: ContactId,
        val number: Int,
        val type: ContactType = ContactType.Blue,
    ) : Comparable<Contact> {
        override fun compareTo(other: Contact): Int {
            return compareValuesBy(this, other, Contact::number, { it.type.ordinal })
        }

        val value get() = ContactValue(number, type)
    }

    @Serializable
    data class ContactValue(
        val number: Int,
        val type: ContactType,
    ) : Comparable<ContactValue> {
        override fun compareTo(other: ContactValue): Int {
            return compareValuesBy(this, other, ContactValue::number, { it.type.ordinal })
        }
    }

    @Serializable
    data class Rack(
        val owner: PlayerId,
        val contactIds: List<ContactId>,
        val hints: Map<ContactId, String> = emptyMap(),
    ) {
        fun hint(contact: Contact): String? {
            return hints[contact.id]
        }
    }

    /**
     * Target multi connect player will get to decide which of his contacts match best with the one of the original player
     **/
    @Serializable
    data class ResolveMultiConnect(
        val originalPlayerId: PlayerId,
        val targetPlayerId: PlayerId,
        val originalContact: ContactId,
        val targetContacts: Set<ContactId>,
    )

    @Serializable
    data class ActionResult(
        val errorContacts: Set<ContactId> = emptySet(),
    )

    companion object {
        fun empty(): ContactsBoardState = ContactsBoardState(
            pool = emptyList(),
            racks = emptyList(),
            solved = emptySet(),
        )

        fun create(playerIds: List<PlayerId>, config: ContactsGameConfig): ContactsBoardState {
            val numRacks = 4
            require(playerIds.isNotEmpty()) { "At least one player is required" }
            require(config.yellowCount >= 0) { "yellowCount must not be negative" }
            require(config.redCount >= 0) { "redCount must not be negative" }
            require(config.yellowCount + config.redCount < config.blueCount) {
                "The total number of yellow and red contacts must not exceed ${config.blueCount}"
            }

            val specialTypes = buildList {
                repeat(config.yellowCount) { add(ContactType.Yellow) }
                repeat(config.redCount) { add(ContactType.Red) }
            }.shuffled()
            val specialNumbers = (1..<config.blueCount).shuffled().take(specialTypes.size)
                .zip(specialTypes)
                .toMap()
            val pool = mutableListOf<Contact>()

            var contId = 1

            for (num in 1..config.blueCount) {
                // 4 instances per number
                repeat(4) {
                    pool.add(Contact(id = ContactId(contId), number = num))
                    contId++
                }
                specialNumbers[num]?.let { type ->
                    pool.add(Contact(id = ContactId(contId), number = num, type = type))
                    contId++
                }
            }

            val rackContacts: List<MutableList<ContactId>> = (1..numRacks).map { mutableListOf() }

            // distribute all contacts from pool among racks

            pool.shuffled().forEachIndexed { index, randContact ->
                rackContacts[index % numRacks].add(randContact.id)
            }

            val contactsById = pool.associateBy { it.id }
            val racks = rackContacts.mapIndexed { index, contacts ->
                val player = playerIds[index % playerIds.size]
                Rack(
                    owner = player,
                    contactIds = contacts.sortedBy { contactsById.getValue(it) },
                )
            }

            val lockedBonusTypes = BonusType.entries.shuffled()
            val unlockNumbers = (1..config.blueCount).shuffled().take(playerIds.size)
            val lockedBonuses = List(playerIds.size) { i ->
                Bonus(
                    type = lockedBonusTypes[i % lockedBonusTypes.size],
                    state = BonusState.Locked,
                    unlockNumber = unlockNumbers[i],
                    playerId = null,
                )
            }

            val playerBonuses = playerIds.flatMap { player ->
                val rackCount = racks.count { it.owner == player }
                buildList {
                    repeat(rackCount) {
                        add(Bonus(type = BonusType.Hint, state = BonusState.Ready, unlockNumber = null, playerId = player))
                    }
                    add(Bonus(type = BonusType.OtherDouble, state = BonusState.Ready, unlockNumber = null, playerId = player))
                }
            }

            return ContactsBoardState(
                pool = pool,
                racks = racks,
                solved = setOf(),
                bonuses = playerBonuses + lockedBonuses,
            )
        }
    }

    internal fun contacts(): ContactQuery = pool.asSequence()

    internal fun ContactQuery.unsolved(): ContactQuery = filter { !isSolved(it) }

    internal fun ContactQuery.ownedBy(playerId: PlayerId): ContactQuery = filter { isOwnedBy(playerId, it) }

    internal fun ContactQuery.ownedByOthers(playerId: PlayerId): ContactQuery = filter { isOwnedByAnotherPlayer(playerId, it) }

    internal fun ContactQuery.excludingReds(): ContactQuery = filter { it.type != ContactType.Red }

    internal fun ContactQuery.matching(contact: Contact): ContactQuery = filter { contactsMatch(it, contact) }

    internal fun ContactQuery.ids(): Set<ContactId> = map { it.id }.toSet()

    fun contact(contactId: ContactId): Contact? {
        return pool.firstOrNull { it.id == contactId }
    }

    fun requireContact(contactId: ContactId): Contact {
        return requireNotNull(contact(contactId)) { "Unknown contact id: $contactId" }
    }

    fun hasUnsolvedContacts(playerId: PlayerId): Boolean {
        return contacts().ownedBy(playerId).unsolved().any()
    }

    fun unsolvedContacts(playerId: PlayerId): List<Contact> {
        return contacts().ownedBy(playerId).unsolved().toList()
    }

    fun hasUnsolvedMatchOnAnotherPlayer(playerId: PlayerId, contact: Contact): Boolean {
        return contacts().unsolved().ownedByOthers(playerId).matching(contact).any()
    }

    fun canStandardConnect(playerId: PlayerId): Boolean {
        return contacts().unsolved().ownedBy(playerId).excludingReds()
            .any { hasUnsolvedMatchOnAnotherPlayer(playerId, it) }
    }

    /** Complete selections for each matching group the player can solo connect. */
    fun soloConnectRestGroups(playerId: PlayerId): List<Set<ContactId>> {
        return contacts().unsolved().ownedBy(playerId).excludingReds().groupBy { it.matchKey }.values
            .filter { canSoloConnectRest(playerId, it.first()) }
            .map { contacts -> contacts.map { it.id }.toSet() }
    }

    fun canSoloConnectRest(playerId: PlayerId): Boolean {
        return soloConnectRestGroups(playerId).isNotEmpty()
    }

    /** Whether the player owns every unsolved contact matching this non-Red contact. */
    fun canSoloConnectRest(playerId: PlayerId, contact: Contact): Boolean {
        return contact.type != ContactType.Red && !isSolved(contact) && isOwnedBy(playerId, contact) &&
            !hasUnsolvedMatchOnAnotherPlayer(playerId, contact)
    }

    fun canFinishReds(playerId: PlayerId): Boolean {
        val remainingContacts = unsolvedContacts(playerId)
        return remainingContacts.isNotEmpty() && remainingContacts.all { it.type == ContactType.Red }
    }

    fun playerRacks(playerId: PlayerId): List<Rack> {
        return racks.filter { it.owner == playerId }
    }

    fun rackContacts(rack: Rack): List<Contact> {
        return rack.contactIds.map(::requireContact)
    }

    fun isSolved(contactId: ContactId): Boolean {
        return contactId in solved
    }

    fun isSolved(contact: Contact): Boolean {
        return isSolved(contact.id)
    }

    fun isOwnedBy(playerId: PlayerId, contact: Contact): Boolean {
        return racks.any { it.owner == playerId && contact.id in it.contactIds }
    }

    fun isOwnedByAnotherPlayer(playerId: PlayerId, contact: Contact): Boolean {
        return racks.any { it.owner != playerId && contact.id in it.contactIds }
    }

    fun isContactVisibleToPlayer(contact: Contact, playerId: PlayerId): Boolean {
        return isOwnedBy(playerId, contact) || isSolved(contact)
    }

    fun getHint(contact: Contact): String? {
        return racks.firstNotNullOfOrNull { it.hint(contact) }
    }

    fun contactsMatch(first: Contact, second: Contact): Boolean {
        return first.matchKey == second.matchKey
    }

    fun withSolvedContacts(vararg contacts: Contact): ContactsBoardState {
        return withSolvedContacts(contacts.asList())
    }

    fun withSolvedContacts(contacts: Collection<Contact>): ContactsBoardState {
        val newlySolved = contacts.filter { it.id !in solved }
        val newlyConnectedBlueNumbers = newlySolved
            .filter { it.type == ContactType.Blue }
            .map { it.number }
            .toSet()

        val updatedBonuses = if (newlyConnectedBlueNumbers.isEmpty()) {
            bonuses
        } else {
            bonuses.map { bonus ->
                if (bonus.state == BonusState.Locked && bonus.unlockNumber != null && bonus.unlockNumber in newlyConnectedBlueNumbers) {
                    bonus.copy(state = BonusState.Ready)
                } else {
                    bonus
                }
            }
        }

        return this.copy(
            solved = solved + contacts.map { it.id },
            bonuses = updatedBonuses,
        )
    }

    fun withFaultFor(contact: Contact): ContactsBoardState {
        return withHintFor(contact).copy(faults = faults + 1)
    }

    fun withHintFor(contact: Contact): ContactsBoardState {
        val rackIndex = racks.indexOfFirst { contact.id in it.contactIds }
        if (rackIndex < 0) return this

        val rack = racks[rackIndex]
        val hintText = contact.matchKey
        val updatedRack = rack.copy(
            hints = rack.hints + (contact.id to hintText),
        )

        return copy(
            racks = racks.toMutableList().also { it[rackIndex] = updatedRack },
        )
    }

    /** Returns true if the player has at least one Ready bonus of [type] they can use.
     *  A bonus is usable if it is owned by [playerId] or is common (player == null). */
    fun hasAvailableBonus(playerId: PlayerId, type: BonusType): Boolean {
        return bonuses.any {
            it.type == type &&
                it.state == BonusState.Ready &&
                (it.playerId == null || it.playerId == playerId)
        }
    }

    /** Consumes the first eligible Ready bonus of [type] for [playerId] (own or common),
     *  transitioning it to [BonusState.Used]. */
    fun withConsumedBonus(playerId: PlayerId, type: BonusType): ContactsBoardState {
        val idx = bonuses.indexOfFirst {
            it.type == type &&
                it.state == BonusState.Ready &&
                (it.playerId == null || it.playerId == playerId)
        }
        if (idx < 0) return this
        val updated = bonuses.toMutableList()
        updated[idx] = updated[idx].copy(state = BonusState.Used)
        return copy(bonuses = updated)
    }

    fun hasAvailableHintBonus(playerId: PlayerId) = hasAvailableBonus(playerId, BonusType.Hint)
    fun hasAvailableOtherDoubleBonus(playerId: PlayerId) = hasAvailableBonus(playerId, BonusType.OtherDouble)
    fun hasAvailableOtherTripleBonus(playerId: PlayerId) = hasAvailableBonus(playerId, BonusType.OtherTriple)
    fun hasAvailableMyDoubleBonus(playerId: PlayerId) = hasAvailableBonus(playerId, BonusType.MyDouble)

    fun withConsumedHintBonus(playerId: PlayerId) = withConsumedBonus(playerId, BonusType.Hint)
    fun withConsumedOtherDoubleBonus(playerId: PlayerId) = withConsumedBonus(playerId, BonusType.OtherDouble)
    fun withConsumedOtherTripleBonus(playerId: PlayerId) = withConsumedBonus(playerId, BonusType.OtherTriple)
    fun withConsumedMyDoubleBonus(playerId: PlayerId) = withConsumedBonus(playerId, BonusType.MyDouble)

    fun withBonuses(bonuses: List<Bonus>): ContactsBoardState {
        return copy(bonuses = bonuses)
    }

    fun withLastActionResult(actionResult: ActionResult): ContactsBoardState {
        return copy(lastActionResult = actionResult)
    }

}

val ContactsBoardState.Contact.matchKey: String
    get() = when (type) {
        ContactsBoardState.ContactType.Blue -> number.toString()
        ContactsBoardState.ContactType.Yellow -> "Y"
        ContactsBoardState.ContactType.Red -> "R"
    }
