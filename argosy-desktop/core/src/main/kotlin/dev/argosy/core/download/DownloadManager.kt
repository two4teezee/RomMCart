package dev.argosy.core.download

import dev.argosy.core.api.RomMConnection
import dev.argosy.core.db.DownloadDao
import dev.argosy.core.db.FirmwareDao
import dev.argosy.core.db.GameDao
import dev.argosy.core.db.GameFileDao
import dev.argosy.core.db.PlatformDao
import dev.argosy.core.model.DownloadItem
import dev.argosy.core.model.DownloadKind
import dev.argosy.core.model.DownloadStatus
import dev.argosy.core.model.Firmware
import dev.argosy.core.model.Game
import dev.argosy.core.prefs.SettingsStore
import dev.argosy.core.util.sanitizeFileName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

/**
 * Persistent download queue with N-concurrent workers, resume support, storage
 * gating, and post-download extraction + m3u assembly. Ports Argosy's coroutine
 * (non-WorkManager) DownloadManager.
 */
class DownloadManager(
    private val connection: RomMConnection,
    private val settings: SettingsStore,
    private val downloadDao: DownloadDao,
    private val gameDao: GameDao,
    private val gameFileDao: GameFileDao,
    private val platformDao: PlatformDao,
    private val firmwareDao: FirmwareDao,
    private val scope: CoroutineScope,
) {
    private val _queue = MutableStateFlow<List<DownloadItem>>(emptyList())
    val queue: StateFlow<List<DownloadItem>> = _queue.asStateFlow()

    private val semaphore = Semaphore(settings.current.maxConcurrentDownloads.coerceAtLeast(1))
    private val storageBufferBytes = 50L * 1024 * 1024

    init {
        downloadDao.resetInFlight()
        refresh()
    }

    private fun refresh() {
        _queue.value = downloadDao.getAll()
    }

    /** Enqueues a game's primary content download. */
    fun enqueueGame(game: Game) {
        if (game.rommId == null) return
        val existing = downloadDao.getActive().any { it.gameId == game.id && it.kind == DownloadKind.ROM }
        if (existing) return
        val id = downloadDao.insert(
            DownloadItem(
                gameId = game.id,
                rommId = game.rommId,
                platformSlug = game.platformSlug,
                title = game.title,
                fileName = game.fileName,
                kind = DownloadKind.ROM,
                totalBytes = game.fileSizeBytes ?: 0,
            ),
        )
        refresh()
        launchWorker(id)
    }

    /** Enqueues an individual RomFile (disc/DLC/update). */
    fun enqueueGameFile(game: Game, rommFileId: Long, fileName: String, sizeBytes: Long, discIndex: Int?) {
        if (game.rommId == null) return
        val id = downloadDao.insert(
            DownloadItem(
                gameId = game.id,
                rommId = game.rommId,
                rommFileId = rommFileId,
                platformSlug = game.platformSlug,
                title = game.title,
                fileName = fileName,
                kind = if (discIndex != null) DownloadKind.DISC else DownloadKind.ROM_FILE,
                totalBytes = sizeBytes,
            ),
        )
        refresh()
        launchWorker(id)
    }

    fun enqueueFirmware(fw: Firmware, platformSlug: String) {
        val id = downloadDao.insert(
            DownloadItem(
                gameId = null,
                rommId = fw.rommId,
                platformSlug = platformSlug,
                title = fw.fileName,
                fileName = fw.fileName,
                kind = DownloadKind.FIRMWARE,
                totalBytes = fw.fileSizeBytes,
            ),
        )
        refresh()
        launchWorker(id)
    }

    fun cancel(id: Long) {
        downloadDao.updateStatus(id, DownloadStatus.FAILED, "Cancelled")
        refresh()
    }

    fun remove(id: Long) {
        downloadDao.delete(id)
        refresh()
    }

    fun clearCompleted() {
        downloadDao.clearCompleted()
        refresh()
    }

    /** Restarts any queued items (e.g. after app relaunch). */
    fun resumeQueued() {
        downloadDao.getActive().filter { it.status == DownloadStatus.QUEUED }.forEach { launchWorker(it.id) }
    }

    private fun launchWorker(id: Long) = scope.launch(Dispatchers.IO) {
        semaphore.withPermit { runDownload(id) }
    }

    private suspend fun runDownload(id: Long) {
        val item = downloadDao.getAll().firstOrNull { it.id == id } ?: return
        val api = connection.api ?: run {
            downloadDao.updateStatus(id, DownloadStatus.FAILED, "Not connected")
            refresh(); return
        }

        val destDir = resolveDestDir(item)
        if (!hasStorage(destDir, item.totalBytes)) {
            downloadDao.updateStatus(id, DownloadStatus.WAITING_FOR_STORAGE)
            refresh(); return
        }
        destDir.mkdirs()

        val target = File(destDir, sanitizeFileName(item.fileName))
        val temp = File(destDir, sanitizeFileName(item.fileName) + ".tmp")
        val resumeFrom = if (temp.exists()) temp.length() else 0L

        downloadDao.updateStatus(id, DownloadStatus.DOWNLOADING)
        refresh()

        try {
            val onProgress: suspend (Long, Long) -> Unit = { done, total ->
                downloadDao.updateProgress(id, done, if (total > 0) total else item.totalBytes)
            }
            when (item.kind) {
                DownloadKind.ROM -> api.downloadRomContent(item.rommId, item.fileName, temp, resumeFrom, onProgress)
                DownloadKind.ROM_FILE, DownloadKind.DISC ->
                    api.downloadRomFileContent(item.rommFileId!!, item.fileName, temp, resumeFrom, onProgress)
                DownloadKind.FIRMWARE -> api.downloadFirmware(item.rommId, item.fileName, temp, onProgress)
            }

            if (temp.length() < MIN_ROM_SIZE && item.kind != DownloadKind.FIRMWARE) {
                throw IllegalStateException("Downloaded file too small (${temp.length()} bytes)")
            }
            temp.copyTo(target, overwrite = true)
            temp.delete()

            postProcess(item, target, destDir)

            downloadDao.updateStatus(id, DownloadStatus.COMPLETED)
        } catch (e: Exception) {
            downloadDao.updateStatus(id, DownloadStatus.FAILED, e.message?.take(200))
        }
        refresh()
    }

    private fun postProcess(item: DownloadItem, target: File, destDir: File) {
        when (item.kind) {
            DownloadKind.FIRMWARE -> {
                firmwareDao.setLocalPath(item.rommId, target.absolutePath)
                return
            }
            else -> {}
        }

        var romPath = target
        // Extract archives unless the platform uses zip-as-rom.
        if (Extractor.isArchive(target) && !Extractor.usesZipAsRom(item.platformSlug)) {
            downloadDaoSafeExtract(item, target, destDir)?.let { romPath = it }
        }

        val gameId = item.gameId ?: return
        val game = gameDao.getById(gameId) ?: return

        if (item.kind == DownloadKind.DISC || game.isMultiDisc) {
            gameFileDao.getByGame(gameId)
                .firstOrNull { it.rommFileId == item.rommFileId }
                ?.let { gameFileDao.setLocalPath(it.id, romPath.absolutePath) }
            assembleM3uIfComplete(game, destDir)
        } else {
            gameDao.setLocalPath(gameId, romPath.absolutePath, romPath.length())
        }
    }

    private fun downloadDaoSafeExtract(item: DownloadItem, archive: File, destDir: File): File? =
        runCatching {
            val extracted = Extractor.extract(archive, destDir)
            archive.delete()
            // Choose the largest extracted file as the primary ROM.
            extracted.maxByOrNull { it.length() }
        }.getOrNull()

    private fun assembleM3uIfComplete(game: Game, destDir: File) {
        if (!M3uManager.needsM3u(game.platformSlug)) return
        val files = gameFileDao.getByGame(game.id)
        val localDiscs = files.mapNotNull { it.localPath?.let(::File) }.filter { it.exists() }
        if (localDiscs.size >= 2 && localDiscs.size == files.size) {
            val m3u = M3uManager.generate(destDir, sanitizeFileName(game.title), localDiscs)
            if (m3u != null) gameDao.setMultiDisc(game.id, true, m3u.absolutePath)
        }
    }

    private fun resolveDestDir(item: DownloadItem): File {
        if (item.kind == DownloadKind.FIRMWARE) {
            return File(settings.current.effectiveBiosDir)
        }
        val platform = item.gameId?.let { gid -> gameDao.getById(gid)?.platformId }?.let { platformDao.getById(it) }
        val base = platform?.customRomPath ?: settings.current.effectiveRomsDir
        val gameFolder = sanitizeFileName(item.title)
        return File(File(base, item.platformSlug), gameFolder)
    }

    private fun hasStorage(dir: File, needed: Long): Boolean {
        val usable = (dir.parentFile ?: dir).let { if (it.exists()) it.usableSpace else File(System.getProperty("user.home")).usableSpace }
        return usable > needed + storageBufferBytes
    }

    companion object {
        const val MIN_ROM_SIZE = 1024L
    }
}
