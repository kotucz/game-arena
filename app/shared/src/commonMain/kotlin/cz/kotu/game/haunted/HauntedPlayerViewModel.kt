package cz.kotu.game.haunted

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kotu.game.haunted.model.GridCoord
import cz.kotu.game.haunted.model.HauntedGameState
import cz.kotu.game.haunted.model.HauntedPlayerFacade
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal class HauntedPlayerViewModel(
    private val gameFacade: HauntedPlayerFacade,
) : ViewModel() {

    val playerId = gameFacade.playerId

    // No per-player view DTO yet: the full game state is exposed as-is.
    val gameState: StateFlow<HauntedGameState> = gameFacade.gameState

    var actionInProgress by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var selectedPieceIndexes by mutableStateOf(emptySet<Int>())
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
        viewModelScope.launch {
            actionInProgress = true
            errorMessage = null
            gameFacade.selectHallway(hallwayId)
                .onFailure { error -> errorMessage = error.message }
            actionInProgress = false
        }
    }

    fun inspectRoom(room: GridCoord) {
        if (actionInProgress) return
        val supply = gameState.value.pieceSupplies[playerId].orEmpty()
        val selectedPieces = selectedPieceIndexes.sorted().mapNotNull { supply.getOrNull(it) }
        viewModelScope.launch {
            actionInProgress = true
            errorMessage = null
            gameFacade.inspectRoom(room, selectedPieces)
                .onSuccess { selectedPieceIndexes = emptySet() }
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
