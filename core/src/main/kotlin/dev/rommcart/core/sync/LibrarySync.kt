package dev.rommcart.core.sync

import dev.rommcart.core.api.RomMCollection
import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.api.RomMPlatform
import dev.rommcart.core.api.RomMRom
import dev.rommcart.core.db.CollectionDao
import dev.rommcart.core.db.FirmwareDao
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.GameFileDao
import dev.rommcart.core.db.PlatformDao
import dev.rommcart.core.model.Collection
import dev.rommcart.core.model.CollectionType
import dev.rommcart.core.model.Firmware
import dev.rommcart.core.model.Game
import dev.rommcart.core.model.GameFile
import dev.rommcart.core.prefs.SettingsStore
import dev.rommcart.core.util.TextUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SyncProgress(
    val running: Boolean = false,
    val platformName: String = "",
    val platformsDone: Int = 0,
    val platformsTotal: Int = 0,
    val gamesInPlatform: Int = 0,      // total games for the platform currently syncing
    val gamesDoneInPlatform: Int = 0,  // games pulled so far for that platform
    val message: String = "",
) {
    /** Progress within the current platform (0f..1f), or -1 when unknown. */
    val platformFraction: Float
        get() = if (gamesInPlatform > 0) (gamesDoneInPlatform.toFloat() / gamesInPlatform).coerceIn(0f, 1f) else -1f

    /**
     * Overall 0f..1f progress that also advances *within* each platform (so a large platform's bar
     * keeps moving), or -1 for indeterminate.
     */
    val fraction: Float
        get() = if (platformsTotal > 0) {
            val within = if (gamesInPlatform > 0) (gamesDoneInPlatform.toFloat() / gamesInPlatform).coerceIn(0f, 1f) else 0f
            ((platformsDone + within) / platformsTotal).coerceIn(0f, 1f)
        } else -1f
}

/** Server catalog for the selective-sync picker (metadata only, no ROMs). */
data class ServerCatalog(
    val platforms: List<dev.rommcart.core.model.Platform>,
    val collections: List<RomMCollection>,
)

/**
 * Ports Argosy's RomMLibrarySyncService: paginated ROM sync, platform metadata,
 * firmware discovery, multi-disc consolidation, collections, favorites, and
 * locally-derived virtual collections. Upserts into the local DB (offline-first).
 */
class LibrarySync(
    private val connection: RomMConnection,
    private val settings: SettingsStore,
    private val platformDao: PlatformDao,
    private val gameDao: GameDao,
    private val gameFileDao: GameFileDao,
    private val collectionDao: CollectionDao,
    private val firmwareDao: FirmwareDao,
) {
    private val mutex = Mutex()

    private val _progress = MutableStateFlow(SyncProgress())
    val progress: StateFlow<SyncProgress> = _progress.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /**
     * Fetches platform + collection metadata from the server WITHOUT syncing
     * ROMs. Upserts platform rows so the selective-sync picker (first-run and
     * settings) can list everything and toggle per-platform [Platform.syncEnabled].
     */
    suspend fun fetchServerCatalog(): Result<ServerCatalog> {
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        return runCatching {
            val platforms = api.getPlatforms()
            platforms.forEach { syncPlatformMetadata(it) }
            prunePlatforms(platforms.map { it.id }.toSet())
            val collections = buildList {
                runCatching { addAll(api.getCollections()) }
                runCatching { addAll(api.getSmartCollections()) }
            }
            ServerCatalog(platformDao.getAll(), collections)
        }
    }

    /** Removes local platform rows no longer on the server that have no local games. */
    private fun prunePlatforms(serverRommIds: Set<Long>) {
        platformDao.getAll().forEach { p ->
            if (p.rommId !in serverRommIds && gameDao.countByPlatform(p.id) == 0) {
                platformDao.delete(p.id)
            }
        }
    }

    /** Full library sync. No-op returns a message if already running or offline. */
    suspend fun syncLibrary(): Result<Unit> {
        if (mutex.isLocked) return Result.failure(IllegalStateException("Sync already in progress"))
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        return mutex.withLock {
            runCatching {
                _lastError.value = null
                _progress.value = SyncProgress(running = true, message = "Fetching platforms...")

                val platforms = api.getPlatforms().filter { it.romCount >= 0 }
                val localPlatforms = platforms.map { syncPlatformMetadata(it) }
                prunePlatforms(platforms.map { it.id }.toSet())

                val followed = settings.current.followedCollectionRommIds
                val enabled = localPlatforms.filter { it.second }
                // Total steps = enabled platforms + followed collections.
                val totalSteps = enabled.size + followed.size
                var step = 0

                enabled.forEach { (localPlatformId, _) ->
                    val platform = platformDao.getById(localPlatformId) ?: return@forEach
                    _progress.value = _progress.value.copy(
                        platformName = platform.displayName,
                        platformsDone = step,
                        platformsTotal = totalSteps,
                        gamesInPlatform = platform.romCount, // rough total until paging reports the exact one
                        gamesDoneInPlatform = 0,
                        message = "Syncing ${platform.displayName}",
                    )
                    syncPlatformRoms(platform.rommId, localPlatformId)
                    step++
                }

                // Followed collections: pull their ROMs, but only for platforms that are being synced.
                if (followed.isNotEmpty()) {
                    val platformMap = platformDao.getAll().associateBy { it.rommId }
                    followed.forEach { collectionRommId ->
                        _progress.value = _progress.value.copy(
                            platformName = "Collection",
                            platformsDone = step,
                            platformsTotal = totalSteps,
                            message = "Syncing collection",
                        )
                        syncCollectionRoms(collectionRommId, platformMap)
                        step++
                    }
                }

                syncCollections()
                syncVirtualCollections()

                _progress.value = SyncProgress(running = false, message = "Sync complete")
            }.onFailure {
                _lastError.value = it.message
                _progress.value = SyncProgress(running = false, message = "Sync failed: ${it.message}")
            }
        }
    }

    /**
     * Syncs only the followed collections — their ROMs plus collection metadata — without paging every
     * platform's library. Platform metadata is refreshed first so a collection's ROMs resolve to a local
     * platform; ROMs on platforms that aren't being synced are skipped. No-op returns a message if
     * already running or offline.
     */
    suspend fun syncCollectionsOnly(): Result<Unit> {
        if (mutex.isLocked) return Result.failure(IllegalStateException("Sync already in progress"))
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        return mutex.withLock {
            runCatching {
                _lastError.value = null
                val followed = settings.current.followedCollectionRommIds
                _progress.value = SyncProgress(running = true, message = "Syncing collections...")

                // Refresh platform metadata so each collection's ROMs map to a local platform.
                api.getPlatforms().filter { it.romCount >= 0 }.forEach { syncPlatformMetadata(it) }

                if (followed.isNotEmpty()) {
                    val platformMap = platformDao.getAll().associateBy { it.rommId }
                    followed.forEachIndexed { index, collectionRommId ->
                        _progress.value = _progress.value.copy(
                            platformName = "Collection",
                            platformsDone = index,
                            platformsTotal = followed.size,
                            message = "Syncing collection",
                        )
                        syncCollectionRoms(collectionRommId, platformMap)
                    }
                }

                syncCollections()
                syncVirtualCollections()

                _progress.value = SyncProgress(running = false, message = "Collections synced")
            }.onFailure {
                _lastError.value = it.message
                _progress.value = SyncProgress(running = false, message = "Sync failed: ${it.message}")
            }
        }
    }

    /**
     * Refreshes just the given games' metadata/props from the server (re-fetches each ROM and upserts
     * it), leaving the rest of the library untouched. Returns how many were successfully refreshed.
     */
    suspend fun syncGames(games: List<Game>): Result<Int> = runCatching {
        val api = connection.api ?: throw IllegalStateException("Not connected")
        var count = 0
        _progress.value = SyncProgress(running = true, platformsTotal = games.size, message = "Syncing downloaded games")
        try {
            games.forEachIndexed { index, game ->
                val rommId = game.rommId ?: return@forEachIndexed
                _progress.value = _progress.value.copy(platformsDone = index, message = game.title)
                runCatching {
                    upsertRom(api.getRom(rommId), game.platformId)
                    count++
                }
            }
            _progress.value = SyncProgress(running = false, message = "Sync complete")
        } catch (t: Throwable) {
            _progress.value = SyncProgress(running = false, message = "Sync failed: ${t.message}")
            throw t
        }
        count
    }

    private suspend fun syncCollectionRoms(collectionRommId: Long, platformMap: Map<Long, dev.rommcart.core.model.Platform>) {
        val api = connection.api ?: return
        // When ON, bring in a collection's games even from platforms that aren't being synced; when
        // OFF, a collection never resurrects games for a disabled platform (whose local games were
        // deleted when it was disabled).
        val includeUnsynced = settings.current.showAllCollectionGames
        var offset = 0
        var total = Int.MAX_VALUE
        while (offset < total) {
            val page = api.getRoms(collectionId = collectionRommId, limit = PAGE_SIZE, offset = offset, withFiles = true)
            total = page.total
            if (page.items.isEmpty()) break
            page.items.forEach { rom ->
                val platform = platformMap[rom.platformId] ?: return@forEach
                if (!platform.syncEnabled && !includeUnsynced) return@forEach
                upsertRom(rom, platform.id)
            }
            offset += page.items.size
            if (page.items.size < PAGE_SIZE) break
        }
    }

    /** Syncs a single platform's ROMs, reporting through [progress] so the UI dock reflects it. */
    suspend fun syncPlatform(localPlatformId: Long): Result<Unit> {
        if (mutex.isLocked) return Result.failure(IllegalStateException("Sync already in progress"))
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        val platform = platformDao.getById(localPlatformId) ?: return Result.failure(IllegalStateException("Unknown platform"))
        return mutex.withLock {
            runCatching {
                _lastError.value = null
                _progress.value = SyncProgress(
                    running = true,
                    platformName = platform.displayName,
                    platformsTotal = 1,
                    gamesInPlatform = platform.romCount,
                    message = "Syncing ${platform.displayName}",
                )
                val remote = api.getPlatform(platform.rommId)
                syncPlatformMetadata(remote)
                syncPlatformRoms(platform.rommId, localPlatformId)
                _progress.value = SyncProgress(running = false, message = "Sync complete")
            }.onFailure {
                _lastError.value = it.message
                _progress.value = SyncProgress(running = false, message = "Sync failed: ${it.message}")
            }
        }
    }

    /** Returns (localPlatformId, syncEnabled). */
    private fun syncPlatformMetadata(remote: RomMPlatform): Pair<Long, Boolean> {
        val local = platformDao.getByRommId(remote.id)
        val localId = platformDao.upsert(
            (local ?: newPlatform(remote)).let { existing ->
                (local ?: existing).copy(
                    rommId = remote.id,
                    slug = remote.slug,
                    fsSlug = remote.fsSlug ?: remote.slug,
                    name = remote.name,
                    displayName = remote.effectiveName,
                    romCount = remote.romCount,
                    urlLogo = remote.urlLogo,
                )
            },
        )
        // Firmware discovery from platform payload.
        remote.firmware.forEach { fw ->
            firmwareDao.upsert(
                Firmware(
                    rommId = fw.id,
                    platformId = localId,
                    fileName = fw.fileName,
                    fileSizeBytes = fw.fileSizeBytes,
                    md5Hash = fw.md5Hash,
                    isVerified = fw.isVerified,
                ),
            )
        }
        val enabled = platformDao.getById(localId)?.syncEnabled ?: true
        return localId to enabled
    }

    private fun newPlatform(remote: RomMPlatform) = dev.rommcart.core.model.Platform(
        id = 0,
        rommId = remote.id,
        slug = remote.slug,
        fsSlug = remote.fsSlug ?: remote.slug,
        name = remote.name,
        displayName = remote.effectiveName,
        romCount = remote.romCount,
        urlLogo = remote.urlLogo,
    )

    private suspend fun syncPlatformRoms(rommPlatformId: Long, localPlatformId: Long) {
        val api = connection.api ?: return

        var offset = 0
        var total = Int.MAX_VALUE
        var fetched = 0
        // Every rom id the server returned for this platform. Collected before the region filter so a
        // filtered-out game is never mistaken for a server-side deletion during the prune below.
        val serverRommIds = HashSet<Long>()
        val regionFilter = settings.current.syncRegionFilter.split(",").map { it.trim() }.filter { it.isNotBlank() }

        while (offset < total) {
            val page = api.getRoms(
                platformId = rommPlatformId,
                limit = PAGE_SIZE,
                offset = offset,
                withFiles = true,
            )
            total = page.total
            if (page.items.isEmpty()) break

            page.items.forEach { rom ->
                serverRommIds += rom.id
                if (regionFilter.isNotEmpty() && rom.regions.isNotEmpty() &&
                    rom.regions.none { r -> regionFilter.any { it.equals(r, ignoreCase = true) } }
                ) {
                    return@forEach
                }
                upsertRom(rom, localPlatformId)
                fetched++
            }
            _progress.value = _progress.value.copy(gamesDoneInPlatform = fetched, gamesInPlatform = total)
            offset += page.items.size
            if (page.items.size < PAGE_SIZE) break
        }

        // Remove local games that no longer exist on the server. Guarded so a truncated or failed
        // page-through never wipes the library: only prune when the ids we saw account for the server's
        // own reported total (0 included, which correctly clears an emptied platform). A mid-sync
        // exception propagates out before reaching here, leaving the local copy intact.
        if (settings.current.deleteOrphansOnSync && total != Int.MAX_VALUE && serverRommIds.size == total) {
            val orphans = (gameDao.getRommIdsForPlatform(localPlatformId) - serverRommIds).toList()
            if (orphans.isNotEmpty()) gameDao.deleteByRommIds(orphans)
        }
    }

    /**
     * Unlike `path_cover_*`, RomM's `path_manual` is a bare filesystem-relative path (e.g.
     * "roms/243/5195/manual/5195.pdf") rather than a web-ready one — it's missing the
     * "assets/romm/resources/" prefix that cover paths already include. Add it back so
     * [dev.rommcart.core.api.RomMApi.downloadAsset] resolves to the real file instead of the SPA's
     * catch-all route (which 200s with an HTML page for any unrecognized path).
     */
    private fun manualAssetPath(pathManual: String?): String? {
        if (pathManual.isNullOrBlank()) return null
        val trimmed = pathManual.removePrefix("/")
        return if (trimmed.startsWith("assets/romm/resources/")) trimmed else "assets/romm/resources/$trimmed"
    }

    private fun upsertRom(rom: RomMRom, localPlatformId: Long) {
        val existing = gameDao.getByRommId(rom.id)
        val title = rom.displayTitle
        val game = Game(
            id = existing?.id ?: 0,
            rommId = rom.id,
            platformId = localPlatformId,
            platformSlug = rom.platformSlug ?: "",
            title = title,
            sortTitle = TextUtils.sortTitle(title),
            searchTitle = TextUtils.normalizeSearch(title),
            fileName = rom.fsName,
            fsExtension = rom.fsExtension,
            localPath = existing?.localPath,
            m3uPath = existing?.m3uPath,
            isMultiDisc = rom.multi || rom.siblings.isNotEmpty(),
            fileSizeBytes = rom.fsSizeBytes.takeIf { it > 0 },
            summary = rom.summary,
            releaseYear = rom.effReleaseEpoch?.let { epochToYear(it) } ?: TextUtils.extractYear(rom.firstReleaseDate),
            genres = rom.effGenres.joinOr(),
            franchises = rom.effFranchises.joinOr(),
            companies = rom.effCompanies.joinOr(),
            collections = rom.effCollections.joinOr(),
            gameModes = rom.effGameModes.joinOr(),
            regions = rom.regions.joinOr(),
            languages = rom.languages.joinOr(),
            players = rom.effPlayerCount?.takeIf { it.isNotBlank() },
            rating = rom.effRating,
            youtubeVideoId = rom.youtubeVideoId,
            igdbId = rom.igdbId,
            raId = rom.raId,
            hasheousId = rom.hasheousId,
            coverPath = existing?.coverPath,
            urlCover = rom.pathCoverLarge ?: rom.pathCoverSmall ?: rom.urlCover,
            backgroundPath = existing?.backgroundPath,
            gradientColors = existing?.gradientColors,
            // mergedScreenshots is what current servers put on the list-sync rom (the other two are
            // legacy spellings), so it's the one that actually populates the Continue Playing rail's
            // screenshot art.
            screenshotUrls = (rom.pathScreenshots + rom.urlScreenshots + rom.mergedScreenshots).distinct().joinOr(),
            urlTitleScreen = rom.titleScreenUrl,
            titleScreenPath = existing?.titleScreenPath,
            screenshotPath = existing?.screenshotPath,
            manualUrl = if (rom.hasManual) manualAssetPath(rom.pathManual) ?: rom.urlManual else null,
            userRating = rom.romUser?.rating ?: 0,
            userDifficulty = rom.romUser?.difficulty ?: 0,
            completion = rom.romUser?.completion ?: 0,
            status = rom.romUser?.status,
            backlogged = rom.romUser?.backlogged ?: false,
            nowPlaying = rom.romUser?.nowPlaying ?: false,
            isFavorite = existing?.isFavorite ?: false,
            isHidden = rom.romUser?.hidden ?: (existing?.isHidden ?: false),
            playCount = existing?.playCount ?: 0,
            playTimeMinutes = existing?.playTimeMinutes ?: 0,
            lastPlayed = existing?.lastPlayed,
            addedAt = existing?.addedAt ?: System.currentTimeMillis(),
            achievementCount = existing?.achievementCount ?: 0,
            earnedAchievementCount = existing?.earnedAchievementCount ?: 0,
            achievementsFetchedAt = existing?.achievementsFetchedAt,
        )
        val gameId = gameDao.upsertByRommId(game)

        // Consolidate multi-file/disc entries. Preserve each file's downloaded state (localPath) across
        // syncs — replaceForGame otherwise resets it, which would hide the multi-file play picker after
        // a reboot until files are re-downloaded. Only carry it over if the file is still on disk.
        if (rom.files.isNotEmpty()) {
            val existingPaths = gameFileDao.getByGame(gameId).associate { it.rommFileId to it.localPath }
            val files = rom.files.mapIndexed { idx, f ->
                GameFile(
                    gameId = gameId,
                    rommFileId = f.id,
                    fileName = f.fileName,
                    category = f.category,
                    fileSizeBytes = f.fileSizeBytes,
                    localPath = existingPaths[f.id]?.takeIf { java.io.File(it).exists() },
                    discIndex = if (rom.multi) idx else null,
                )
            }
            gameFileDao.replaceForGame(gameId, files)
        }
    }

    // -- Collections ---------------------------------------------------------

    private suspend fun syncCollections() {
        val api = connection.api ?: return
        collectionDao.deleteByType(CollectionType.SMART)
        runCatching {
            api.getCollections().forEach { remote -> upsertRemoteCollection(remote, favorite = remote.isFavorite) }
        }
        runCatching {
            api.getSmartCollections().forEach { remote -> upsertRemoteCollection(remote, type = CollectionType.SMART) }
        }
        // Favorites: map RomM favorite collection membership to per-game flag.
        runCatching {
            val favCollections = api.getCollections().filter { it.isFavorite }
            val favRommIds = favCollections.flatMap { it.romIds }.toSet()
            favRommIds.forEach { rommId -> gameDao.getByRommId(rommId)?.let { gameDao.setFavorite(it.id, true) } }
        }
        // "Show all collection games" reconciliation: now that membership has been rebuilt above, drop
        // non-synced games that no longer belong to any server collection so stale entries don't linger.
        if (settings.current.showAllCollectionGames) gameDao.deleteUnsyncedOrphanGames()
    }

    private fun upsertRemoteCollection(
        remote: RomMCollection,
        favorite: Boolean = false,
        type: CollectionType = CollectionType.USER,
    ) {
        val localGameIds = remote.romIds.mapNotNull { gameDao.getByRommId(it)?.id }
        collectionDao.upsert(
            Collection(
                rommId = remote.id,
                name = remote.name,
                description = remote.description,
                type = if (favorite) CollectionType.FAVORITE else type,
                isFavorite = favorite,
                gameIds = localGameIds,
            ),
        )
    }

    /**
     * Rebuilds the derived genre/game-mode/series collections from the games already in the local DB
     * when none exist yet — so an app update that added these groupings surfaces them without waiting
     * for a full network resync. Local-only (no server call); safe to call on boot. No-op once built
     * or when the library is empty; a subsequent full [sync] rebuilds them from scratch as usual.
     */
    fun populateDerivedCollectionsIfNeeded() {
        val derived = listOf(CollectionType.GENRE, CollectionType.GAME_MODE, CollectionType.FRANCHISE)
        if (derived.any { collectionDao.countByType(it) > 0 }) return
        if (gameDao.getAllVisible().isEmpty()) return
        syncVirtualCollections()
    }

    /** Rebuilds locally-derived collections, grouping games by genre, game mode, and franchise (series). */
    private fun syncVirtualCollections() {
        // Clear each derived type (plus the legacy VIRTUAL rows from before the split) before rebuilding.
        listOf(CollectionType.GENRE, CollectionType.GAME_MODE, CollectionType.FRANCHISE, CollectionType.VIRTUAL)
            .forEach { collectionDao.deleteByType(it) }
        val all = gameDao.getAllVisible()

        fun build(type: CollectionType, selector: (Game) -> List<String>) {
            all.flatMap { g -> selector(g).map { it to g.id } }
                .groupBy({ it.first }, { it.second })
                .filter { it.key.isNotBlank() && it.value.size >= 2 }
                .forEach { (value, ids) ->
                    collectionDao.upsert(
                        Collection(
                            rommId = null,
                            name = value,
                            type = type,
                            gameIds = ids,
                        ),
                    )
                }
        }
        build(CollectionType.GENRE) { it.genreList }
        build(CollectionType.GAME_MODE) { it.gameModeList }
        build(CollectionType.FRANCHISE) { it.franchiseList }
    }

    companion object {
        const val PAGE_SIZE = 100
    }
}

private fun List<String>.joinOr(): String? = filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.joinToString("|")

private fun epochToYear(epochSeconds: Long): Int? =
    runCatching {
        java.time.Instant.ofEpochSecond(epochSeconds).atZone(java.time.ZoneOffset.UTC).year
    }.getOrNull()?.takeIf { it in 1950..2100 }
