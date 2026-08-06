package dev.rommcart.core.savesync

import dev.rommcart.core.model.Game
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.nio.file.FileSystems
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds
import java.nio.file.WatchService
import kotlin.io.path.exists

/**
 * Watches emulator save directories during an active session using
 * java.nio.WatchService (replaces Android's FileObserver). On change, re-scans
 * the game's local saves so post-session sync uploads the latest.
 */
class SaveWatcher(
    private val engine: SaveSyncEngine,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var watchService: WatchService? = null

    fun start(game: Game, dirs: List<Path>) {
        stop()
        val validDirs = dirs.filter { it.exists() }
        if (validDirs.isEmpty()) return
        job = scope.launch(Dispatchers.IO) {
            val ws = FileSystems.getDefault().newWatchService()
            watchService = ws
            validDirs.forEach { dir ->
                runCatching {
                    dir.register(
                        ws,
                        StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_MODIFY,
                    )
                }
            }
            try {
                while (true) {
                    val key = ws.take()
                    if (key.pollEvents().isNotEmpty()) {
                        engine.rescanLocal(game)
                    }
                    if (!key.reset()) break
                }
            } catch (_: InterruptedException) {
            } catch (_: java.nio.file.ClosedWatchServiceException) {
            }
        }
    }

    fun stop() {
        runCatching { watchService?.close() }
        watchService = null
        job?.cancel()
        job = null
    }
}
