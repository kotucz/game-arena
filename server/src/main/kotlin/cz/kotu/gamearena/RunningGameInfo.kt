package cz.kotu.gamearena

import cz.kotu.gamearena.model.FirebaseUid
import cz.kotu.gamearena.model.RunningGameStatus
import kotlin.time.Instant

data class RunningGameInfo(
    val id: String,
    val type: String,
    val playerUids: List<FirebaseUid>,
    val createdAt: Instant,
    val status: RunningGameStatus,
    val playerIdsByUid: Map<FirebaseUid, String> = emptyMap(),
)
