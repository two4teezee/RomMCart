package dev.argosy.core.savesync

import dev.argosy.core.api.RomMConnection
import dev.argosy.core.api.RomMSave
import dev.argosy.core.api.SyncNegotiateRequest
import dev.argosy.core.api.SyncNegotiateSave
import dev.argosy.core.db.EmulatorConfigDao
import dev.argosy.core.db.EmulatorDao
import dev.argosy.core.db.GameDao
import dev.argosy.core.db.SaveSyncDao
import dev.argosy.core.model.Emulator
import dev.argosy.core.model.Game
import dev.argosy.core.model.SaveSyncRecord
import dev.argosy.core.model.SaveSyncStatus
import dev.argosy.core.prefs.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Bidirectional save sync. Uses the negotiate API on RomM >= 4.9 and a hash-based
 * legacy path otherwise. Conflicts are surfaced for the UI to resolve. Ports the
 * essential logic of Argosy's SyncCoordinator + SaveSyncRepository.
 */
class SaveSyncEngine(
    private val connection: RomMConnection,
    private val settings: SettingsStore,
    private val gameDao: GameDao,
    private val emulatorDao: EmulatorDao,
    private val configDao: EmulatorConfigDao,
    private val saveSyncDao: SaveSyncDao,
) {
    private val handlers = listOf(RetroArchSaveHandler(), StandaloneSaveHandler())

    private val _conflicts = MutableStateFlow<List<SaveSyncRecord>>(emptyList())
    val conflicts: StateFlow<List<SaveSyncRecord>> = _conflicts.asStateFlow()

    private fun emulatorFor(game: Game): Emulator? {
        val cfg = configDao.getForGame(game.id) ?: configDao.getForPlatform(game.platformId)
        return cfg?.let { emulatorDao.getById(it.emulatorId) } ?: emulatorDao.getAll().firstOrNull()
    }

    /** Combined view of local + server saves for the Saves UI. */
    data class SavesSnapshot(
        val local: List<SaveSyncRecord>,
        val server: List<RomMSave>,
        val emulatorName: String?,
        val hasEmulator: Boolean,
        val connected: Boolean,
    )

    suspend fun snapshot(game: Game): SavesSnapshot = withContext(Dispatchers.IO) {
        val emulator = emulatorFor(game)
        if (emulator != null) scanLocal(game)
        val local = saveSyncDao.getByGame(game.id)
        // Note: intentionally omit device_id here. The saves list endpoint resolves
        // any provided device and 404s if it isn't a registered device, which would
        // otherwise hide all server saves. For display we want every save for the ROM.
        val server = if (connection.isConnected && game.rommId != null) {
            runCatching { connection.api!!.getSaves(romId = game.rommId) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        SavesSnapshot(
            local = local,
            server = server,
            emulatorName = emulator?.name,
            hasEmulator = emulator != null,
            connected = connection.isConnected,
        )
    }

    /** Downloads a specific server save to the local emulator save directory. */
    suspend fun downloadServerSave(game: Game, saveId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val emulator = emulatorFor(game) ?: error("No emulator assigned for ${game.platformSlug}")
            val handler = handlerFor(emulator) ?: error("No save handler for ${emulator.name}")
            val server = connection.api?.getSaves(romId = game.rommId) ?: emptyList()
            downloadSave(game, emulator, handler, saveId, server)
        }
    }

    /** Uploads a local save (identified by its sync record) to the server. */
    suspend fun uploadLocalSave(game: Game, record: SaveSyncRecord): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val emulator = emulatorFor(game) ?: error("No emulator assigned for ${game.platformSlug}")
            uploadSave(game, emulator, record)
        }
    }

    private fun handlerFor(emulator: Emulator): SaveHandler? = handlers.firstOrNull { it.handles(emulator) }

    /** Discovers local saves for a game and updates the sync records. */
    fun scanLocal(game: Game): List<LocalSave> {
        val emulator = emulatorFor(game) ?: return emptyList()
        val handler = handlerFor(emulator) ?: return emptyList()
        val saves = handler.findSaves(game, emulator)
        saves.forEach { local ->
            val hash = hashFile(local.file)
            val existing = saveSyncDao.getByGame(game.id).firstOrNull { it.fileName == local.file.name }
            saveSyncDao.upsert(
                (existing ?: SaveSyncRecord(
                    gameId = game.id,
                    rommId = game.rommId ?: 0,
                    emulator = local.emulator,
                    fileName = local.file.name,
                )).copy(
                    localPath = local.file.absolutePath,
                    localHash = hash,
                    localModified = local.file.lastModified(),
                    slot = local.slot,
                ),
            )
        }
        return saves
    }

    /**
     * Runs a full sync for a single game: reconcile local vs server and apply
     * uploads/downloads, flagging conflicts. Safe to call pre-launch and post-session.
     */
    suspend fun syncGame(game: Game): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!settings.current.saveSyncEnabled) return@runCatching
            val api = connection.api ?: return@runCatching
            if (game.rommId == null) return@runCatching
            val emulator = emulatorFor(game) ?: return@runCatching
            val handler = handlerFor(emulator) ?: return@runCatching

            scanLocal(game)
            val localRecords = saveSyncDao.getByGame(game.id)
            val serverSaves = api.getSaves(romId = game.rommId)

            if (connection.capabilities.supportsSyncNegotiate) {
                negotiate(game, emulator, handler, localRecords, serverSaves)
            } else {
                legacyReconcile(game, emulator, handler, localRecords, serverSaves)
            }
            _conflicts.value = saveSyncDao.getConflicts()
        }
    }

    private suspend fun negotiate(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        localRecords: List<SaveSyncRecord>,
        serverSaves: List<RomMSave>,
    ) {
        val api = connection.api ?: return
        val deviceId = settings.current.deviceId ?: return
        val payload = SyncNegotiateRequest(
            deviceId = deviceId,
            saves = localRecords.map {
                SyncNegotiateSave(
                    romId = game.rommId!!,
                    fileName = it.fileName,
                    slot = it.slot,
                    emulator = it.emulator,
                    contentHash = it.localHash,
                    updatedAt = null,
                    fileSizeBytes = it.localPath?.let { p -> File(p).length() },
                )
            },
        )
        val plan = api.syncNegotiate(payload)
        var completed = 0
        var failed = 0
        plan.operations.forEach { op ->
            val record = localRecords.firstOrNull { it.fileName == op.fileName }
            runCatching {
                when (op.action.lowercase()) {
                    "upload" -> uploadSave(game, emulator, record)
                    "download" -> downloadSave(game, emulator, handler, op.saveId, serverSaves)
                    "conflict" -> record?.let { saveSyncDao.updateStatus(it.id, SaveSyncStatus.CONFLICT) }
                    else -> {}
                }
                completed++
            }.onFailure { failed++ }
        }
        plan.sessionId?.let { runCatching { api.completeSyncSession(it, completed, failed) } }
    }

    private suspend fun legacyReconcile(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        localRecords: List<SaveSyncRecord>,
        serverSaves: List<RomMSave>,
    ) {
        for (local in localRecords) {
            val server = serverSaves.firstOrNull { it.fileName == local.fileName }
            when {
                server == null -> uploadSave(game, emulator, local)
                server.contentHash == local.localHash -> saveSyncDao.updateStatus(local.id, SaveSyncStatus.SYNCED)
                local.lastUploadedHash == local.localHash ->
                    downloadSave(game, emulator, handler, server.id, serverSaves)
                local.lastUploadedHash == null || server.contentHash == local.lastUploadedHash ->
                    uploadSave(game, emulator, local)
                else -> saveSyncDao.updateStatus(local.id, SaveSyncStatus.CONFLICT)
            }
        }
        // Server saves not present locally -> download.
        serverSaves.filter { s -> localRecords.none { it.fileName == s.fileName } }.forEach {
            downloadSave(game, emulator, handler, it.id, serverSaves)
        }
    }

    private suspend fun uploadSave(game: Game, emulator: Emulator, record: SaveSyncRecord?) {
        val api = connection.api ?: return
        val path = record?.localPath ?: return
        val file = File(path)
        if (!file.exists()) return
        val save = api.uploadSave(
            romId = game.rommId!!,
            emulator = record.emulator,
            file = file,
            deviceId = settings.current.deviceId,
            slot = record.slot,
        )
        saveSyncDao.upsert(
            record.copy(
                serverSaveId = save.id,
                serverHash = save.contentHash,
                serverUpdatedAt = save.updatedAt,
                lastUploadedHash = record.localHash,
                status = SaveSyncStatus.SYNCED,
            ),
        )
    }

    private suspend fun downloadSave(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        saveId: Long?,
        serverSaves: List<RomMSave>,
    ) {
        val api = connection.api ?: return
        val server = serverSaves.firstOrNull { it.id == saveId } ?: return
        val targetDir = handler.targetDir(game, emulator) ?: return
        val target = File(targetDir, server.fileName)
        target.parentFile?.mkdirs()
        // Use the plain content endpoint (no device_id) so downloads never 404 on an
        // unrecognized device; device attribution is a nice-to-have, not required here.
        api.downloadSaveContent(server.id, target)
        val hash = hashFile(target)
        val existing = saveSyncDao.getByGame(game.id).firstOrNull { it.fileName == server.fileName }
        saveSyncDao.upsert(
            (existing ?: SaveSyncRecord(
                gameId = game.id,
                rommId = game.rommId ?: 0,
                emulator = server.emulator,
                fileName = server.fileName,
            )).copy(
                localPath = target.absolutePath,
                localHash = hash,
                localModified = target.lastModified(),
                serverSaveId = server.id,
                serverHash = server.contentHash,
                serverUpdatedAt = server.updatedAt,
                lastUploadedHash = hash,
                status = SaveSyncStatus.SYNCED,
            ),
        )
    }

    /** User resolves a conflict by choosing local (upload) or server (download). */
    suspend fun resolveConflict(record: SaveSyncRecord, keepLocal: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val game = gameDao.getById(record.gameId) ?: return@runCatching
            val emulator = emulatorFor(game) ?: return@runCatching
            val handler = handlerFor(emulator) ?: return@runCatching
            if (keepLocal) {
                uploadSave(game, emulator, record)
            } else {
                val serverSaves = connection.api?.getSaves(romId = game.rommId) ?: emptyList()
                downloadSave(game, emulator, handler, record.serverSaveId, serverSaves)
            }
            _conflicts.value = saveSyncDao.getConflicts()
        }
    }

    private fun hashFile(file: File): String? {
        if (!file.exists()) return null
        val md = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
