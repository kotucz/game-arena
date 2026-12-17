package cz.kotu.game.haunted

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import cz.kotu.game.haunted.model.PlacedPiece

/**
 * Shared-element key pairing a supply chip with the hallway piece it becomes.
 *
 * Pieces are the same objects in supply and in hallways, so the token is the
 * piece's stable [PlacedPiece.id]. The same key applies unchanged in the
 * outgoing (pre-placement) and incoming (post-placement) compositions during
 * a transition.
 */
internal fun hauntedPieceToken(piece: PlacedPiece): String = piece.id

internal fun hauntedPieceBoundsTransform(): BoundsTransform =
    BoundsTransform { _, _ ->
        tween(durationMillis = PIECE_FLIGHT_DURATION_MS, easing = FastOutSlowInEasing)
    }

private const val PIECE_FLIGHT_DURATION_MS = 450
