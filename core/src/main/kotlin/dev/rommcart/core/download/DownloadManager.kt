package dev.rommcart.core.download

import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.db.DownloadDao
import dev.rommcart.core.db.FirmwareDao
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.GameFileDao
import dev.rommcart.core.db.PlatformDao
import dev.rommcart.core.model.DownloadItem
import dev.rommcart.core.model.DownloadKind
import dev.rommcart.core.model.DownloadStatus
import dev.rommcart.core.model.Firmware
import dev.rommcart.core.model.Game
import dev.rommcart.core.model.GameFile
import dev.rommcart.core.prefs.SettingsStore
import dev.rommcart.core.util.sanitizeFileName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.ConcurrentHashMap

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
    private val firmwareInstaller: FirmwareInstaller,
    private val imageCache: dev.rommcart.core.cache.ImageCache,
    private val mediaStore: dev.rommcart.core.cache.MediaStore,
    private val activityLog: dev.rommcart.core.activity.ActivityLog,
    private val scope: CoroutineScope,
) {
    private val _queue = MutableStateFlow<List<DownloadItem>>(emptyList())
    val queue: StateFlow<List<DownloadItem>> = _queue.asStateFlow()

    private val semaphore = Semaphore(settings.current.maxConcurrentDownloads.coerceAtLeast(1))
    private val storageBufferBytes = 50L * 1024 * 1024

    /** Tracks the running worker per download id so [cancel] can actually interrupt it — a queued
     * item may be suspended waiting on [semaphore], and an in-progress one mid-transfer; both need
     * the coroutine itself cancelled, not just the DB row relabeled (which the run loop would
     * otherwise silently overwrite once it got its turn / finished). */
    private val activeJobs = ConcurrentHashMap<Long, Job>()

    init {
        downloadDao.resetInFlight()
        refresh()
        // resetInFlight() drops anything interrupted mid-transfer (app closed/crashed) back to
        // QUEUED — without this, those items (and any that never got a worker slot in time) would
        // just sit at QUEUED forever with nothing ever re-launching them.
        resumeQueued()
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

    /**
     * True if the game has a manual, via either of RomM's two manual models: a single-file manual
     * on the ROM itself ([Game.manualUrl]), or a folder-based ROM's file tagged with a "manual" category.
     */
    fun hasManual(game: Game): Boolean =
        game.manualUrl != null || manualGameFile(game.id) != null

    private fun manualGameFile(gameId: Long): GameFile? =
        gameFileDao.getByGame(gameId).firstOrNull { it.category?.contains("manual", ignoreCase = true) == true }

    /** Manuals live under the image-cache folder, per platform/game (mirrors covers/media). */
    private fun manualDir(game: Game): File =
        File(File(File(settings.current.effectiveImageCacheDir, "Manuals"), sanitizeFileName(game.platformSlug)), sanitizeFileName(game.title))
            .apply { mkdirs() }

    /** Deterministic on-disk path for a game's manual (shared by download and the on-device check). */
    fun manualDestFile(game: Game): File? {
        val ext = when {
            game.manualUrl != null -> game.manualUrl!!.substringAfterLast('.', "pdf").substringBefore('?').take(5)
            else -> manualGameFile(game.id)?.fileName?.substringAfterLast('.', "pdf")?.take(5)
        }?.ifBlank { "pdf" } ?: return null
        return File(manualDir(game), "manual.$ext")
    }

    /** One-time relocation of manuals from the old flat `Manuals/<platform>-<title>-manual.<ext>` layout. */
    suspend fun migrateManuals() = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val manualsRoot = File(settings.current.effectiveImageCacheDir, "Manuals")
        if (!manualsRoot.isDirectory) return@withContext
        (gameDao.getAllVisible() + gameDao.getAllHidden()).forEach { game ->
            val dest = manualDestFile(game) ?: return@forEach
            if (dest.exists()) return@forEach
            val old = File(manualsRoot, sanitizeFileName("${game.platformSlug}-${game.title}-manual.${dest.extension}"))
            if (old.isFile) runCatching { old.copyTo(dest, overwrite = true); old.delete() }
        }
    }

    /** True when the game's manual is already downloaded to the Manuals folder. */
    fun manualOnDisk(game: Game): Boolean = manualDestFile(game)?.let { it.exists() && it.length() > 0 } == true

    /**
     * Fetches the game's manual directly (not via the queue — these are typically small,
     * so there's no progress UI). Returns the local file, downloading it first if needed, into the
     * shared Manuals folder. Deliberately bypasses [runDownload]/[postProcess]: those branch on
     * [DownloadKind] in ways tuned for the game's primary ROM/discs, and reusing them here risks
     * clobbering the game's own local path.
     */
    suspend fun fetchManual(game: Game): Result<File> {
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        val dest = manualDestFile(game) ?: return Result.failure(IllegalStateException("No manual found"))
        if (dest.exists() && dest.length() > 0) return Result.success(dest)

        game.manualUrl?.let { manualUrl ->
            return runCatching { api.downloadAsset(manualUrl, dest); dest }
        }
        val file = manualGameFile(game.id) ?: return Result.failure(IllegalStateException("No manual found"))
        return runCatching {
            api.downloadRomFileContent(file.rommFileId, file.fileName, dest, 0L) { _, _ -> }
            dest
        }
    }

    /**
     * Downloads all of a game's media locally: cover art, platform logo, screenshots, and the manual.
     * Covers/logos go through [ImageCache] (recorded on the game/platform), screenshots persist to the
     * media library via [MediaStore], and the manual to the Manuals folder. Best-effort per item.
     */
    suspend fun downloadAllMedia(game: Game) {
        val api = connection.api ?: return
        // Cover + platform logo (fire-and-forget through the cache workers).
        game.urlCover?.takeIf { it.isNotBlank() }?.let { imageCache.queueCover(game.id, it) }
        platformDao.getById(game.platformId)?.let { p ->
            if (p.logoPath == null) p.urlLogo?.takeIf { it.isNotBlank() }?.let { imageCache.queueLogo(p.id, it) }
        }
        // Screenshots live only on the DETAILED rom (the library list-sync doesn't include them), so
        // fetch it here rather than relying on the persisted (empty) screenshotUrls field.
        game.rommId?.let { rommId ->
            val shots = runCatching { api.getRom(rommId) }.getOrNull()?.let { r ->
                (r.pathScreenshots + r.urlScreenshots + r.mergedScreenshots).filter { it.isNotBlank() }.distinct()
            }.orEmpty()
            shots.forEach { url ->
                val name = url.substringBefore('?').substringAfterLast('/').ifBlank { "screenshot.jpg" }
                runCatching { downloadMedia(game, url, name) }
            }
        }
        // Manual (into the shared Manuals folder), if the game has one and it isn't already local.
        if (hasManual(game) && !manualOnDisk(game)) runCatching { downloadManualTracked(game) }
    }

    /** Downloads one media asset to the library, logging it to the activity feed. Returns true on success. */
    suspend fun downloadMedia(game: Game, url: String, fileName: String): Boolean =
        activityLog.track(dev.rommcart.core.activity.ActivityCategory.MEDIA, game.title, "Media · $fileName", retry = { downloadMedia(game, url, fileName) }) {
            mediaStore.saveToLibrary(url, game.platformSlug, game.title, fileName) ?: error("Download failed")
            true
        }

    /** Downloads the manual to the Manuals folder, logging it to the activity feed. */
    private suspend fun downloadManualTracked(game: Game): java.io.File =
        activityLog.track(dev.rommcart.core.activity.ActivityCategory.MEDIA, game.title, "Manual", retry = { downloadManualTracked(game) }) {
            fetchManual(game).getOrThrow()
        }

    /** Cancels a queued (waiting on a worker slot) or in-progress download. */
    fun cancel(id: Long) {
        activeJobs[id]?.cancel()
        downloadDao.updateStatus(id, DownloadStatus.FAILED, "Cancelled")
        refresh()
    }

    fun remove(id: Long) {
        downloadDao.delete(id)
        refresh()
    }

    fun clearCompletedAndFailed() {
        downloadDao.clearCompletedAndFailed()
        refresh()
    }

    /** Re-queues and restarts every failed download item. */
    fun retryFailed() {
        downloadDao.getAll().filter { it.status == DownloadStatus.FAILED }.forEach { item ->
            downloadDao.updateStatus(item.id, DownloadStatus.QUEUED, null)
            launchWorker(item.id)
        }
        refresh()
    }

    /** Restarts any queued items (e.g. after app relaunch). */
    fun resumeQueued() {
        downloadDao.getActive().filter { it.status == DownloadStatus.QUEUED }.forEach { launchWorker(it.id) }
    }

    private fun launchWorker(id: Long) {
        val job = scope.launch(Dispatchers.IO) {
            try {
                semaphore.withPermit { runDownload(id) }
            } finally {
                activeJobs.remove(id)
            }
        }
        activeJobs[id] = job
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
            // Push byte-level progress to the UI StateFlow, throttled so a fast download doesn't
            // re-read the whole queue on every chunk. Without this the bar would only move on
            // status changes, appearing to show a status rather than live progress.
            var lastProgressRefresh = 0L
            val onProgress: suspend (Long, Long) -> Unit = { done, total ->
                downloadDao.updateProgress(id, done, if (total > 0) total else item.totalBytes)
                val now = System.currentTimeMillis()
                if (now - lastProgressRefresh >= 200) { lastProgressRefresh = now; refresh() }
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

            // Optionally pull the game's full media set once the primary ROM lands. Launched
            // separately so it doesn't hold up the download worker for the next queued item.
            if (item.kind == DownloadKind.ROM && settings.current.autoDownloadMediaOnDownload) {
                item.gameId?.let { gid ->
                    scope.launch(Dispatchers.IO) { gameDao.getById(gid)?.let { runCatching { downloadAllMedia(it) } } }
                }
            }
        } catch (e: CancellationException) {
            // cancel() already set the row to FAILED/"Cancelled" — rethrow rather than treating this
            // as a generic failure, so the coroutine's own cancellation isn't silently swallowed.
            throw e
        } catch (e: Exception) {
            downloadDao.updateStatus(id, DownloadStatus.FAILED, e.message?.take(200))
        }
        refresh()
    }

    private fun postProcess(item: DownloadItem, target: File, destDir: File) {
        when (item.kind) {
            DownloadKind.FIRMWARE -> {
                firmwareDao.setLocalPath(item.rommId, target.absolutePath)
                // The BIOS folder is our store, not a place any emulator reads. Mirror into each
                // RetroArch install's system_directory or the download accomplishes nothing.
                runCatching { firmwareInstaller.syncToEmulatorSystemDirs() }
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

        // Record the per-file local path whenever we fetched a specific RomFile (disc or variant),
        // so the multi-file picker knows which files are on disk.
        if (item.rommFileId != null) {
            gameFileDao.getByGame(gameId)
                .firstOrNull { it.rommFileId == item.rommFileId }
                ?.let { gameFileDao.setLocalPath(it.id, romPath.absolutePath) }
        }

        when {
            item.kind == DownloadKind.DISC -> assembleM3uIfComplete(game, destDir)
            // A specific alternate file (translation/hack/base variant): make it the active file to play.
            item.kind == DownloadKind.ROM_FILE -> gameDao.setLocalPath(gameId, romPath.absolutePath, romPath.length())
            game.isMultiDisc -> assembleM3uIfComplete(game, destDir)
            else -> gameDao.setLocalPath(gameId, romPath.absolutePath, romPath.length())
        }
    }

    /**
     * All of a game's downloadable files (base + variants + discs), with each file's localPath
     * reconciled against the on-disk folder. A library sync resets stored per-file paths, which would
     * otherwise hide the multi-file play picker after a reboot until files are re-downloaded — so we
     * re-derive (and persist) the path from disk here for anything actually present.
     */
    fun filesFor(game: Game): List<GameFile> {
        val files = gameFileDao.getByGame(game.id)
        if (files.isEmpty()) return files
        val onDisk = gameDownloadDir(game).listFiles()?.filter { it.isFile }.orEmpty()
        return files.map { f ->
            if (f.localPath != null && File(f.localPath).exists()) return@map f
            val s = sanitizeFileName(f.fileName)
            val match = onDisk.firstOrNull { it.name == s }
                ?: onDisk.firstOrNull { it.name.substringBeforeLast('.') == s.substringBeforeLast('.') }
            when {
                match != null -> { gameFileDao.setLocalPath(f.id, match.absolutePath); f.copy(localPath = match.absolutePath) }
                else -> f.copy(localPath = null) // stored path is gone from disk
            }
        }
    }

    /** The on-disk folder a game's files download into (mirrors [resolveDestDir]). */
    fun gameDownloadDir(game: Game): File {
        val base = platformDao.getById(game.platformId)?.customRomPath ?: settings.current.effectiveRomsDir
        return File(File(base, game.platformSlug), sanitizeFileName(game.title))
    }

    data class DiskScanResult(val gamesMatched: Int, val firmwareMatched: Int)

    /**
     * Reconciles the library against files already sitting in the RomMCart directories. After a fresh
     * install or a desync, a game whose ROM is on disk (in the expected `{roms}/{platform}/{title}/` layout)
     * but was never recorded shows as not-installed; likewise for BIOS files in the BIOS dir. This records
     * the local path for every such match so they register as installed. It never downloads or deletes
     * anything, and skips games/firmware already marked present.
     */
    fun scanInstalledFromDisk(): DiskScanResult {
        var gamesMatched = 0
        gameDao.getAll().forEach { game ->
            val hasRom = game.localPath?.let { File(it).exists() } == true
            val hasM3u = game.m3uPath?.let { File(it).exists() } == true
            if (hasRom || hasM3u) return@forEach
            val dir = gameDownloadDir(game)
            if (!dir.isDirectory) return@forEach

            // Reconcile any per-file (disc/variant) paths present on disk first.
            val reconciled = runCatching { filesFor(game) }.getOrDefault(emptyList())
            val localDiscs = reconciled.mapNotNull { it.localPath?.let(::File) }.filter { it.exists() }

            // Multi-disc: use an existing .m3u playlist, or build one when every disc is present.
            val existingM3u = dir.listFiles()?.firstOrNull { it.extension.equals("m3u", ignoreCase = true) }
            when {
                existingM3u != null -> {
                    gameDao.setMultiDisc(game.id, true, existingM3u.absolutePath)
                    gamesMatched++
                }
                localDiscs.size >= 2 && M3uManager.needsM3u(game.platformSlug) -> {
                    val m3u = runCatching { M3uManager.generate(dir, sanitizeFileName(game.title), localDiscs) }.getOrNull()
                    if (m3u != null) { gameDao.setMultiDisc(game.id, true, m3u.absolutePath); gamesMatched++ }
                }
                else -> {
                    val primary = findPrimaryRom(game, dir)
                    if (primary != null) { gameDao.setLocalPath(game.id, primary.absolutePath, primary.length()); gamesMatched++ }
                }
            }
        }

        var firmwareMatched = 0
        val biosDir = File(settings.current.effectiveBiosDir)
        if (biosDir.isDirectory) {
            val onDisk = biosDir.listFiles()?.filter { it.isFile }?.associateBy { it.name }.orEmpty()
            if (onDisk.isNotEmpty()) {
                platformDao.getAll().forEach { platform ->
                    firmwareDao.getByPlatform(platform.id).forEach { fw ->
                        if (fw.localPath?.let { File(it).exists() } == true) return@forEach
                        val match = onDisk[sanitizeFileName(fw.fileName)] ?: onDisk[fw.fileName]
                        if (match != null) { firmwareDao.setLocalPath(fw.rommId, match.absolutePath); firmwareMatched++ }
                    }
                }
            }
        }
        return DiskScanResult(gamesMatched, firmwareMatched)
    }

    /** Best-guess primary ROM inside a game's folder: an image descriptor, the exact server file, else the largest non-sidecar file. */
    private fun findPrimaryRom(game: Game, dir: File): File? {
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp", ignoreCase = true) } ?: return null
        if (files.isEmpty()) return null
        // A disc descriptor is the entry point, not its (larger) data track — prefer it.
        for (ext in listOf("cue", "gdi", "ccd")) files.firstOrNull { it.extension.equals(ext, ignoreCase = true) }?.let { return it }
        // Exact match to the server's file name (single file / zip-as-rom / not extracted).
        if (game.fileName.isNotBlank()) files.firstOrNull { it.name == sanitizeFileName(game.fileName) }?.let { return it }
        // Otherwise the largest non-sidecar file (covers archives that were already extracted).
        val sidecar = setOf("sav", "srm", "rtc", "flash", "eep", "mcr", "mcd", "dsv", "bkr", "png", "jpg", "jpeg", "txt", "xml", "nfo", "m3u")
        return files
            .filter { it.extension.lowercase() !in sidecar && !it.name.contains(".state", ignoreCase = true) }
            .maxByOrNull { it.length() }
    }

    /**
     * Of the given server [serverFileNames], which are actually present in the game's on-disk folder —
     * covering files downloaded in a prior session that were never recorded in the DB. Matches on the
     * sanitized name, and on the base name too so an archive that was extracted still counts.
     */
    fun downloadedServerFiles(game: Game, serverFileNames: List<String>): Set<String> {
        val onDisk = gameDownloadDir(game).listFiles()?.filter { it.isFile }?.map { it.name }?.toSet().orEmpty()
        if (onDisk.isEmpty()) return emptySet()
        val bases = onDisk.mapTo(HashSet()) { it.substringBeforeLast('.') }
        return serverFileNames.filterTo(HashSet()) { name ->
            val s = sanitizeFileName(name)
            s in onDisk || s.substringBeforeLast('.') in bases
        }
    }

    /** True when the game has alternate playable versions (translation/hack/…) worth a picker. */
    fun hasVariants(game: Game): Boolean = gameFileDao.getByGame(game.id).any { it.isVariant }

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
