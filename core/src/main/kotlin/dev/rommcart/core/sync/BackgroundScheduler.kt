package dev.rommcart.core.sync

import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.savesync.SaveSyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * In-app periodic scheduler that replaces Android WorkManager. Runs save sync and
 * connection health checks on fixed intervals while the app is alive.
 */
class BackgroundScheduler(
    private val connection: RomMConnection,
    private val gameDao: GameDao,
    private val saveSyncEngine: SaveSyncEngine,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null

    fun start() {
        if (job != null) return
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(HEARTBEAT_INTERVAL_MS)
                connection.checkConnection()
                if (connection.isConnected) {
                    delay(1000)
                    runCatching { syncAllSaves() }
                }
            }
        }
    }

    private suspend fun syncAllSaves() {
        // Sync saves for downloaded games only (those with a local path).
        gameDao.getAllVisible().filter { it.isDownloaded && it.rommId != null }.forEach { game ->
            saveSyncEngine.syncGame(game)
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    companion object {
        private const val HEARTBEAT_INTERVAL_MS = 5 * 60 * 1000L
    }
}
