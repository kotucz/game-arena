package cz.kotu.game.contacts.model

import cz.kotu.game.contacts.model.ContactsBoardState.ContactId
import kotlinx.serialization.Serializable

@Serializable
data class PlayerViewState(
    val players: List<ContactsBoardState.PlayerId> = emptyList(),
    val you: ContactsBoardState.PlayerId,
    val pool: List<PoolContact>,
    val racks: List<Rack>,
    val faults: Int,
    val actions: ContactsGameState.PlayerActions,
    val bonuses: List<ContactsBoardState.Bonus> = emptyList(),
    val lastActionResult: ContactsBoardState.ActionResult,
) {
    @Serializable
    data class PoolContact(
        val value: ContactsBoardState.ContactValue?,
        val solved: Boolean,
        val help: String?,
    )


    @Serializable
    data class RackContact(
        val id: ContactId,
        val value: ContactsBoardState.ContactValue?,
        val solved: Boolean,
        val hint: String?,
    )

    @Serializable
    data class Rack(
        val owner: ContactsBoardState.PlayerId,
        val contacts: List<RackContact>,
    )


    companion object {
        fun empty() = PlayerViewState(
            players = emptyList(),
            you = ContactsBoardState.PlayerId(""),
            pool = listOf(),
            racks = listOf(),
            faults = 0,
            actions = ContactsGameState.PlayerActions(),
            bonuses = emptyList(),
            lastActionResult = ContactsBoardState.ActionResult(),
        )
    }
}

fun PlayerViewState.isSolved(contactId: ContactId): Boolean {
    return racks.any { rack -> rack.contacts.any { it.id == contactId && it.solved } }
}

fun PlayerViewState.findContact(contactId: ContactId): PlayerViewState.RackContact? {
    return racks.asSequence()
        .flatMap { it.contacts.asSequence() }
        .find { it.id == contactId }
}

/**
 * Sanitize game state from player's PoV
 */
fun ContactsGameState.sanitizedPlayerView(
    playerId: ContactsBoardState.PlayerId,
    actions: ContactsGameState.PlayerActions,
): PlayerViewState {

    val pool = board.pool.map { c ->
        PlayerViewState.PoolContact(
            value = c.value,
            solved = board.isSolved(c),
            help = if (!board.isContactVisibleToPlayer(c, playerId)) "?" else null,
        )
    }

    val racks = board.racks.map { rack ->
        val contacts = board.rackContacts(rack).map { c ->

            val visible = board.isContactVisibleToPlayer(c, playerId)

            val hint = rack.hint(c)

            PlayerViewState.RackContact(
                id = c.id,
                value = if (visible) c.value else null,
                solved = board.isSolved(c),
                hint = hint,
            )
        }

        PlayerViewState.Rack(
            owner = requireNotNull(players.firstOrNull { it == rack.owner }) {
                "Player ${rack.owner.value} is missing from the Contacts roster"
            },
            contacts = contacts,
        )
    }

    return PlayerViewState(
        players = players,
        you = requireNotNull(players.firstOrNull { it == playerId }) {
            "Player ${playerId.value} is missing from the Contacts roster"
        },
        pool = pool,
        racks = racks,
        faults = board.faults,
        actions = actions,
        bonuses = board.bonuses,
        lastActionResult = board.lastActionResult,
    )
}
