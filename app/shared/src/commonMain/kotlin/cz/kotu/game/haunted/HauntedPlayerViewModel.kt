package cz.kotu.game.haunted

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedPlayerFacade
import cz.kotu.game.haunted.model.HauntedPlayerViewState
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

    var selectedPieceIndexes by mutableStateOf(emptySet<Int>())
        private set

    // Hallway selection is client-only: it is local turn-building state and
    // is sent to the game only together with the pieces and inspected room.
    var selectedHallwayId by mutableStateOf<String?>(null)
        private set

    fun setPieceSelected(index: Int, selected: Boolean) {
        // Only the active player builds a turn; the core rejects out-of-turn
        // inspections authoritatively, this just keeps local state clean.
        if (viewState.value?.isMyTurn == false) return
        selectedPieceIndexes = if (selected) {
            selectedPieceIndexes + index
        } else {
            selectedPieceIndexes - index
        }
    }

    fun selectHallway(hallwayId: String) {
        if (actionInProgress || viewState.value?.isMyTurn == false) return
        // A hallway already holding this player's pieces may not be chosen
        // again; the board disables it too, and the core rejects it.
        val hallway = viewState.value?.hallways?.firstOrNull { it.id == hallwayId }
        if (hallway != null && hallway.strengthOf(playerId) > 0) return
        errorMessage = null
        selectedHallwayId = hallwayId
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
            val selectedPieces = selectedPieceIndexes.sorted().mapNotNull { supply.getOrNull(it) }
            actionInProgress = true
            errorMessage = null
            gameFacade.inspectRoom(hallwayId, room, selectedPieces)
                .onSuccess {
                    selectedHallwayId = null
                    selectedPieceIndexes = emptySet()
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
                    selectedPieceIndexes = emptySet()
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
