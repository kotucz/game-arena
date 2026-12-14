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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class HauntedPlayerViewModel(
    private val gameFacade: HauntedPlayerFacade,
) : ViewModel() {

    val playerId = gameFacade.playerId

    // Sanitized per-player view: hidden room cards and other players'
    // knowledge never reach the UI.
    val viewState: Flow<HauntedPlayerViewState> = gameFacade.viewState

    /** Sanitized view before the first emission, for Compose collection. */
    val initialViewState: HauntedPlayerViewState = gameFacade.initialViewState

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
        selectedPieceIndexes = if (selected) {
            selectedPieceIndexes + index
        } else {
            selectedPieceIndexes - index
        }
    }

    fun selectHallway(hallwayId: String) {
        if (actionInProgress) return
        errorMessage = null
        selectedHallwayId = hallwayId
    }

    fun inspectRoom(room: GridCoord) {
        if (actionInProgress) return
        val hallwayId = selectedHallwayId ?: run {
            errorMessage = "Select a hallway first."
            return
        }
        viewModelScope.launch {
            val supply = viewState.first().mySupply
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

    /**
     * Cancels this ViewModel's scope when it is no longer owned by a game.
     * [ViewModel.clear] is internal to the lifecycle library, so manually
     * stored ViewModels cannot be cleared through a [androidx.lifecycle.ViewModelStore].
     */
    internal fun release() {
        viewModelScope.cancel()
    }
}
