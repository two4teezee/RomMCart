package dev.rommcart.core.emulator

import dev.rommcart.core.api.PlaySessionPayload
import dev.rommcart.core.api.PlaySessionsIngestRequest
import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.PlaySessionDao
import dev.rommcart.core.model.Game
import dev.rommcart.core.model.PlaySession
import dev.rommcart.core.prefs.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

/**
 * Watches a launched emulator process; on exit records a [PlaySession], updates
 * play stats, and (when supported) batches sessions to RomM. Optional listeners
 * fire on session start/end so save-sync can hook pre-launch/post-session.
 */
class PlaySessionTracker(
    private val connection: RomMConnection,
    private val settings: SettingsStore,
    private val gameDao: GameDao,
    private val playSessionDao: PlaySessionDao,
    private val scope: CoroutineScope,
) {
    private val _activeGame = MutableStateFlow<Game?>(null)
    val activeGame: StateFlow<Game?> = _activeGame.asStateFlow()

    var onSessionEnd: (suspend (Game) -> Unit)? = null

    /** Begins tracking. Returns immediately; monitors the process on a bg coroutine. */
    fun track(game: Game, process: Process) {
        _activeGame.value = game
        val start = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            runCatching { process.waitFor() }
            val end = System.currentTimeMillis()
            val durationMs = (end - start).coerceAtLeast(0)
            recordSession(game, start, end, durationMs)
            _activeGame.value = null
            onSessionEnd?.invoke(gameDao.getById(game.id) ?: game)
            uploadPending()
        }
    }

    private fun recordSession(game: Game, start: Long, end: Long, durationMs: Long) {
        val minutes = (durationMs / 60000).toInt()
        gameDao.recordPlay(game.id, minutes, end)
        playSessionDao.insert(
            PlaySession(
                gameId = game.id,
                rommId = game.rommId,
                startTime = start,
                endTime = end,
                durationMs = durationMs,
            ),
        )
    }

    /** Uploads any pending sessions to RomM (>= 4.9). */
    suspend fun uploadPending() = withContext(Dispatchers.IO) {
        val api = connection.api ?: return@withContext
        if (!connection.capabilities.supportsPlaySessionIngest) return@withContext
        val pending = playSessionDao.getPendingUpload()
        if (pending.isEmpty()) return@withContext
        val deviceId = settings.current.deviceId
        pending.chunked(100).forEach { batch ->
            val payload = PlaySessionsIngestRequest(
                deviceId = deviceId,
                sessions = batch.map {
                    PlaySessionPayload(
                        romId = it.rommId,
                        startTime = Instant.ofEpochMilli(it.startTime).toString(),
                        endTime = Instant.ofEpochMilli(it.endTime).toString(),
                        durationMs = it.durationMs,
                    )
                },
            )
            runCatching { api.ingestPlaySessions(payload) }
                .onSuccess { playSessionDao.markUploaded(batch.map { it.id }) }
        }
    }
}
