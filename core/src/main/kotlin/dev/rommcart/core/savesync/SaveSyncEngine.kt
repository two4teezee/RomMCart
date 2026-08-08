package dev.rommcart.core.savesync

import dev.rommcart.core.activity.ActivityCategory
import dev.rommcart.core.activity.ActivityDirection
import dev.rommcart.core.activity.ActivityStatus
import dev.rommcart.core.api.RomMApi
import dev.rommcart.core.api.RomMApiException
import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.api.RomMSave
import dev.rommcart.core.api.RomMState
import dev.rommcart.core.api.SyncNegotiateRequest
import dev.rommcart.core.api.SyncNegotiateSave
import dev.rommcart.core.db.EmulatorConfigDao
import dev.rommcart.core.db.EmulatorDao
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.PlatformDao
import dev.rommcart.core.db.SaveSyncDao
import dev.rommcart.core.emulator.EmulatorRegistry
import dev.rommcart.core.model.Emulator
import dev.rommcart.core.model.EmulatorKind
import dev.rommcart.core.model.Game
import dev.rommcart.core.model.SaveKind
import dev.rommcart.core.model.SaveSyncRecord
import dev.rommcart.core.model.SaveSyncStatus
import dev.rommcart.core.prefs.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.File
import java.util.concurrent.ConcurrentHashMap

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
    private val platformDao: PlatformDao,
    private val saveSyncDao: SaveSyncDao,
    private val activityLog: dev.rommcart.core.activity.ActivityLog,
) {
    private val log = LoggerFactory.getLogger("dev.rommcart.core.savesync.SaveSyncEngine")

    private val handlers = listOf(RetroArchSaveHandler(), StandaloneSaveHandler())

    // Seeded from the DB rather than empty: conflicts outlive the process that recorded them, and a
    // cold start otherwise reports "no conflicts" while rows sit unresolved.
    private val _conflicts = MutableStateFlow(runCatching { saveSyncDao.getConflicts() }.getOrDefault(emptyList()))
    val conflicts: StateFlow<List<SaveSyncRecord>> = _conflicts.asStateFlow()

    fun refreshConflicts() {
        _conflicts.value = saveSyncDao.getConflicts()
    }

    // Some RomM servers/clients historically stored save-states as slotted saves; keep them out of
    // the saves view (matching the Android client) so states only ever appear under the states tab.
    private val stateShapedName = Regex("\\.state\\d*(\\.zip)?$", RegexOption.IGNORE_CASE)

    private fun filterOutStateShaped(saves: List<RomMSave>): List<RomMSave> =
        saves.filterNot { s -> s.slot?.startsWith("state_") == true || stateShapedName.containsMatchIn(s.fileName) }

    /** The registered device id, or null when this device hasn't been registered (blank counts as none). */
    private fun deviceId(): String? = settings.current.deviceId?.takeUnless { it.isBlank() }

    /**
     * One lock per game, so the background scheduler, the save watcher and user-initiated syncs can't
     * interleave on the same game — reconcile reads the DB, decides, then writes, and a concurrent
     * [scanLocal] mutating records underneath it produces decisions from a state that no longer holds.
     *
     * This serializes THIS process only. It does not close the cross-device race (another device can
     * still upload between our preflight and the server evaluating its guard — RomM's API offers no
     * compare-and-swap), and it does not cover two launcher instances sharing one SQLite file.
     */
    private val gameLocks = ConcurrentHashMap<Long, Mutex>()

    private fun lockFor(gameId: Long): Mutex = gameLocks.computeIfAbsent(gameId) { Mutex() }

    /**
     * [Mutex] is not reentrant, so the discipline is: public entry points take the lock, internal
     * helpers never do. A helper that needs to be reachable from both takes an unlocked `*Internal` form.
     */
    private suspend fun <T> withGameLock(gameId: Long, block: suspend () -> T): T =
        lockFor(gameId).withLock { block() }

    /** Returns null instead of queueing when the game is already being synced. */
    private suspend fun <T> withGameLockOrNull(gameId: Long, block: suspend () -> T): T? {
        val mutex = lockFor(gameId)
        if (!mutex.tryLock()) return null
        return try {
            block()
        } finally {
            mutex.unlock()
        }
    }

    private companion object {
        // Matches the Android client so both clients share the same default save channel.
        const val DEFAULT_SLOT = "autosave"

        // Depth of per-slot history the server keeps for us. This is the recovery window for a save
        // that gets superseded despite the upload guard, so it's deliberately deeper than the
        // Android client's 10. RomM clamps to MAX_AUTOCLEANUP_LIMIT (100 by default).
        const val AUTOCLEANUP_LIMIT = 25
    }

    /**
     * Resolves the emulator whose savesDir/statesDir local saves/states should be read from and
     * written to for [game]. Prefers an explicit per-game or per-platform assignment; if there
     * isn't one, falls back to [EmulatorRegistry.autoSelect] — the exact same platform-aware guess
     * [dev.rommcart.core.emulator.GameLauncher] uses to pick which emulator actually launches the
     * game, so saves/states are never resolved against a different emulator than the one playing it.
     */
    private fun emulatorFor(game: Game): Emulator? {
        val cfg = configDao.getForGame(game.id) ?: configDao.getForPlatform(game.platformId)
        val base = cfg?.let { c -> emulatorDao.getById(c.emulatorId) }
            ?: EmulatorRegistry.autoSelect(game.platformSlug, emulatorDao.getAll())
        return base?.let { withSaveDirOverrides(game, it) }
    }

    /**
     * Applies the effective saves/states dir overrides onto [emulator], so every handler lookup
     * ([SaveHandler.findLocal] / [SaveHandler.targetDir], which read the emulator's dirs) honors them
     * transparently. Precedence for saves: per-game override → per-platform override → the emulator's own
     * dir. States use the per-platform override (there's no per-game states override).
     */
    private fun withSaveDirOverrides(game: Game, emulator: Emulator): Emulator {
        val platform = platformDao.getById(game.platformId)
        val saves = game.customSavesPath?.takeIf { it.isNotBlank() }
            ?: platform?.customSavesPath?.takeIf { it.isNotBlank() }
            ?: emulator.savesDir
        val states = platform?.customStatesPath?.takeIf { it.isNotBlank() } ?: emulator.statesDir
        return emulator.copy(savesDir = saves, statesDir = states)
    }

    /** True only when the user explicitly assigned an emulator (per-game or per-platform) — as opposed to [emulatorFor]'s auto-selected fallback. */
    private fun hasExplicitEmulatorConfig(game: Game): Boolean =
        (configDao.getForGame(game.id) ?: configDao.getForPlatform(game.platformId)) != null

    /**
     * Resolves the libretro core assigned to [game], the same chain [dev.rommcart.core.emulator.GameLauncher]
     * uses to pick which core actually plays it — so RetroArch save/state subfolder lookups
     * ([RetroArchCoreFolders]) agree with what really wrote/will write those files.
     */
    private fun coreIdFor(game: Game): String? {
        val cfg = configDao.getForGame(game.id) ?: configDao.getForPlatform(game.platformId)
        return cfg?.coreId ?: EmulatorRegistry.defaultCore(game.platformSlug)
    }

    /**
     * The `emulator` label sent to the server on upload. RomM namespaces saves/states by this
     * string on disk, so it must match what other clients send to interoperate. The Android client
     * sends the libretro core id for RetroArch (e.g. "mgba") and the emulator id for standalone
     * emulators — we mirror that exactly.
     */
    private fun serverEmulatorFor(game: Game, emulator: Emulator): String =
        if (emulator.kind == EmulatorKind.RETROARCH) {
            normalizeCore(coreIdFor(game) ?: "retroarch")
        } else {
            emulator.id
        }

    /** Strips the GLES variant suffix RetroArch appends to some cores (e.g. mupen64plus_next_gles2). */
    private fun normalizeCore(core: String): String =
        core.removeSuffix("_gles2").removeSuffix("_gles3")

    /** Removes RomM's server-side " [YYYY-MM-DD_HH-MM-SS]" datetime tag from a slotted save filename. */
    private fun stripDatetimeTag(name: String): String =
        name.replace(Regex(" \\[\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}]"), "")

    /**
     * Combined view of local + server saves AND states for the Saves UI. Kept as separate
     * save/state lists throughout — RomM treats them as two distinct resources (separate
     * endpoints, separate ids), so this client does too rather than lumping them together.
     */
    data class SavesSnapshot(
        val local: List<SaveSyncRecord>,
        val server: List<RomMSave>,
        val localStates: List<SaveSyncRecord>,
        val serverStates: List<RomMState>,
        val emulatorName: String?,
        val hasEmulator: Boolean,
        /** False when [emulatorName] is only an auto-selected guess, not something the user assigned. */
        val emulatorAssigned: Boolean,
        val connected: Boolean,
        /** Non-null when the server save/state fetch failed — lets the UI distinguish error from empty. */
        val serverError: String? = null,
        val serverStatesError: String? = null,
        /** True when this game has no server counterpart (rommId null) — nothing to sync. */
        val localOnly: Boolean = false,
    )

    /** Count of known local save + state records for a game (for the Save Data tab badge). */
    fun localRecordCount(gameId: Long): Int = saveSyncDao.getByGame(gameId).count { it.localPath != null }

    /** Game ids that have at least one save file / save state (for the library filters). */
    fun gameIdsWithSaves(): Set<Long> = saveSyncDao.gameIdsWith(SaveKind.SAVE)
    fun gameIdsWithSaveStates(): Set<Long> = saveSyncDao.gameIdsWith(SaveKind.STATE)

    suspend fun snapshot(game: Game): SavesSnapshot = withGameLock(game.id) { snapshotInternal(game) }

    private suspend fun snapshotInternal(game: Game): SavesSnapshot = withContext(Dispatchers.IO) {
        val emulator = emulatorFor(game)
        // Local scanning must never take down the server-side view — a filesystem/config quirk on
        // one game's local save folder shouldn't hide what's on the server for every game.
        if (emulator != null) runCatching { scanLocal(game) }.onFailure { log.warn("Local scan failed for {}: {}", game.fileName, it.message) }
        // Tombstones exist only to preserve a sync baseline; the Saves UI lists real files.
        val local = saveSyncDao.getByGame(game.id, SaveKind.SAVE).filter { it.localPath != null }
        val localStates = saveSyncDao.getByGame(game.id, SaveKind.STATE).filter { it.localPath != null }
        val canFetch = connection.isConnected && game.rommId != null
        // Note: intentionally omit device_id here. The saves list endpoint resolves
        // any provided device and 404s if it isn't a registered device, which would
        // otherwise hide all server saves. For display we want every save for the ROM.
        // Fold rather than swallow: a fetch failure must be distinguishable from "server has none",
        // otherwise an expired token reads as an empty library (the bug this whole change fixes).
        var serverError: String? = null
        val server = if (canFetch) {
            runCatching { connection.api!!.getSaves(romId = game.rommId) }.getOrElse {
                serverError = it.message ?: "Failed to load server saves"
                log.warn("getSaves failed for rom {}: {}", game.rommId, it.message)
                emptyList()
            }
        } else {
            emptyList()
        }
        var serverStatesError: String? = null
        val serverStates = if (canFetch) {
            runCatching { connection.api!!.getStates(romId = game.rommId) }.getOrElse {
                serverStatesError = it.message ?: "Failed to load server states"
                log.warn("getStates failed for rom {}: {}", game.rommId, it.message)
                emptyList()
            }
        } else {
            emptyList()
        }
        SavesSnapshot(
            local = local,
            server = filterOutStateShaped(server),
            localStates = localStates,
            serverStates = serverStates,
            emulatorName = emulator?.name,
            hasEmulator = emulator != null,
            emulatorAssigned = hasExplicitEmulatorConfig(game),
            connected = connection.isConnected,
            serverError = serverError,
            serverStatesError = serverStatesError,
            localOnly = game.rommId == null,
        )
    }

    /** Downloads a specific server save to the local emulator save directory. */
    suspend fun downloadServerSave(game: Game, saveId: Long): Result<Unit> =
        withGameLock(game.id) { downloadServerSaveInternal(game, saveId) }

    private suspend fun downloadServerSaveInternal(game: Game, saveId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val emulator = emulatorFor(game) ?: error("No emulator assigned for ${game.platformSlug}")
            val handler = handlerFor(emulator) ?: error("No save handler for ${emulator.name}")
            val server = connection.api?.getSaves(romId = game.rommId) ?: emptyList()
            activityLog.track(ActivityCategory.SAVE, game.title, "Save download", retry = { downloadServerSave(game, saveId) }) {
                downloadSave(game, emulator, handler, saveId, server)
            }
            Unit
        }
    }

    /**
     * Pre-launch sync: pulls the latest save AND latest state from the server so a session starts with
     * the newest data (e.g. after playing on another device). Saves go through the normal bidirectional
     * reconcile; the newest server state is downloaded when the client doesn't already hold it.
     */
    suspend fun syncBeforeLaunch(game: Game): Result<SyncOutcome> =
        // One lock across both halves: a sync that ran between them could leave the session starting
        // on a save the state download then disagrees with.
        withGameLock(game.id) { syncBeforeLaunchInternal(game) }

    private suspend fun syncBeforeLaunchInternal(game: Game): Result<SyncOutcome> = withContext(Dispatchers.IO) {
        val outcome = syncGameInternal(game) // saves (self-gates on saveSyncEnabled / connection / rommId)
        runCatching {
            if (settings.current.saveSyncEnabled && game.rommId != null) {
                val emulator = emulatorFor(game)
                val handler = emulator?.let { handlerFor(it) }
                if (emulator != null && handler != null) downloadLatestState(game, emulator, handler)
            }
        }
        outcome
    }

    /** Downloads the newest server state for a game if the client doesn't already have that state locally. */
    private suspend fun downloadLatestState(game: Game, emulator: Emulator, handler: SaveHandler) {
        val api = connection.api ?: return
        val rommId = game.rommId ?: return
        val serverStates = runCatching { api.getStates(romId = rommId) }.getOrDefault(emptyList())
        // updatedAt is ISO-8601, so a lexicographic max is chronological.
        val latest = serverStates.maxByOrNull { it.updatedAt ?: "" } ?: return
        val alreadyHave = saveSyncDao.getByGame(game.id, SaveKind.STATE).any { it.serverSaveId == latest.id }
        if (!alreadyHave) runCatching { downloadState(game, emulator, handler, latest.id, serverStates) }
    }

    /** Outcome of a manual upload — [NeedsConfirmation] when forcing would supersede another device. */
    sealed interface ManualUploadResult {
        data object Uploaded : ManualUploadResult
        data class NeedsConfirmation(val detail: ConflictDetail) : ManualUploadResult
    }

    /**
     * Uploads a local save (identified by its sync record) to the server on the user's say-so.
     *
     * Unlike automatic sync this ultimately forces past the server's guard, so it first checks whether
     * doing so would bury a genuinely diverged save from another device — the Saves UI has no conflict
     * context of its own. Call again with [force] once the user has confirmed.
     */
    suspend fun uploadLocalSave(game: Game, record: SaveSyncRecord, force: Boolean = false): Result<ManualUploadResult> =
        withGameLock(game.id) { uploadLocalSaveInternal(game, record, force) }

    private suspend fun uploadLocalSaveInternal(
        game: Game,
        record: SaveSyncRecord,
        force: Boolean,
    ): Result<ManualUploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            val emulator = emulatorFor(game) ?: error("No emulator assigned for ${game.platformSlug}")
            val api = connection.api
            if (!force && api != null && game.rommId != null) {
                val server = serverSlotFor(api, game, record.slot ?: DEFAULT_SLOT)
                val decision = SaveUploadPolicy.decide(
                    SaveUploadPolicy.localViewOf(record, record.localPath?.let { File(it).length() }),
                    server.view,
                    connection.capabilities.trustsServerHash,
                )
                if (decision is UploadDecision.Conflict) {
                    return@runCatching ManualUploadResult.NeedsConfirmation(detailFor(record, server))
                }
            }
            activityLog.track(ActivityCategory.SAVE, game.title, "Save upload · ${record.fileName}", retry = { uploadLocalSave(game, record, force = true) }, direction = ActivityDirection.UPLOAD) {
                uploadSave(game, emulator, record, force = true)
            }
            ManualUploadResult.Uploaded
        }
    }

    /** Downloads a specific server state to the local emulator states directory. */
    suspend fun downloadServerState(game: Game, stateId: Long): Result<Unit> =
        withGameLock(game.id) { downloadServerStateInternal(game, stateId) }

    private suspend fun downloadServerStateInternal(game: Game, stateId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val emulator = emulatorFor(game) ?: error("No emulator assigned for ${game.platformSlug}")
            val handler = handlerFor(emulator) ?: error("No save handler for ${emulator.name}")
            val server = connection.api?.getStates(romId = game.rommId) ?: emptyList()
            activityLog.track(ActivityCategory.SAVE, game.title, "State download", retry = { downloadServerState(game, stateId) }) {
                downloadState(game, emulator, handler, stateId, server)
            }
        }
    }

    /** Uploads a local state (identified by its sync record) to the server. */
    suspend fun uploadLocalState(game: Game, record: SaveSyncRecord): Result<Unit> =
        withGameLock(game.id) { uploadLocalStateInternal(game, record) }

    private suspend fun uploadLocalStateInternal(game: Game, record: SaveSyncRecord): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val emulator = emulatorFor(game) ?: error("No emulator assigned for ${game.platformSlug}")
            activityLog.track(ActivityCategory.SAVE, game.title, "State upload · ${record.fileName}", retry = { uploadLocalState(game, record) }, direction = ActivityDirection.UPLOAD) {
                uploadState(game, emulator, record)
            }
        }
    }

    /**
     * Uploads local save-states that changed since their last upload (a state is "changed" when its
     * local hash differs from the last uploaded hash, which also covers never-uploaded states). States
     * are never auto-downloaded — this mirrors the per-session "upload states on end" behaviour, but in
     * bulk for a "Sync Now" run. Returns the number of states uploaded.
     */
    suspend fun uploadChangedStates(game: Game): Int =
        withGameLock(game.id) { uploadChangedStatesInternal(game) }

    private suspend fun uploadChangedStatesInternal(game: Game): Int = withContext(Dispatchers.IO) {
        if (!settings.current.saveSyncEnabled) return@withContext 0
        connection.api ?: return@withContext 0
        if (game.rommId == null) return@withContext 0
        val emulator = emulatorFor(game) ?: return@withContext 0
        handlerFor(emulator) ?: return@withContext 0

        scanLocal(game)
        var uploaded = 0
        saveSyncDao.getByGame(game.id, SaveKind.STATE).forEach { record ->
            val onDevice = record.localPath?.let { File(it).exists() } == true
            val changed = onDevice && record.localHash != null && record.localHash != record.lastUploadedHash
            if (changed) runCatching { uploadState(game, emulator, record) }.onSuccess { uploaded++ }
        }
        if (uploaded > 0) {
            activityLog.log(ActivityCategory.SAVE, game.title, "State upload · $uploaded state${if (uploaded == 1) "" else "s"}", ActivityStatus.SUCCESS, direction = ActivityDirection.UPLOAD)
        }
        uploaded
    }

    private fun handlerFor(emulator: Emulator): SaveHandler? = handlers.firstOrNull { it.handles(emulator) }

    /**
     * The emulator's local save/state directory for a game (for "reveal in file browser"), or null if
     * no emulator is assigned.
     *
     * Saves and states live in separate directories, and for RetroArch each resolves through its own
     * config keys and sort settings — so the caller has to say which one it means rather than assume
     * they share a folder.
     */
    fun saveFolderFor(game: Game, kind: SaveKind = SaveKind.SAVE): String? {
        val emulator = emulatorFor(game) ?: return null
        val handler = handlerFor(emulator) ?: return null
        return handler.targetDir(game, emulator, kind, coreIdFor(game))?.absolutePath
    }

    /** The save + state directories to watch during a play session ("watch saves during play"). */
    fun watchDirsFor(game: Game): List<java.nio.file.Path> {
        val emulator = emulatorFor(game) ?: return emptyList()
        val handler = handlerFor(emulator) ?: return emptyList()
        val coreId = coreIdFor(game)
        return listOfNotNull(
            handler.targetDir(game, emulator, SaveKind.SAVE, coreId),
            handler.targetDir(game, emulator, SaveKind.STATE, coreId),
        ).map { it.toPath() }.distinct()
    }

    /** Re-scans a game's local saves/states, serialized against any in-flight sync for that game. */
    suspend fun rescanLocal(game: Game): List<LocalSave> =
        withGameLock(game.id) { withContext(Dispatchers.IO) { scanLocal(game) } }

    /** Discovers local saves and states for a game and updates their sync records. */
    private fun scanLocal(game: Game): List<LocalSave> {
        val emulator = emulatorFor(game) ?: return emptyList()
        val handler = handlerFor(emulator) ?: return emptyList()
        val found = handler.findLocal(game, emulator, coreIdFor(game))
        val serverEmu = serverEmulatorFor(game, emulator)
        found.forEach { local ->
            val hash = hashFile(local.file)
            val existing = saveSyncDao.getByGame(game.id, local.kind).firstOrNull { it.fileName == local.file.name }
            // Saves participate in the (rom_id, slot)-keyed negotiate protocol, so a save with no
            // explicit channel gets the default "autosave" slot; states have no server-side slot.
            val slot = when {
                local.kind == SaveKind.STATE -> local.slot
                else -> existing?.slot ?: local.slot ?: DEFAULT_SLOT
            }
            saveSyncDao.upsert(
                (existing ?: SaveSyncRecord(
                    gameId = game.id,
                    rommId = game.rommId ?: 0,
                    emulator = serverEmu,
                    fileName = local.file.name,
                    kind = local.kind,
                )).copy(
                    emulator = serverEmu,
                    localPath = local.file.absolutePath,
                    localHash = hash,
                    localModified = local.file.lastModified(),
                    slot = slot,
                ),
            )
        }
        // Records whose local file is gone are either genuinely stale (moved, deleted, left behind by a
        // prior emulator/folder config) or only temporarily absent. Deleting the row outright also
        // destroys lastUploadedHash — the only baseline three-way resolution has — which makes the next
        // sync read the file as "changed with no baseline". So a record with sync history is kept as a
        // tombstone instead, and rehydrated in place by the upsert above when the file comes back.
        saveSyncDao.getByGame(game.id).forEach { rec ->
            val path = rec.localPath
            val exists = path != null && File(path).exists()
            when (SaveUploadPolicy.pruneAction(rec, exists)) {
                SaveUploadPolicy.PruneAction.KEEP -> Unit
                SaveUploadPolicy.PruneAction.DELETE -> {
                    log.info("Pruning stale save record {} (file gone: {})", rec.fileName, path)
                    saveSyncDao.delete(rec.id)
                }
                // Already tombstoned rows need no rewrite on every scan.
                SaveUploadPolicy.PruneAction.TOMBSTONE -> if (path != null) {
                    log.info("Tombstoning save record {} (file gone: {}); keeping its sync baseline", rec.fileName, path)
                    saveSyncDao.upsert(rec.copy(localPath = null, localHash = null, localModified = 0))
                }
            }
        }
        return found
    }

    /**
     * Outcome of a [syncGame] run, so the UI can say concretely what happened rather than a flat
     * "synced". [skipped] is set (with a human reason) when the sync couldn't run at all.
     */
    data class SyncOutcome(
        val uploaded: Int = 0,
        val downloaded: Int = 0,
        val conflicts: Int = 0,
        val noOp: Int = 0,
        val failed: Int = 0,
        val skipped: String? = null,
    ) {
        private val changes get() = uploaded + downloaded + conflicts
        fun summary(): String {
            skipped?.let { return it }
            val failSuffix = if (failed > 0) " ($failed failed)" else ""
            return when {
                changes == 0 && noOp == 0 && failed == 0 -> "No saves to sync yet"
                changes == 0 && failed == 0 -> "Saves already in sync"
                changes == 0 -> "Sync incomplete — $failed failed"
                else -> "Saves synced — " + buildList {
                    if (uploaded > 0) add("$uploaded uploaded")
                    if (downloaded > 0) add("$downloaded downloaded")
                    if (conflicts > 0) add("$conflicts need${if (conflicts == 1) "s" else ""} review")
                }.joinToString(", ") + failSuffix
            }
        }
    }

    /**
     * Runs a full sync for a single game: reconcile local vs server and apply
     * uploads/downloads, flagging conflicts. Safe to call pre-launch and post-session.
     *
     * Saves only — states are deliberately excluded from automatic sync, matching the Android
     * client and RomM's own stance (states are core/version-specific and risky to auto-reconcile).
     * States stay manual, via [downloadServerState]/[uploadLocalState] per item in the UI.
     */
    suspend fun syncGame(game: Game, skipIfBusy: Boolean = false): Result<SyncOutcome> {
        if (skipIfBusy) {
            // The periodic scheduler is a safety net, not a queue — if this game is already being
            // synced, the next heartbeat will pick it up rather than piling on behind the lock.
            return withGameLockOrNull(game.id) { syncGameInternal(game) }
                ?: Result.success(SyncOutcome(skipped = "Another sync is already running for this game"))
        }
        return withGameLock(game.id) { syncGameInternal(game) }
    }

    private suspend fun syncGameInternal(game: Game): Result<SyncOutcome> = withContext(Dispatchers.IO) {
        val result = runCatching {
            if (!settings.current.saveSyncEnabled) return@runCatching SyncOutcome(skipped = "Save sync is turned off in Settings")
            val api = connection.api ?: return@runCatching SyncOutcome(skipped = "Not connected to the server")
            if (game.rommId == null) return@runCatching SyncOutcome(skipped = "This game isn't linked to the server")
            val emulator = emulatorFor(game) ?: return@runCatching SyncOutcome(skipped = "No emulator assigned for ${game.platformSlug}")
            val handler = handlerFor(emulator) ?: return@runCatching SyncOutcome(skipped = "No save handler for ${emulator.name}")

            scanLocal(game)
            val localRecords = saveSyncDao.getByGame(game.id, SaveKind.SAVE)
            val (raw, deviceScoped) = fetchServerSaves(api, game.rommId)
            val serverSaves = filterOutStateShaped(raw)
            // Only a device-scoped fetch carries device_syncs; without it the guard is unpredictable.
            val viewDeviceId = if (deviceScoped) deviceId() else null

            val outcome = if (connection.capabilities.supportsSyncNegotiate) {
                negotiate(game, emulator, handler, localRecords, serverSaves, viewDeviceId)
            } else {
                legacyReconcile(game, emulator, handler, localRecords, serverSaves, viewDeviceId)
            }
            refreshConflicts()
            outcome
        }
        // Log to the activity feed only when the reconcile actually did (or attempted) something.
        result.onSuccess { o ->
            when {
                o.failed > 0 -> activityLog.log(ActivityCategory.SAVE, game.title, "Save sync", ActivityStatus.FAILED, o.summary(), retry = { syncGame(game) })
                o.uploaded + o.downloaded + o.conflicts > 0 -> activityLog.log(
                    ActivityCategory.SAVE,
                    game.title,
                    "Save sync" + buildString {
                        if (o.uploaded > 0) append(" · ↑${o.uploaded}")
                        if (o.downloaded > 0) append(" · ↓${o.downloaded}")
                        // Otherwise a conflict-only run reads as a plain success with nothing to act on.
                        if (o.conflicts > 0) append(" · ⚠${o.conflicts} to review")
                    },
                    ActivityStatus.SUCCESS,
                    // A reconcile that pushed local changes surfaces under the Uploads filter.
                    direction = if (o.uploaded > 0) ActivityDirection.UPLOAD else ActivityDirection.DOWNLOAD,
                )
            }
        }.onFailure {
            activityLog.log(ActivityCategory.SAVE, game.title, "Save sync", ActivityStatus.FAILED, it.message, retry = { syncGame(game) })
        }
        result
    }

    private suspend fun negotiate(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        localRecords: List<SaveSyncRecord>,
        serverSaves: List<RomMSave>,
        viewDeviceId: String?,
    ): SyncOutcome {
        val api = connection.api ?: return SyncOutcome(skipped = "Not connected to the server")
        // Negotiate is device-scoped; a blank/absent device id means we never registered, so skip
        // rather than send "" (which the server rejects) — device registration happens on connect.
        val deviceId = deviceId() ?: run {
            log.info("Skipping negotiate: no registered device")
            return SyncOutcome(skipped = "This device isn't registered yet — reconnect to the server to enable sync")
        }
        // RomM's negotiate is DEVICE-scoped: it must see the device's *entire* save inventory, or it
        // reports every save we didn't send as "missing on this device" and returns spurious downloads
        // (a per-game call previously produced one phantom download op per save across ALL games). Send
        // the full inventory so the server's view is accurate, then apply only THIS game's operations.
        // Tombstones are excluded: the server's device inventory must reflect what we actually hold,
        // or it reports saves we no longer have as present on this device.
        val inventory = saveSyncDao.getAll().filter { it.kind == SaveKind.SAVE && it.localPath != null }
        val payload = SyncNegotiateRequest(
            deviceId = deviceId,
            saves = inventory.map { rec ->
                SyncNegotiateSave(
                    romId = rec.rommId,
                    fileName = rec.serverFileName ?: rec.fileName,
                    slot = rec.slot ?: DEFAULT_SLOT,
                    emulator = rec.emulator,
                    contentHash = rec.localHash,
                    // "most recent wins" — the server needs updatedAt to detect a newer server save.
                    updatedAt = if (rec.localModified > 0) java.time.Instant.ofEpochMilli(rec.localModified).toString() else null,
                    fileSizeBytes = rec.localPath?.let { p -> File(p).length() },
                )
            },
        )
        val plan = api.syncNegotiate(payload)
        // Only this game's actionable operations; no_op entries are ignored (nothing to apply).
        val ops = plan.operations.filter { it.romId == game.rommId && it.action.lowercase() != "no_op" }
        if (ops.isNotEmpty()) {
            log.info("Negotiate rom {} '{}': applying {} change(s) for this game", game.rommId, game.title, ops.size)
        }
        var completed = 0
        var failed = 0
        var uploaded = 0
        var downloaded = 0
        var conflicts = 0
        fun fold(effect: SyncEffect) {
            when (effect) {
                SyncEffect.UPLOADED -> uploaded++
                SyncEffect.DOWNLOADED -> downloaded++
                SyncEffect.CONFLICTED -> conflicts++
                SyncEffect.NONE -> Unit
            }
        }
        ops.forEach { op ->
            // Pair by (slot) — the server's pairing key — not fileName, which diverges once RomM rewrites
            // slotted uploads with a datetime tag.
            val slot = op.slot ?: DEFAULT_SLOT
            val record = localRecords.firstOrNull { (it.slot ?: DEFAULT_SLOT) == slot }
            val server = ServerSlot(SaveUploadPolicy.slotViewOf(serverSaves, slot, viewDeviceId), serverSaves)
            // Downloads keep the looser slot folding: unlike the upload guard, which the strict view
            // models, pulling a null-slot save the server never rewrote is still legitimate here.
            val newestForSlot = serverSaves.filter { (it.slot ?: DEFAULT_SLOT) == slot }
                .maxByOrNull { parseIsoMillis(it.updatedAt ?: "") ?: 0L }
            // Convergence guard over the server's most-recent-wins decision: only DOWNLOAD the newest
            // save in the slot, and not when we already hold its bytes under a different row id.
            // (Upload's counterpart guard now lives in SaveUploadPolicy.decide, which compares against
            // our own baseline rather than trusting the server's op.)
            val alreadyHaveHeadBytes = connection.capabilities.trustsServerHash &&
                newestForSlot?.contentHash != null && newestForSlot.contentHash == record?.localHash
            val needsDownload = newestForSlot != null && !alreadyHaveHeadBytes && record?.serverSaveId != newestForSlot.id
            runCatching {
                when (op.action.lowercase()) {
                    // Both "upload" and "conflict" run the same three-way policy: it either uploads,
                    // pulls the server's copy, or surfaces a conflict for the user.
                    "upload", "conflict" -> fold(attemptUpload(game, emulator, handler, record, server))
                    "download" -> if (needsDownload && downloadSave(game, emulator, handler, newestForSlot!!.id, serverSaves)) downloaded++
                    else -> {}
                }
                completed++
            }.onFailure { failed++; log.warn("Negotiate op {} failed: {}", op.action, it.message) }
        }
        plan.sessionId?.let { runCatching { api.completeSyncSession(it, completed, failed) } }
        // Per-game no-op = this game's local saves we didn't have to touch.
        val noOp = (localRecords.size - (uploaded + downloaded + conflicts)).coerceAtLeast(0)
        return SyncOutcome(uploaded = uploaded, downloaded = downloaded, conflicts = conflicts, noOp = noOp, failed = failed)
    }

    private suspend fun legacyReconcile(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        localRecords: List<SaveSyncRecord>,
        serverSaves: List<RomMSave>,
        viewDeviceId: String?,
    ): SyncOutcome {
        var uploaded = 0
        var downloaded = 0
        var conflicts = 0
        var noOp = 0
        fun fold(effect: SyncEffect) {
            when (effect) {
                SyncEffect.UPLOADED -> uploaded++
                SyncEffect.DOWNLOADED -> downloaded++
                SyncEffect.CONFLICTED -> conflicts++
                SyncEffect.NONE -> Unit
            }
        }
        for (local in localRecords) {
            val slot = local.slot ?: DEFAULT_SLOT
            val slotView = ServerSlot(SaveUploadPolicy.slotViewOf(serverSaves, slot, viewDeviceId), serverSaves)
            val server = serverSaves.firstOrNull { serverMatchesLocal(it, local) }
            when {
                server == null -> fold(attemptUpload(game, emulator, handler, local, slotView))
                server.contentHash == local.localHash -> { saveSyncDao.updateStatus(local.id, SaveSyncStatus.SYNCED); noOp++ }
                local.lastUploadedHash == local.localHash -> {
                    // Local hasn't changed since our last known sync, so the server's differing
                    // content must be newer (e.g. uploaded from another device).
                    downloadSave(game, emulator, handler, server.id, serverSaves); downloaded++
                }
                local.lastUploadedHash != null && server.contentHash == local.lastUploadedHash -> {
                    // Server still holds exactly what we last uploaded; local has since changed.
                    fold(attemptUpload(game, emulator, handler, local, slotView))
                }
                else -> {
                    // No shared baseline to reason from (first sync of this file, or both sides
                    // changed independently) — fall back to comparing actual timestamps rather than
                    // blindly favoring local, so a genuinely newer server save gets pulled down too.
                    when (serverIsNewer(local, server)) {
                        true -> { downloadSave(game, emulator, handler, server.id, serverSaves); downloaded++ }
                        false -> fold(attemptUpload(game, emulator, handler, local, slotView))
                        null -> { saveSyncDao.updateStatus(local.id, SaveSyncStatus.CONFLICT); conflicts++ }
                    }
                }
            }
        }
        // Server saves not present locally -> download (skip archival null-slot saves, which the
        // negotiate contract treats as history rather than sync candidates).
        serverSaves
            .filter { s -> localRecords.none { serverMatchesLocal(s, it) } }
            .forEach { downloadSave(game, emulator, handler, it.id, serverSaves); downloaded++ }
        return SyncOutcome(uploaded = uploaded, downloaded = downloaded, conflicts = conflicts, noOp = noOp)
    }

    /** Pairs a server save to a local record by slot, then by the datetime-tag-insensitive filename. */
    private fun serverMatchesLocal(server: RomMSave, local: SaveSyncRecord): Boolean =
        (server.slot != null && local.slot != null && server.slot == local.slot) ||
            (local.serverFileName != null && local.serverFileName == server.fileName) ||
            stripDatetimeTag(server.fileName) == stripDatetimeTag(local.fileName)

    /** Compares actual timestamps when there's no reliable upload-history baseline to reason from. */
    private fun serverIsNewer(local: SaveSyncRecord, server: RomMSave): Boolean? {
        val serverMillis = server.updatedAt?.let(::parseIsoMillis) ?: return null
        if (local.localModified <= 0) return true
        return serverMillis > local.localModified
    }

    private fun parseIsoMillis(iso: String): Long? = SaveUploadPolicy.parseIsoMillis(iso)

    /**
     * Server saves for a rom, fetched device-scoped when we can so `device_syncs` comes back populated.
     * That's what makes RomM's upload guard predictable instead of something we discover by being
     * refused. The flag says whether the device-scoped fetch actually happened.
     */
    private suspend fun fetchServerSaves(api: RomMApi, romId: Long): Pair<List<RomMSave>, Boolean> {
        val device = deviceId()?.takeIf { connection.capabilities.supportsDeviceApi }
        if (device != null) {
            try {
                return api.getSaves(romId = romId, deviceId = device) to true
            } catch (e: RomMApiException) {
                // 403 = the token lacks devices.read; 404 = the server doesn't know this device. Neither
                // should blank the whole sync, so fall back to the plain list and lose only the preflight.
                if (e.status != 403 && e.status != 404) throw e
                log.warn("Device-scoped save fetch unavailable (HTTP {}); preflight disabled for rom {}", e.status, romId)
            }
        }
        return api.getSaves(romId = romId) to false
    }

    /** What one reconcile step did, so the caller can fold it into the outcome counters. */
    private enum class SyncEffect { UPLOADED, DOWNLOADED, CONFLICTED, NONE }

    /** Runs an automatic (never forced) upload and applies whatever the policy decided instead. */
    private suspend fun attemptUpload(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        record: SaveSyncRecord?,
        server: ServerSlot,
    ): SyncEffect = when (val outcome = uploadSave(game, emulator, record, force = false, serverSlot = server)) {
        is UploadOutcome.Uploaded -> SyncEffect.UPLOADED
        is UploadOutcome.Rejected -> applyRejection(game, emulator, handler, record, outcome.decision, server.saves)
        else -> SyncEffect.NONE
    }

    private suspend fun applyRejection(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        record: SaveSyncRecord?,
        decision: UploadDecision,
        serverSaves: List<RomMSave>,
    ): SyncEffect = when (decision) {
        is UploadDecision.Download ->
            if (downloadSave(game, emulator, handler, decision.saveId, serverSaves)) SyncEffect.DOWNLOADED else SyncEffect.NONE
        is UploadDecision.Conflict -> {
            log.info("Save {} needs review ({})", record?.fileName, decision.reason)
            // updateStatus, never upsert — upsert's UPDATE branch rewrites status and would clear this.
            record?.let { saveSyncDao.updateStatus(it.id, SaveSyncStatus.CONFLICT) }
            SyncEffect.CONFLICTED
        }
        else -> SyncEffect.NONE
    }

    /** Both sides of a conflict described well enough for a human to choose between them. */
    data class ConflictDetail(
        val record: SaveSyncRecord,
        val localSizeBytes: Long?,
        val localModifiedMillis: Long,
        val serverSizeBytes: Long?,
        val serverUpdatedAt: String?,
        /** The device whose copy the server is holding, when it can be attributed. */
        val serverDeviceName: String?,
    )

    /** Loads both sides of a conflict for the resolution UI. Server fields stay null when offline. */
    suspend fun conflictDetail(record: SaveSyncRecord): ConflictDetail? = withContext(Dispatchers.IO) {
        val game = gameDao.getById(record.gameId) ?: return@withContext null
        val api = connection.api
        val server = if (api != null && game.rommId != null) {
            runCatching { serverSlotFor(api, game, record.slot ?: DEFAULT_SLOT) }.getOrNull()
        } else {
            null
        }
        detailFor(record, server)
    }

    private fun detailFor(record: SaveSyncRecord, server: ServerSlot?): ConflictDetail {
        val head = server?.view?.head
        val headSave = head?.let { h -> server.saves.firstOrNull { it.id == h.id } }
        val us = deviceId()
        val owner = headSave?.deviceSyncs?.firstOrNull { it.deviceId != us && it.isCurrent }
            ?: headSave?.deviceSyncs?.firstOrNull { it.deviceId != us }
        return ConflictDetail(
            record = record,
            localSizeBytes = record.localPath?.let { File(it).takeIf(File::exists)?.length() },
            localModifiedMillis = record.localModified,
            serverSizeBytes = head?.sizeBytes?.takeIf { it > 0 },
            serverUpdatedAt = headSave?.updatedAt,
            serverDeviceName = owner?.deviceName,
        )
    }

    /** What an upload attempt actually did, so callers count only real transfers and can act on a refusal. */
    private sealed interface UploadOutcome {
        data object Uploaded : UploadOutcome
        data object Adopted : UploadOutcome
        /** The policy refused to upload; [decision] says what to do instead. */
        data class Rejected(val decision: UploadDecision) : UploadOutcome
        data object Skipped : UploadOutcome
    }

    /** A slot's decision view paired with the raw saves it was built from, so callers can read full rows. */
    private data class ServerSlot(val view: SlotView, val saves: List<RomMSave>)

    private suspend fun serverSlotFor(api: RomMApi, game: Game, slot: String): ServerSlot {
        val (raw, deviceScoped) = fetchServerSaves(api, game.rommId!!)
        val saves = filterOutStateShaped(raw)
        return ServerSlot(
            SaveUploadPolicy.slotViewOf(saves, slot, if (deviceScoped) deviceId() else null),
            saves,
        )
    }

    /**
     * Uploads a local save, respecting RomM's cross-device upload guard.
     *
     * Automatic callers pass [force] = false: the save is only sent when [SaveUploadPolicy] can show
     * the slot head is ours, and `overwrite` stays off so the server can still refuse. [force] is for
     * explicit, already-confirmed user intent only — it bypasses the server's one concurrency check.
     */
    private suspend fun uploadSave(
        game: Game,
        emulator: Emulator,
        record: SaveSyncRecord?,
        force: Boolean,
        serverSlot: ServerSlot? = null,
    ): UploadOutcome {
        val api = connection.api ?: return UploadOutcome.Skipped
        val path = record?.localPath ?: return UploadOutcome.Skipped
        val file = File(path)
        if (!file.exists()) return UploadOutcome.Skipped
        val slot = record.slot ?: DEFAULT_SLOT

        if (force) {
            log.info("Uploading save {} (rom {}, slot {}) — user forced", record.fileName, game.rommId, slot)
            recordUploaded(record, postSave(game, emulator, record, file, slot, overwrite = true))
            return UploadOutcome.Uploaded
        }

        val server = serverSlot ?: serverSlotFor(api, game, slot)
        val local = SaveUploadPolicy.localViewOf(record, file.length())
        return when (val decision = SaveUploadPolicy.decide(local, server.view, connection.capabilities.trustsServerHash)) {
            is UploadDecision.Skip -> UploadOutcome.Skipped
            is UploadDecision.Adopt -> {
                adoptServerSave(game, record, decision.saveId, server.saves)
                UploadOutcome.Adopted
            }
            is UploadDecision.Download, is UploadDecision.Conflict -> UploadOutcome.Rejected(decision)
            is UploadDecision.Upload -> postGuarded(game, emulator, record, file, slot, server, decision)
        }
    }

    private suspend fun postGuarded(
        game: Game,
        emulator: Emulator,
        record: SaveSyncRecord,
        file: File,
        slot: String,
        server: ServerSlot,
        decision: UploadDecision.Upload,
    ): UploadOutcome {
        log.info("Uploading save {} (rom {}, slot {}) — {}", record.fileName, game.rommId, slot, decision.reason)
        try {
            val save = postSave(game, emulator, record, file, slot, decision.overwrite)
            // Server-side content dedupe can answer with an older row instead of making us the slot
            // head, which would leave serverSaveId pointing off-head and read as "needs download" on
            // the next pass. Re-posting is safe: the guard already accepted the first attempt.
            val landed = if (!decision.overwrite && SaveUploadPolicy.dedupeRepairNeeded(save.id, server.view)) {
                log.info("Save {} deduped into an older slot row; re-posting it as the slot head", record.fileName)
                postSave(game, emulator, record, file, slot, overwrite = true)
            } else {
                save
            }
            recordUploaded(record, landed)
            return UploadOutcome.Uploaded
        } catch (e: RomMApiException) {
            if (e.status != 409 || decision.overwrite) throw e
        }

        // The guard fired, so our preflight was stale or unavailable. Re-read the slot and decide
        // again knowing for certain we are not current on the head: only an Upload verdict from that
        // re-decide (head-ownership proven some other way) means the refusal was stale bookkeeping.
        val fresh = serverSlotFor(connection.api!!, game, slot)
        val regraded = SaveUploadPolicy.afterGuardRejection(
            SaveUploadPolicy.decide(
                SaveUploadPolicy.localViewOf(record, file.length()),
                fresh.view.copy(headIsCurrentForDevice = false),
                connection.capabilities.trustsServerHash,
            ),
        )
        if (regraded !is UploadDecision.Upload) {
            log.info("Upload of {} (rom {}) refused by the server guard; resolving as {}", record.fileName, game.rommId, regraded)
            return UploadOutcome.Rejected(regraded)
        }
        log.info("Upload of {} (rom {}) refused on stale sync bookkeeping; retrying once", record.fileName, game.rommId)
        recordUploaded(record, postSave(game, emulator, record, file, slot, overwrite = true))
        return UploadOutcome.Uploaded
    }

    private suspend fun postSave(
        game: Game,
        emulator: Emulator,
        record: SaveSyncRecord,
        file: File,
        slot: String,
        overwrite: Boolean,
    ): RomMSave {
        val isDefaultSlot = slot == DEFAULT_SLOT
        return connection.api!!.uploadSave(
            romId = game.rommId!!,
            emulator = serverEmulatorFor(game, emulator),
            file = file,
            deviceId = deviceId(),
            slot = slot,
            overwrite = overwrite,
            // Cap the default channel's history the way the Android client does; named channels keep all.
            autocleanup = if (isDefaultSlot) true else null,
            autocleanupLimit = if (isDefaultSlot) AUTOCLEANUP_LIMIT else null,
        )
    }

    private fun recordUploaded(record: SaveSyncRecord, save: RomMSave) {
        saveSyncDao.upsert(
            record.copy(
                slot = record.slot ?: DEFAULT_SLOT,
                // Server rewrites slotted filenames with a datetime tag; keep our local fileName and
                // record the server's name separately so later matching/downloads line up.
                serverFileName = save.fileName,
                serverSaveId = save.id,
                serverHash = save.contentHash,
                serverUpdatedAt = save.updatedAt,
                lastUploadedHash = record.localHash,
                status = SaveSyncStatus.SYNCED,
            ),
        )
    }

    /** The server already holds these bytes — point the record at its row instead of re-uploading them. */
    private suspend fun adoptServerSave(game: Game, record: SaveSyncRecord, saveId: Long, saves: List<RomMSave>) {
        val server = saves.firstOrNull { it.id == saveId } ?: return
        log.info("Server already holds {} (rom {}); adopting save {} without uploading", record.fileName, game.rommId, saveId)
        recordUploaded(record, server)
        // Register the sync so the next upload's guard isn't refused over bookkeeping we can fix here.
        deviceId()?.let { dev -> runCatching { connection.api?.confirmSaveDownloaded(server.id, dev) } }
    }

    /** Returns true if a file was actually downloaded (so callers count only real transfers). */
    private suspend fun downloadSave(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        saveId: Long?,
        serverSaves: List<RomMSave>,
    ): Boolean {
        val api = connection.api ?: return false
        val server = serverSaves.firstOrNull { it.id == saveId } ?: return false
        val targetDir = handler.targetDir(game, emulator, SaveKind.SAVE, coreIdFor(game)) ?: return false
        // Land the file under the local (untagged) name the emulator expects, reusing an existing
        // record's local name when we have one, else stripping the server's datetime tag.
        val existing = saveSyncDao.getByGame(game.id, SaveKind.SAVE)
            .firstOrNull { it.serverSaveId == server.id || it.serverFileName == server.fileName || it.fileName == server.fileName }
        val localName = existing?.fileName ?: stripDatetimeTag(server.fileName)
        val target = File(targetDir, localName)
        target.parentFile?.mkdirs()
        log.info("Downloading save {} (rom {}) -> {}", server.fileName, game.rommId, localName)
        // Use the plain content endpoint (no device_id) so downloads never 404 on an
        // unrecognized device; device attribution is a nice-to-have, not required here.
        api.downloadSaveContent(server.id, target)
        val hash = hashFile(target)
        saveSyncDao.upsert(
            (existing ?: SaveSyncRecord(
                gameId = game.id,
                rommId = game.rommId ?: 0,
                emulator = serverEmulatorFor(game, emulator),
                fileName = localName,
                kind = SaveKind.SAVE,
                slot = server.slot ?: DEFAULT_SLOT,
            )).copy(
                emulator = serverEmulatorFor(game, emulator),
                localPath = target.absolutePath,
                localHash = hash,
                localModified = target.lastModified(),
                serverSaveId = server.id,
                serverFileName = server.fileName,
                serverHash = server.contentHash,
                serverUpdatedAt = server.updatedAt,
                lastUploadedHash = hash,
                status = SaveSyncStatus.SYNCED,
            ),
        )
        // Tell the server this device now holds the save so is_current is accurate for future syncs.
        deviceId()?.let { dev -> runCatching { api.confirmSaveDownloaded(server.id, dev) } }
        return true
    }

    private suspend fun uploadState(game: Game, emulator: Emulator, record: SaveSyncRecord?) {
        val api = connection.api ?: return
        val path = record?.localPath ?: return
        val file = File(path)
        if (!file.exists()) return
        log.info("Uploading state {} (rom {})", record.fileName, game.rommId)
        val state = api.uploadState(romId = game.rommId!!, emulator = serverEmulatorFor(game, emulator), file = file)
        saveSyncDao.upsert(
            record.copy(
                serverSaveId = state.id,
                serverHash = state.contentHash,
                serverUpdatedAt = state.updatedAt,
                lastUploadedHash = record.localHash,
                status = SaveSyncStatus.SYNCED,
            ),
        )
    }

    private suspend fun downloadState(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        stateId: Long?,
        serverStates: List<RomMState>,
    ) {
        val api = connection.api ?: return
        val server = serverStates.firstOrNull { it.id == stateId } ?: return
        // Unlike saves, RomM has no dedicated /api/states/{id}/content endpoint — states are
        // served through the generic asset path in downloadPath (confirmed: /api/states/{id}/content
        // 404s, downloadPath's /api/raw/assets/... URL 200s), the same mechanism already used for
        // cover art and manuals.
        val downloadPath = server.downloadPath ?: return
        val targetDir = handler.targetDir(game, emulator, SaveKind.STATE, coreIdFor(game)) ?: return
        // States carry no server-side slot, so no datetime tag to strip — the filename is used as-is.
        val target = File(targetDir, server.fileName)
        target.parentFile?.mkdirs()
        log.info("Downloading state {} (rom {})", server.fileName, game.rommId)
        api.downloadAsset(downloadPath, target)
        val hash = hashFile(target)
        val existing = saveSyncDao.getByGame(game.id, SaveKind.STATE)
            .firstOrNull { it.serverSaveId == server.id || it.fileName == server.fileName }
        saveSyncDao.upsert(
            (existing ?: SaveSyncRecord(
                gameId = game.id,
                rommId = game.rommId ?: 0,
                emulator = serverEmulatorFor(game, emulator),
                fileName = server.fileName,
                kind = SaveKind.STATE,
            )).copy(
                emulator = serverEmulatorFor(game, emulator),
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
    suspend fun resolveConflict(record: SaveSyncRecord, keepLocal: Boolean): Result<Unit> =
        withGameLock(record.gameId) { resolveConflictInternal(record, keepLocal) }

    private suspend fun resolveConflictInternal(record: SaveSyncRecord, keepLocal: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val game = gameDao.getById(record.gameId) ?: return@runCatching
            val emulator = emulatorFor(game) ?: return@runCatching
            val handler = handlerFor(emulator) ?: return@runCatching
            if (keepLocal) {
                // The user just chose local over the server's copy with both sides described, so this
                // is exactly the explicit resolution the guard bypass exists for.
                uploadSave(game, emulator, record, force = true)
            } else {
                val serverSaves = connection.api?.getSaves(romId = game.rommId) ?: emptyList()
                downloadSave(game, emulator, handler, record.serverSaveId, serverSaves)
            }
            refreshConflicts()
        }
    }

    private fun hashFile(file: File): String? = ContentHash.of(file)
}
