package cz.kotu.game.tricks.model

object TricksGameRules {

    fun generateDeck(config: TricksGameConfig): List<Card> {
        val colorSuits = Suit.entries.filter { !it.isTrump }
        val cards = mutableListOf<Card>()

        for (suit in colorSuits) {
            for (rankValue in 1..config.maxRank) {
                cards += Card(suit, Rank(rankValue))
            }
        }

        if (config.includeTrumpSuit) {
            for (rankValue in 1..config.trumpMaxRank) {
                cards += Card(Suit.Trump, Rank(rankValue))
            }
        }

        return cards
    }

    fun dealHands(
        players: List<TricksPlayerId>,
        shuffledDeck: List<Card>,
    ): Map<TricksPlayerId, List<Card>> {
        require(players.isNotEmpty()) { "Players list cannot be empty" }
        val hands = players.associateWith { mutableListOf<Card>() }

        shuffledDeck.forEachIndexed { index, card ->
            val player = players[index % players.size]
            hands.getValue(player).add(card)
        }

        return hands.mapValues { (_, cardList) -> cardList.sorted() }
    }

    fun isPlayLegal(
        state: TricksGameState,
        playerId: TricksPlayerId,
        card: Card,
    ): String? {
        val activeTurn = (state.phase as? TricksGamePhase.PlayerTurn)?.activePlayer
            ?: return "Game is not in a player turn phase"

        if (activeTurn != playerId) {
            return "Not your turn"
        }

        val hand = state.hands[playerId] ?: return "Player not in game"
        if (!hand.contains(card)) {
            return "Card not in player hand: $card"
        }

        val leadSuit = state.currentTrick.leadSuit
        if (leadSuit != null && card.suit != leadSuit) {
            val hasLeadSuit = hand.any { it.suit == leadSuit }
            if (hasLeadSuit) {
                return "Must follow lead suit: ${leadSuit.label}"
            }
        }

        return null
    }

    fun legalPlays(state: TricksGameState, playerId: TricksPlayerId): Set<Card> {
        val activeTurn = (state.phase as? TricksGamePhase.PlayerTurn)?.activePlayer
        if (activeTurn != playerId) return emptySet()

        val hand = state.hands[playerId] ?: return emptySet()
        val leadSuit = state.currentTrick.leadSuit ?: return hand.toSet()

        val cardsMatchingLead = hand.filter { it.suit == leadSuit }
        return if (cardsMatchingLead.isNotEmpty()) {
            cardsMatchingLead.toSet()
        } else {
            hand.toSet()
        }
    }

    fun initialGameState(
        players: List<TricksPlayerId>,
        config: TricksGameConfig = TricksGameConfig(),
        deckShuffler: (List<Card>) -> List<Card> = { it.shuffled() },
        startingPlayerId: TricksPlayerId? = null,
        goals: Map<TricksPlayerId, List<TricksGoal>>? = null,
        goalPoolShuffler: (List<TricksGoal>) -> List<TricksGoal> = { it.shuffled() },
    ): TricksGameState {
        require(players.size >= 2) { "At least 2 players required" }
        require(players.distinct().size == players.size) { "Player IDs must be unique" }
        val deck = generateDeck(config)
        val shuffled = deckShuffler(deck)
        val hands = dealHands(players, shuffled)
        val starter = startingPlayerId ?: players.first()
        require(starter in players) { "Starting player must be in the game" }
        val playerGoals = goals ?: players.associateWith { emptyList() }
        require(playerGoals.keys == players.toSet()) {
            "Goals must be assigned to every player in the game"
        }
        val availableGoals = if (goals == null) {
            generateGoals(players, hands, goalPoolShuffler)
        } else {
            emptyList()
        }
        val phase = if (availableGoals.isEmpty()) {
            TricksGamePhase.PlayerTurn(starter)
        } else {
            TricksGamePhase.GoalSelection(activePlayer = starter, startingPlayer = starter)
        }

        return TricksGameState(
            players = players,
            hands = hands,
            currentTrick = Trick(),
            completedTricks = emptyList(),
            trumpSuit = config.trumpSuit,
            phase = phase,
            goals = playerGoals,
            availableGoals = availableGoals,
        )
    }

    fun chooseGoal(
        state: TricksGameState,
        playerId: TricksPlayerId,
        goal: TricksGoal,
    ): Result<TricksGameState> {
        val selection = state.phase as? TricksGamePhase.GoalSelection
            ?: return Result.failure(IllegalStateException("Game is not in the goal selection phase"))
        if (selection.activePlayer != playerId) {
            return Result.failure(IllegalArgumentException("Not your turn to choose a goal"))
        }
        if (goal !in state.availableGoals) {
            return Result.failure(IllegalArgumentException("Goal is no longer available"))
        }

        val remainingGoals = state.availableGoals.toMutableList().apply { remove(goal) }
        val assignedGoals = state.goals + (playerId to (state.goals[playerId].orEmpty() + goal))
        val nextPhase = if (remainingGoals.isEmpty()) {
            TricksGamePhase.PlayerTurn(selection.startingPlayer)
        } else {
            val currentIndex = state.players.indexOf(playerId)
            val nextPlayer = state.players[(currentIndex + 1) % state.players.size]
            selection.copy(activePlayer = nextPlayer)
        }

        return Result.success(
            state.copy(
                goals = assignedGoals,
                availableGoals = remainingGoals,
                phase = nextPhase,
            ),
        )
    }

    fun playCard(
        state: TricksGameState,
        playerId: TricksPlayerId,
        card: Card,
    ): Result<TricksGameState> {
        val error = isPlayLegal(state, playerId, card)
        if (error != null) {
            return Result.failure(IllegalArgumentException(error))
        }

        val currentHand = state.hands.getValue(playerId)
        val updatedHand = currentHand.filterIndexed { index, c ->
            index != currentHand.indexOf(card)
        }
        val updatedHands = state.hands + (playerId to updatedHand)

        val updatedTrick = Trick(state.currentTrick.plays + PlayedCard(playerId, card))

        if (updatedTrick.plays.size == state.players.size) {
            // Trick is complete
            val winnerPlay = updatedTrick.evaluateWinner(state.trumpSuit)
                ?: return Result.failure(IllegalStateException("Unable to determine trick winner"))
            val trickWinner = winnerPlay.player
            val newCompleted = state.completedTricks + CompletedTrick(updatedTrick, trickWinner)

            val allHandsEmpty = updatedHands.values.all { it.isEmpty() }
            val nextPhase = if (allHandsEmpty) {
                val tricksWon = state.players.associateWith { id -> newCompleted.count { ct -> ct.winner == id } }
                TricksGamePhase.GameOver(tricksWon)
            } else {
                TricksGamePhase.PlayerTurn(trickWinner)
            }

            return Result.success(
                state.copy(
                    hands = updatedHands,
                    currentTrick = Trick(),
                    completedTricks = newCompleted,
                    phase = nextPhase,
                ),
            )
        } else {
            // Trick continues to next player
            val currentIndex = state.players.indexOf(playerId)
            val nextPlayer = state.players[(currentIndex + 1) % state.players.size]

            return Result.success(
                state.copy(
                    hands = updatedHands,
                    currentTrick = updatedTrick,
                    phase = TricksGamePhase.PlayerTurn(nextPlayer),
                ),
            )
        }
    }

    fun toPlayerViewState(
        state: TricksGameState,
        playerId: TricksPlayerId,
        players: List<TricksPlayer>,
    ): TricksPlayerViewState {
        require(players.size == state.players.size && players.map { it.id }.toSet() == state.players.toSet()) {
            "Player details must match the game roster"
        }
        val playersById = players.associateBy(TricksPlayer::id)
        val me = playersById[playerId]
            ?: throw IllegalArgumentException("Player $playerId is not part of this game")

        val myHand = state.hands[playerId] ?: emptyList()

        val opponents = state.players
            .filter { it != playerId }
            .map { opponentId ->
                val opponent = playersById.getValue(opponentId)
                OpponentPlayerView(
                    player = opponent,
                    cardCount = state.hands[opponentId]?.size ?: 0,
                    tricksWon = state.tricksWon(opponentId),
                )
            }

        return TricksPlayerViewState(
            myPlayer = me,
            myHand = myHand,
            opponents = opponents,
            playerOrder = state.players,
            currentTrick = state.currentTrick,
            completedTricks = state.completedTricks,
            trumpSuit = state.trumpSuit,
            phase = state.phase,
            legalPlays = legalPlays(state, playerId),
            availableGoals = state.availableGoals,
            playerGoals = state.players.map { playerId ->
                PlayerGoalsView(
                    player = playersById.getValue(playerId),
                    goals = state.goals[playerId].orEmpty().map { goal ->
                        PlayerGoalStatus(goal, state.goalAchieved(playerId, goal))
                    },
                )
            },
        )
    }

    private fun generateGoals(
        players: List<TricksPlayerId>,
        hands: Map<TricksPlayerId, List<Card>>,
        goalPoolShuffler: (List<TricksGoal>) -> List<TricksGoal>,
    ): List<TricksGoal> {
        val totalTricks = hands.values.minOfOrNull { it.size } ?: 0
        val candidates = buildList {
            hands.values.flatten().distinct().forEach { card ->
                add(TricksGoal.CaptureCard(card))
            }
            add(TricksGoal.TricksWon(TricksCountComparison.Exactly, 0))
            for (count in 1..totalTricks) {
                add(TricksGoal.TricksWon(TricksCountComparison.Exactly, count))
                add(TricksGoal.TricksWon(TricksCountComparison.FewerThan, count))
            }
            for (count in 0 until totalTricks) {
                add(TricksGoal.TricksWon(TricksCountComparison.MoreThan, count))
            }
        }
        val goalCount = players.size * GOALS_PER_PLAYER
        require(candidates.size >= goalCount) { "Not enough distinct goals to distribute" }
        return goalPoolShuffler(candidates).take(goalCount)
    }
}

private const val GOALS_PER_PLAYER = 2
