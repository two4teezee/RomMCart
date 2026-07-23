package dev.rommcart.core.savesync

import dev.rommcart.core.activity.ActivityCategory
import dev.rommcart.core.activity.ActivityDirection
import dev.rommcart.core.activity.ActivityStatus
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
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.File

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

    private val _conflicts = MutableStateFlow<List<SaveSyncRecord>>(emptyList())
    val conflicts: StateFlow<List<SaveSyncRecord>> = _conflicts.asStateFlow()

    // Some RomM servers/clients historically stored save-states as slotted saves; keep them out of
    // the saves view (matching the Android client) so states only ever appear under the states tab.
    private val stateShapedName = Regex("\\.state\\d*(\\.zip)?$", RegexOption.IGNORE_CASE)

    private fun filterOutStateShaped(saves: List<RomMSave>): List<RomMSave> =
        saves.filterNot { s -> s.slot?.startsWith("state_") == true || stateShapedName.containsMatchIn(s.fileName) }

    /** The registered device id, or null when this device hasn't been registered (blank counts as none). */
    private fun deviceId(): String? = settings.current.deviceId?.takeUnless { it.isBlank() }

    private companion object {
        // Matches the Android client so both clients share the same default save channel.
        const val DEFAULT_SLOT = "autosave"
        const val AUTOCLEANUP_LIMIT = 10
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
    fun localRecordCount(gameId: Long): Int = saveSyncDao.getByGame(gameId).size

    /** Game ids that have at least one save file / save state (for the library filters). */
    fun gameIdsWithSaves(): Set<Long> = saveSyncDao.gameIdsWith(SaveKind.SAVE)
    fun gameIdsWithSaveStates(): Set<Long> = saveSyncDao.gameIdsWith(SaveKind.STATE)

    suspend fun snapshot(game: Game): SavesSnapshot = withContext(Dispatchers.IO) {
        val emulator = emulatorFor(game)
        // Local scanning must never take down the server-side view — a filesystem/config quirk on
        // one game's local save folder shouldn't hide what's on the server for every game.
        if (emulator != null) runCatching { scanLocal(game) }.onFailure { log.warn("Local scan failed for {}: {}", game.fileName, it.message) }
        val local = saveSyncDao.getByGame(game.id, SaveKind.SAVE)
        val localStates = saveSyncDao.getByGame(game.id, SaveKind.STATE)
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
    suspend fun downloadServerSave(game: Game, saveId: Long): Result<Unit> = withContext(Dispatchers.IO) {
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
    suspend fun syncBeforeLaunch(game: Game): Result<SyncOutcome> = withContext(Dispatchers.IO) {
        val outcome = syncGame(game) // saves (self-gates on saveSyncEnabled / connection / rommId)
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

    /** Uploads a local save (identified by its sync record) to the server. */
    suspend fun uploadLocalSave(game: Game, record: SaveSyncRecord): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val emulator = emulatorFor(game) ?: error("No emulator assigned for ${game.platformSlug}")
            activityLog.track(ActivityCategory.SAVE, game.title, "Save upload · ${record.fileName}", retry = { uploadLocalSave(game, record) }, direction = ActivityDirection.UPLOAD) {
                uploadSave(game, emulator, record)
            }
            Unit
        }
    }

    /** Downloads a specific server state to the local emulator states directory. */
    suspend fun downloadServerState(game: Game, stateId: Long): Result<Unit> = withContext(Dispatchers.IO) {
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
    suspend fun uploadLocalState(game: Game, record: SaveSyncRecord): Result<Unit> = withContext(Dispatchers.IO) {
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
    suspend fun uploadChangedStates(game: Game): Int = withContext(Dispatchers.IO) {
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

    /** The emulator's local save directory for a game (for "reveal in file browser"), or null if unassigned. */
    fun saveFolderFor(game: Game): String? {
        val emulator = emulatorFor(game) ?: return null
        val handler = handlerFor(emulator) ?: return null
        return handler.targetDir(game, emulator, SaveKind.SAVE, coreIdFor(game))?.absolutePath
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

    /** Discovers local saves and states for a game and updates their sync records. */
    fun scanLocal(game: Game): List<LocalSave> {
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
        // Prune records whose local file no longer exists — every record is created from a real
        // on-disk file (a scan hit or a download), so a missing file means the row is stale (moved,
        // deleted, or left behind by a prior emulator/folder config). This keeps the Local list a
        // faithful mirror of the emulator's folders instead of an ever-growing history.
        saveSyncDao.getByGame(game.id).forEach { rec ->
            val path = rec.localPath
            if (path == null || !File(path).exists()) {
                log.info("Pruning stale save record {} (file gone: {})", rec.fileName, path)
                saveSyncDao.delete(rec.id)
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
    suspend fun syncGame(game: Game): Result<SyncOutcome> = withContext(Dispatchers.IO) {
        val result = runCatching {
            if (!settings.current.saveSyncEnabled) return@runCatching SyncOutcome(skipped = "Save sync is turned off in Settings")
            val api = connection.api ?: return@runCatching SyncOutcome(skipped = "Not connected to the server")
            if (game.rommId == null) return@runCatching SyncOutcome(skipped = "This game isn't linked to the server")
            val emulator = emulatorFor(game) ?: return@runCatching SyncOutcome(skipped = "No emulator assigned for ${game.platformSlug}")
            val handler = handlerFor(emulator) ?: return@runCatching SyncOutcome(skipped = "No save handler for ${emulator.name}")

            scanLocal(game)
            val localRecords = saveSyncDao.getByGame(game.id, SaveKind.SAVE)
            val serverSaves = filterOutStateShaped(api.getSaves(romId = game.rommId))

            val outcome = if (connection.capabilities.supportsSyncNegotiate) {
                negotiate(game, emulator, handler, localRecords, serverSaves)
            } else {
                legacyReconcile(game, emulator, handler, localRecords, serverSaves)
            }
            _conflicts.value = saveSyncDao.getConflicts()
            outcome
        }
        // Log to the activity feed only when the reconcile actually did (or attempted) something.
        result.onSuccess { o ->
            when {
                o.failed > 0 -> activityLog.log(ActivityCategory.SAVE, game.title, "Save sync", ActivityStatus.FAILED, o.summary(), retry = { syncGame(game) })
                o.uploaded + o.downloaded + o.conflicts > 0 -> activityLog.log(
                    ActivityCategory.SAVE,
                    game.title,
                    "Save sync" + buildString { if (o.uploaded > 0) append(" · ↑${o.uploaded}"); if (o.downloaded > 0) append(" · ↓${o.downloaded}") },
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
        val inventory = saveSyncDao.getAll().filter { it.kind == SaveKind.SAVE }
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
        ops.forEach { op ->
            // Pair by (slot) — the server's pairing key — not fileName, which diverges once RomM rewrites
            // slotted uploads with a datetime tag.
            val slot = op.slot ?: DEFAULT_SLOT
            val record = localRecords.firstOrNull { (it.slot ?: DEFAULT_SLOT) == slot }
            // Convergence guards over the server's most-recent-wins decision. Because scanLocal restamps
            // the file mtime to ~now every sync and client/server content hashes differ, the server keeps
            // flip-flopping upload/download. So:
            //  - only UPLOAD when the local content genuinely changed since our last sync, and
            //  - only DOWNLOAD the *newest* server save for the slot, and only if we don't already hold it.
            val localChanged = record?.localHash != null && record.localHash != record.lastUploadedHash
            val newestForSlot = serverSaves.filter { (it.slot ?: DEFAULT_SLOT) == slot }
                .maxByOrNull { parseIsoMillis(it.updatedAt ?: "") ?: 0L }
            val needsDownload = newestForSlot != null && record?.serverSaveId != newestForSlot.id
            runCatching {
                when (op.action.lowercase()) {
                    "upload" -> if (localChanged && uploadSave(game, emulator, record)) uploaded++
                    "download" -> if (needsDownload && downloadSave(game, emulator, handler, newestForSlot!!.id, serverSaves)) downloaded++
                    "conflict" -> when (autoResolveConflict(record, op.serverContentHash)) {
                        Resolution.KEEP_LOCAL -> if (localChanged && uploadSave(game, emulator, record)) uploaded++
                        Resolution.KEEP_SERVER -> if (needsDownload && downloadSave(game, emulator, handler, newestForSlot!!.id, serverSaves)) downloaded++
                        Resolution.CONFLICT -> { record?.let { saveSyncDao.updateStatus(it.id, SaveSyncStatus.CONFLICT) }; conflicts++ }
                    }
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

    private enum class Resolution { KEEP_LOCAL, KEEP_SERVER, CONFLICT }

    /**
     * Three-way auto-resolution before surfacing a conflict, matching the Android client: with a
     * reliable last-synced baseline, if only one side changed we take that side; only a genuine
     * both-sides change is a real conflict. Requires trustworthy server hashes (RomM >= 4.9).
     */
    private fun autoResolveConflict(record: SaveSyncRecord?, serverHash: String?): Resolution {
        if (record == null || !connection.capabilities.trustsServerHash) return Resolution.CONFLICT
        val baseline = record.lastUploadedHash ?: return Resolution.CONFLICT
        val localChanged = record.localHash != baseline
        val serverChanged = serverHash != baseline
        return when {
            !localChanged && serverChanged -> Resolution.KEEP_SERVER
            localChanged && !serverChanged -> Resolution.KEEP_LOCAL
            else -> Resolution.CONFLICT
        }
    }

    private suspend fun legacyReconcile(
        game: Game,
        emulator: Emulator,
        handler: SaveHandler,
        localRecords: List<SaveSyncRecord>,
        serverSaves: List<RomMSave>,
    ): SyncOutcome {
        var uploaded = 0
        var downloaded = 0
        var conflicts = 0
        var noOp = 0
        for (local in localRecords) {
            val server = serverSaves.firstOrNull { serverMatchesLocal(it, local) }
            when {
                server == null -> { uploadSave(game, emulator, local); uploaded++ }
                server.contentHash == local.localHash -> { saveSyncDao.updateStatus(local.id, SaveSyncStatus.SYNCED); noOp++ }
                local.lastUploadedHash == local.localHash -> {
                    // Local hasn't changed since our last known sync, so the server's differing
                    // content must be newer (e.g. uploaded from another device).
                    downloadSave(game, emulator, handler, server.id, serverSaves); downloaded++
                }
                local.lastUploadedHash != null && server.contentHash == local.lastUploadedHash -> {
                    // Server still holds exactly what we last uploaded; local has since changed.
                    uploadSave(game, emulator, local); uploaded++
                }
                else -> {
                    // No shared baseline to reason from (first sync of this file, or both sides
                    // changed independently) — fall back to comparing actual timestamps rather than
                    // blindly favoring local, so a genuinely newer server save gets pulled down too.
                    when (serverIsNewer(local, server)) {
                        true -> { downloadSave(game, emulator, handler, server.id, serverSaves); downloaded++ }
                        false -> { uploadSave(game, emulator, local); uploaded++ }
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

    private fun parseIsoMillis(iso: String): Long? =
        runCatching { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()

    /** Returns true if a file was actually uploaded (so callers count only real transfers). */
    private suspend fun uploadSave(game: Game, emulator: Emulator, record: SaveSyncRecord?): Boolean {
        val api = connection.api ?: return false
        val path = record?.localPath ?: return false
        val file = File(path)
        if (!file.exists()) return false
        val slot = record.slot ?: DEFAULT_SLOT
        val isDefaultSlot = slot == DEFAULT_SLOT
        log.info("Uploading save {} (rom {}, slot {})", record.fileName, game.rommId, slot)
        val save = api.uploadSave(
            romId = game.rommId!!,
            emulator = serverEmulatorFor(game, emulator),
            file = file,
            deviceId = deviceId(),
            slot = slot,
            // Every uploadSave call is post-decision (negotiate said upload, a conflict resolved to
            // keep-local, or a manual upload), so force overwrite — matching the Android client's
            // LocalNewer/KEEP_LOCAL path. Without it the server's device-sync guard 409s the first
            // upload of any save this device hasn't previously synced ("newer save since last sync").
            overwrite = true,
            // Cap the default channel's history the way the Android client does; named channels keep all.
            autocleanup = if (isDefaultSlot) true else null,
            autocleanupLimit = if (isDefaultSlot) AUTOCLEANUP_LIMIT else null,
        )
        saveSyncDao.upsert(
            record.copy(
                slot = slot,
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
        return true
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

    private fun hashFile(file: File): String? = ContentHash.of(file)
}
