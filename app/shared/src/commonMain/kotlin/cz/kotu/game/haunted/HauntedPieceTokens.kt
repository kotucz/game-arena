package cz.kotu.game.haunted

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import cz.kotu.game.haunted.model.HauntedPlayerId
import cz.kotu.game.haunted.model.HauntedPlayerViewState
import cz.kotu.game.haunted.model.PieceStrength
import cz.kotu.game.haunted.model.PlacedPiece

/**
 * Shared-element keys pairing a supply chip with the hallway piece it becomes.
 *
 * A piece keeps one token for its whole life: while in supply its token is
 * derived from its position among the remaining pieces of the same strength
 * plus how many of that strength the owner has already placed; once placed,
 * its token is derived from its placement order among the owner's placed
 * pieces of that strength. Both derivations yield the same key for the same
 * physical piece — crucially also in the outgoing (pre-placement) and
 * incoming (post-placement) compositions during a transition, with no
 * mutable tracker or layout timing involved. This mirrors core's
 * remove-first-occurrence supply semantics in `inspectRoom`.
 */
internal fun hauntedSupplyPieceToken(
    viewState: HauntedPlayerViewState,
    supplyIndex: Int,
): String {
    val playerId = viewState.playerId
    val supply = viewState.mySupply
    val strength = supply.getOrNull(supplyIndex)
        ?: return "haunted-supply-${playerId.value}-$supplyIndex"
    val remainingOrdinal = (0..supplyIndex).count { supply[it] == strength } - 1
    val placedCount = viewState.hallways
        .flatMap { it.pieces }
        .count { it.ownerId == playerId && it.strength == strength }
    return hauntedPieceToken(playerId, strength, placedCount + remainingOrdinal)
}

internal fun hauntedPlacedPieceToken(
    viewState: HauntedPlayerViewState,
    piece: PlacedPiece,
): String {
    val sameStrengthPlaced = viewState.hallways
        .flatMap { it.pieces }
        .filter { it.ownerId == piece.ownerId && it.strength == piece.strength }
        .sortedBy { hauntedPieceNumber(it.id) }
    val ordinal = sameStrengthPlaced.indexOfFirst { it.id == piece.id }
        .takeIf { it >= 0 } ?: sameStrengthPlaced.size
    return hauntedPieceToken(piece.ownerId, piece.strength, ordinal)
}

private fun hauntedPieceToken(
    playerId: HauntedPlayerId,
    strength: PieceStrength,
    ordinal: Int,
): String = "haunted-piece-${playerId.value}-${strength.name}-$ordinal"

/** Placed-piece IDs end with the owner's sequential piece number. */
private fun hauntedPieceNumber(id: String): Int =
    id.substringAfterLast('-').toIntOrNull() ?: Int.MAX_VALUE

internal fun hauntedPieceBoundsTransform(): BoundsTransform =
    BoundsTransform { _, _ ->
        tween(durationMillis = PIECE_FLIGHT_DURATION_MS, easing = FastOutSlowInEasing)
    }

private const val PIECE_FLIGHT_DURATION_MS = 450
