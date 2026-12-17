package cz.kotu.game.haunted

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedPlayerFacade
import cz.kotu.game.haunted.model.HauntedPlayerViewState
import cz.kotu.game.haunted.model.PlacedPiece
import cz.kotu.game.haunted.model.RoomCardSet
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal class HauntedPlayerViewModel(
    private val gameFacade: HauntedPlayerFacade,
) : ViewModel() {

    val playerId = gameFacade.playerId

    // Sanitized per-player view: hidden room cards and other players'
    // knowledge never reach the UI. Null until the first emission: a local
    // facade emits immediately, but a network-backed one has no state until
    // the server sends it — the UI shows a connecting placeholder meanwhile
    // (same pattern as the Contacts and Tricks players).
    val viewState: StateFlow<HauntedPlayerViewState?> =
        gameFacade.viewState.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    var actionInProgress by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    // Pieces are tracked by identity (their stable ID), not supply
    // position, so selection survives any supply reordering.
    var selectedPieces by mutableStateOf(emptySet<PlacedPiece>())
        private set

    // Hallway selection is client-only: it is local turn-building state and
    // is sent to the game only together with the pieces and inspected room.
    var selectedHallwayId by mutableStateOf<String?>(null)
        private set

    var roomCardRowOrder by mutableStateOf(RoomCardSet.entries.toList())
        private set

    var showFullBoardOnGameOver by mutableStateOf(true)
        private set

    fun updateShowFullBoardOnGameOver(showFullBoard: Boolean) {
        showFullBoardOnGameOver = showFullBoard
    }

    fun moveRoomCardRow(set: RoomCardSet, targetIndex: Int) {
        val currentOrder = roomCardRowOrder
        val currentIndex = currentOrder.indexOf(set)
        if (currentIndex < 0) return

        val boundedTargetIndex = targetIndex.coerceIn(currentOrder.indices)
        if (currentIndex == boundedTargetIndex) return

        val updatedOrder = currentOrder.toMutableList()
        updatedOrder.add(boundedTargetIndex, updatedOrder.removeAt(currentIndex))
        roomCardRowOrder = updatedOrder
    }

    fun setPieceSelected(piece: PlacedPiece, selected: Boolean) {
        // Only the active player builds a turn; the core rejects out-of-turn
        // inspections authoritatively, this just keeps local state clean.
        if (viewState.value?.isMyTurn == false) return
        selectedPieces = if (selected) {
            selectedPieces + piece
        } else {
            selectedPieces - piece
        }
    }

    fun selectHallway(hallwayId: String) {
        if (actionInProgress || viewState.value?.isMyTurn == false) return
        // A hallway already holding this player's pieces may not be chosen
        // again; the board disables it too, and the core rejects it.
        val currentViewState = viewState.value ?: return
        val hallway = currentViewState.hallways.firstOrNull { it.id == hallwayId } ?: return
        if (hallway.strengthOf(playerId) > 0) return
        errorMessage = null
        selectedHallwayId = hallwayId

        val displacedStrength = hallway.pieces
            .filter { it.ownerId != playerId }
            .sumOf { it.strength.value }
        val requiredStrength = (2 * displacedStrength).coerceAtLeast(1)
        var remainingStrength = requiredStrength
        selectedPieces = buildSet {
            val piecesByStrength = currentViewState.mySupply.sortedWith(
                compareByDescending<PlacedPiece> { it.strength.value }.thenBy { it.id },
            )
            for (piece in piecesByStrength) {
                if (remainingStrength <= 0) break
                add(piece)
                remainingStrength -= piece.strength.value
            }
        }
    }

    fun inspectRoom(room: GridCoord) {
        if (actionInProgress || viewState.value?.isMyTurn == false) return
        val hallwayId = selectedHallwayId ?: run {
            errorMessage = "Select a hallway first."
            return
        }
        viewModelScope.launch {
            // Waits for the first server/local state; the UI cannot trigger an
            // inspection before that exists, so in practice this never suspends.
            val supply = viewState.filterNotNull().first().mySupply
            // Resolve the selected pieces against the current supply (in
            // supply order); pieces no longer in supply are dropped.
            val piecesToPlace = supply.filter { it in selectedPieces }
            actionInProgress = true
            errorMessage = null
            gameFacade.inspectRoom(hallwayId, room, piecesToPlace)
                .onSuccess {
                    selectedHallwayId = null
                    selectedPieces = emptySet()
                }
                .onFailure { error -> errorMessage = error.message }
            actionInProgress = false
        }
    }

    /** Pass the turn without inspecting: any hallway/piece selection is discarded. */
    fun passTurn() {
        if (actionInProgress || viewState.value?.isMyTurn == false) return
        viewModelScope.launch {
            actionInProgress = true
            errorMessage = null
            gameFacade.passTurn()
                .onSuccess {
                    selectedHallwayId = null
                    selectedPieces = emptySet()
                }
                .onFailure { error -> errorMessage = error.message }
            actionInProgress = false
        }
    }

    /**
     * Cancels this ViewModel's scope when it is no longer owned by a game.
     * [ViewModel.clear] is internal to the lifecycle library, so manually
     * stored ViewModels cannot be cleared through a [androidx.lifecycle.ViewModelStore].
     */
    internal fun release() {
        viewModelScope.cancel()
    }
}
