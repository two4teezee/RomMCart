package dev.rommcart.desktop.app

import dev.rommcart.core.achievement.AchievementService
import dev.rommcart.core.api.ConnectionState
import dev.rommcart.core.api.DeviceAuthChallenge
import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.cache.ImageCache
import dev.rommcart.core.db.CollectionDao
import dev.rommcart.core.db.Database
import dev.rommcart.core.db.EmulatorConfigDao
import dev.rommcart.core.db.EmulatorDao
import dev.rommcart.core.db.FirmwareDao
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.PlatformDao
import dev.rommcart.core.download.DownloadManager
import dev.rommcart.core.emulator.EmulatorDetector
import dev.rommcart.core.emulator.GameLauncher
import dev.rommcart.core.emulator.LaunchResult
import dev.rommcart.core.emulator.PlaySessionTracker
import dev.rommcart.core.model.Collection
import dev.rommcart.core.model.DownloadStatus
import dev.rommcart.core.model.Emulator
import dev.rommcart.core.model.Game
import dev.rommcart.core.model.Platform
import dev.rommcart.core.model.continuePlayingArtPath
import dev.rommcart.core.model.continuePlayingArtToFetch
import dev.rommcart.core.prefs.AppSettings
import dev.rommcart.core.prefs.ContinuePlayingArt
import dev.rommcart.core.prefs.SettingsStore
import dev.rommcart.core.savesync.SaveSyncEngine
import dev.rommcart.core.storage.StorageDir
import dev.rommcart.core.storage.StorageManager
import dev.rommcart.core.sync.BackgroundScheduler
import dev.rommcart.core.sync.LibrarySync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Top-level navigation destinations. */
sealed interface Screen {
    data object FirstRun : Screen
    data object Home : Screen
    data object Library : Screen
    data object Collections : Screen
    data object Downloads : Screen
    data object SaveSync : Screen
    data object Settings : Screen
    data object Platforms : Screen
    data class GameDetail(val gameId: Long) : Screen
    data class PlatformLibrary(val platformId: Long) : Screen
    data class CollectionView(val collectionId: Long) : Screen
}

/** State for the back/forward arrows in the nav rail. */
data class NavArrows(val canBack: Boolean = false, val canForward: Boolean = false)

/**
 * Progress shown in the floating dock for save-sync activity — a bulk "Save Sync" run, the automatic
 * pre-launch / post-play sync, and the brief "launching" step. [message] is the full dock title.
 */
data class SaveSyncProgress(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val message: String = "",
    /** True while spawning the emulator (dock shows a play icon instead of the sync icon). */
    val launching: Boolean = false,
) {
    /** 0f..1f, or -1f while the total isn't known yet. */
    val fraction: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else -1f
}

/**
 * A phase of a sync run that has no dedicated dock row of its own (media fetches, achievement refresh).
 * One generic line so the dock keeps reporting for as long as the Sync button says it is working.
 */
data class SyncTaskProgress(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val message: String = "",
) {
    /** 0f..1f, or -1f while the total isn't known (renders as an indeterminate bar). */
    val fraction: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else -1f
}

/** A transient post-sync flash message; [error] picks the icon/colour (check vs error). */
data class SaveSyncFlashState(val message: String, val error: Boolean = false)

/** Snapshot of the library for the UI. */
data class LibraryState(
    /** Full catalog of known platforms (for the sync picker / selection). */
    val platforms: List<Platform> = emptyList(),
    /** Platforms that actually have synced games locally (for browsing). */
    val browsablePlatforms: List<Platform> = emptyList(),
    val continuePlaying: List<Game> = emptyList(),
    val recentlyAdded: List<Game> = emptyList(),
    val pinnedCollections: List<Collection> = emptyList(),
    val allGames: List<Game> = emptyList(),
    val collections: List<Collection> = emptyList(),
    val emulators: List<Emulator> = emptyList(),
    /** Platform-level emulator assignments, keyed by platform id. */
    val platformConfigs: Map<Long, dev.rommcart.core.model.EmulatorConfig> = emptyMap(),
)

/**
 * Central UI state holder. Bridges core services to Compose. Not a full MVVM
 * framework, but exposes StateFlows the UI observes and action methods it calls.
 */
class AppState(
    val settings: SettingsStore,
    val connection: RomMConnection,
    private val platformDao: PlatformDao,
    private val gameDao: GameDao,
    private val collectionDao: CollectionDao,
    private val firmwareDao: FirmwareDao,
    private val emulatorDao: EmulatorDao,
    private val emulatorConfigDao: EmulatorConfigDao,
    private val database: Database,
    val librarySync: LibrarySync,
    val downloadManager: DownloadManager,
    val imageCache: ImageCache,
    private val mediaStore: dev.rommcart.core.cache.MediaStore,
    val activityLog: dev.rommcart.core.activity.ActivityLog,
    private val emulatorDetector: EmulatorDetector,
    private val gameLauncher: GameLauncher,
    private val playSessionTracker: PlaySessionTracker,
    val saveSyncEngine: SaveSyncEngine,
    private val saveWatcher: dev.rommcart.core.savesync.SaveWatcher,
    val achievementService: AchievementService,
    private val backgroundScheduler: BackgroundScheduler,
    private val storageManager: StorageManager,
    private val updateChecker: dev.rommcart.core.update.UpdateChecker,
    private val updateInstaller: dev.rommcart.core.update.UpdateInstaller,
    private val thisDayInGaming: dev.rommcart.core.gaming.ThisDayInGamingService,
    val scope: CoroutineScope,
) {
    private val _screen = MutableStateFlow<Screen>(Screen.Home)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    /**
     * A history entry: the screen, the top-level tab it was viewed under (for the nav highlight), and the
     * Previous/Next Game browse list active on it — so returning to a game restores the arrows it had,
     * rather than inheriting whatever list a game opened from it (e.g. a related game) left behind.
     */
    private data class NavEntry(val screen: Screen, val tab: Screen, val siblings: List<Long> = emptyList())
    private val backStack = ArrayDeque<NavEntry>()

    /**
     * Session memory for the "Sticky Tab View" preference: the DetailTab index the user last viewed in a
     * game's detail view. Survives the key(gameId) that recreates the screen on Next/Previous, so the next
     * game can open on the same tab. In-memory only (not persisted across restarts).
     */
    var lastGameDetailTabIndex: Int? = null

    /** The top-level tab currently being browsed; drilling into a game/collection keeps this tab. */
    private var currentTab: Screen = Screen.Home
    private val _activeTab = MutableStateFlow<Screen>(Screen.Home)
    val activeTab: StateFlow<Screen> = _activeTab.asStateFlow()

    private val _library = MutableStateFlow(LibraryState())
    val library: StateFlow<LibraryState> = _library.asStateFlow()

    /** Tiles member game covers into a per-collection mosaic thumbnail (see updateGameCollections/sync). */
    private val collectionCovers = CollectionCoverComposer(settings, gameDao, collectionDao)

    val connectionState: StateFlow<ConnectionState> = connection.state
    private val log = org.slf4j.LoggerFactory.getLogger("dev.rommcart.desktop.app.AppState")

    val settingsFlow: StateFlow<AppSettings> = settings.settings
    val syncProgress = librarySync.progress
    val downloadQueue = downloadManager.queue
    val saveConflicts = saveSyncEngine.conflicts

    private val _launchResult = MutableStateFlow<LaunchResult?>(null)
    val launchResult: StateFlow<LaunchResult?> = _launchResult.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    val activeGame = playSessionTracker.activeGame

    init {
        playSessionTracker.onSessionEnd = { game ->
            // Stop watching, then (when the feature is on) reconcile saves and upload any states that
            // changed during the session — the automatic half of "watch saves during play". Progress
            // shows in the dock while it runs, then a brief "synced" flash that fades out.
            saveWatcher.stop()
            if (settings.current.saveWatcherEnabled) {
                _saveSyncProgress.value = SaveSyncProgress(running = true, message = "Syncing saves — ${game.title}")
                var states = 0
                val ok = runCatching {
                    saveSyncEngine.syncGame(game).getOrThrow()
                    states = saveSyncEngine.uploadChangedStates(game)
                }.isSuccess
                _saveSyncProgress.value = SaveSyncProgress(running = false)
                if (ok) {
                    flashSaveSync("Saves synced — ${game.title}" + if (states > 0) " · uploaded $states state${if (states == 1) "" else "s"}" else "")
                } else {
                    flashSaveSync("Save sync failed — ${game.title}", error = true)
                }
            }
            reloadLibrary()
        }
        // Refresh the library whenever a download finishes, so screens reading `game.isDownloaded`
        // (e.g. the game detail Play/Download button) update live instead of needing a manual refresh.
        scope.launch {
            var completedIds = emptySet<Long>()
            downloadQueue.collect { items ->
                val nowCompleted = items.filter { it.status == DownloadStatus.COMPLETED }.mapTo(mutableSetOf()) { it.id }
                if (!completedIds.containsAll(nowCompleted)) reloadLibrary()
                completedIds = nowCompleted
            }
        }
        // On exit, delete the cached media of platforms unsynced during this session (their games are
        // already removed; this scrubs the now-orphaned covers/backgrounds/badges/logos/manuals).
        Runtime.getRuntime().addShutdownHook(Thread { runCatching { scrubUnsyncedPlatformMedia() } })
    }

    /** Platform slugs unsynced this session, pending media cleanup on close. */
    private val platformMediaToScrub = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private fun scrubUnsyncedPlatformMedia() {
        val root = java.io.File(settings.current.effectiveImageCacheDir)
        synchronized(platformMediaToScrub) { platformMediaToScrub.toList() }.forEach { slug ->
            val safe = dev.rommcart.core.util.sanitizeFileName(slug)
            listOf("covers", "backgrounds", "badges", "logos", "Manuals").forEach { kind ->
                java.io.File(java.io.File(root, kind), safe).deleteRecursively()
            }
        }
    }

    // -- Boot ----------------------------------------------------------------

    fun boot() {
        _screen.value = if (settings.current.firstRunComplete) Screen.Home else Screen.FirstRun
        reloadLibrary()
        scope.launch(Dispatchers.IO) {
            // Build the genre/game-mode/series collections from the local library if a prior version
            // never did (they're normally rebuilt by a full sync). Local-only, so it also works offline.
            librarySync.populateDerivedCollectionsIfNeeded()
            reloadLibrary()
        }
        // Switching the Continue Playing art style needs the newly-chosen images fetched; the rail reads
        // them straight from the DB, so a reload is all it takes once they land.
        scope.launch {
            settingsFlow.map { it.continuePlayingArt }.distinctUntilChanged().drop(1).collect {
                cacheContinuePlayingArt(_library.value.continuePlaying)
            }
        }
        // The pass above needs a server, and the reload in this very method runs before the reconnect
        // below has had a chance to finish — so run it again whenever a connection actually comes up.
        // Without this a session that starts on a wide style never fetches anything at all.
        scope.launch {
            connectionState.filterIsInstance<ConnectionState.Connected>().collect {
                cacheContinuePlayingArt(_library.value.continuePlaying)
            }
        }
        scope.launch {
            connection.reconnectFromStored()
            if (connection.isConnected) {
                if (settings.current.backgroundSaveSyncEnabled) backgroundScheduler.start()
                imageCache.refreshMissing()
            }
        }
        scope.launch(Dispatchers.IO) {
            // One-time: relocate flat-cached art into the per-platform/per-game folder layout, then
            // record it so it doesn't run again (per-item failures are swallowed; a systemic failure
            // leaves the flag unset so it retries next launch).
            if (!settings.current.cacheLayoutMigrated) {
                val ok = runCatching {
                    imageCache.migrateLayout()
                    downloadManager.migrateManuals()
                }.isSuccess
                if (ok) settings.update { it.copy(cacheLayoutMigrated = true) }
                reloadLibrary()
            }
            // One-time: shrink already-cached covers/backgrounds to WebP (the relocate pass moves them
            // verbatim; this re-encodes them). Idempotent — skips anything already WebP.
            if (!settings.current.artReencoded) {
                val ok = runCatching { imageCache.reencodeExistingArt() }.isSuccess
                if (ok) settings.update { it.copy(artReencoded = true) }
                reloadLibrary()
            }
            // Build any missing collection mosaic covers from already-cached art (idempotent; skips ones
            // whose thumbnail already exists), so existing collections show thumbnails without a resync.
            collectionCovers.regenerateAll()
            reloadLibrary()
        }
        // Detect emulators in the background.
        scope.launch(Dispatchers.IO) {
            emulatorDetector.detectAndStore()
            reloadLibrary()
        }
    }

    // -- Navigation ----------------------------------------------------------

    // Browser-style history: back returns to wherever you came from (a collection, Home, the
    // Library grid, …) under the same tab, forward re-does. Arrows are driven by these stacks.
    private val forwardStack = ArrayDeque<NavEntry>()
    // Last screen visited under each browsable tab, so a nav-rail click restores where you left off.
    private var lastLibraryScreen: Screen = Screen.Library
    private var lastCollectionsScreen: Screen = Screen.Collections

    private val _navArrows = MutableStateFlow(NavArrows())
    val navArrows: StateFlow<NavArrows> = _navArrows.asStateFlow()

    /** Applies a (screen, tab) pair as the current view and refreshes derived nav state. */
    private fun setCurrent(screen: Screen, tab: Screen) {
        _screen.value = screen
        currentTab = tab
        _activeTab.value = tab
        when (tab) {
            is Screen.Library -> lastLibraryScreen = screen
            is Screen.Collections -> lastCollectionsScreen = screen
            else -> {}
        }
        _navArrows.value = NavArrows(
            canBack = backStack.isNotEmpty(),
            canForward = forwardStack.isNotEmpty(),
        )
    }

    /** Drill-in navigation within the current tab (open a game/collection/platform). */
    fun navigate(target: Screen) {
        if (_screen.value == target) return
        backStack.addLast(NavEntry(_screen.value, currentTab, _browseSiblings.value))
        forwardStack.clear()
        setCurrent(target, currentTab)
    }

    // The ordered game ids of the list a game was opened from (filtered library, collection, rail…),
    // powering Previous/Next Game on the detail view. Empty when opened without a list context.
    private val _browseSiblings = MutableStateFlow<List<Long>>(emptyList())
    val browseSiblings: StateFlow<List<Long>> = _browseSiblings.asStateFlow()

    fun openGame(gameId: Long, siblings: List<Long> = emptyList()) {
        // Push the current screen (with the siblings it had) first, then adopt this game's own list — so
        // the pushed history entry keeps the origin's arrows and back() can restore them.
        navigate(Screen.GameDetail(gameId))
        _browseSiblings.value = siblings
    }

    fun openCollection(collectionId: Long) = navigate(Screen.CollectionView(collectionId))

    /**
     * Moves to a sibling game within the current browse list. Replaces the detail view rather than
     * pushing history, so the section Back arrow still returns to the origin list, not each browsed game.
     */
    private fun browseToGame(gameId: Long) {
        forwardStack.clear()
        setCurrent(Screen.GameDetail(gameId), currentTab)
    }

    fun browsePrevious(currentId: Long) {
        val list = _browseSiblings.value
        val i = list.indexOf(currentId)
        if (i > 0) browseToGame(list[i - 1])
    }

    fun browseNext(currentId: Long) {
        val list = _browseSiblings.value
        val i = list.indexOf(currentId)
        if (i in 0 until list.lastIndex) browseToGame(list[i + 1])
    }

    fun back(): Boolean {
        val prev = backStack.removeLastOrNull() ?: return false
        forwardStack.addLast(NavEntry(_screen.value, currentTab, _browseSiblings.value))
        _browseSiblings.value = prev.siblings
        setCurrent(prev.screen, prev.tab)
        return true
    }

    fun forward(): Boolean {
        val next = forwardStack.removeLastOrNull() ?: return false
        backStack.addLast(NavEntry(_screen.value, currentTab, _browseSiblings.value))
        _browseSiblings.value = next.siblings
        setCurrent(next.screen, next.tab)
        return true
    }

    // The top-right arrows are just browser back/forward.
    fun sectionBack() { back() }
    fun sectionForward() { forward() }

    /**
     * Nav-rail tab click. Switches the active tab; for Library/Collections, collapses to the landing
     * grid if you're already on that tab, otherwise restores that tab's last-viewed screen.
     */
    fun goTop(target: Screen) {
        val destination = when (target) {
            is Screen.Library -> if (currentTab is Screen.Library) Screen.Library else lastLibraryScreen
            is Screen.Collections -> if (currentTab is Screen.Collections) Screen.Collections else lastCollectionsScreen
            else -> target
        }
        if (_screen.value == destination && currentTab == target) return
        backStack.addLast(NavEntry(_screen.value, currentTab, _browseSiblings.value))
        forwardStack.clear()
        setCurrent(destination, target)
    }

    // -- Library data --------------------------------------------------------

    fun reloadLibrary() {
        scope.launch(Dispatchers.IO) {
            val platforms = platformDao.getAll()
            val browsable = platforms.filter { gameDao.countByPlatform(it.id) > 0 }
            val state = LibraryState(
                platforms = platforms,
                browsablePlatforms = browsable,
                continuePlaying = gameDao.getContinuePlaying(),
                recentlyAdded = gameDao.getRecentlyAdded(),
                // Collections with no (locally-present) games are hidden from every browse surface;
                // a direct link via collectionById still resolves them.
                pinnedCollections = collectionDao.getPinned().filter { it.gameIds.isNotEmpty() },
                allGames = gameDao.getAllVisible(),
                collections = collectionDao.getAll().filter { it.gameIds.isNotEmpty() },
                emulators = emulatorDao.getAll(),
                platformConfigs = emulatorConfigDao.allPlatformConfigs(),
            )
            _library.value = state
            cacheContinuePlayingArt(state.continuePlaying)
        }
    }

    // Rail art that needs no further work this session, keyed "<style>-<gameId>": either it's queued for
    // download, or the server told us it has none. A key is claimed only once the outcome is known, so a
    // lookup that fell over is retried on the next pass rather than written off — but a settled game is
    // never re-queued, which is what stops the reload each pass ends with from looping.
    private val settledRailArt = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    // One pass at a time. A reload, a reconnect, and a style change can all land together, and without
    // this each would run the same batch of per-game lookups.
    private val railArtPassRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Caches the Continue Playing rail's in-game art for the games it's about to show. Scoped to that
     * rail (20 games at most) rather than the whole library, so picking a title-screen/screenshot style
     * doesn't pull a second image for every game you own. Reloads once the queue drains so the
     * freshly-cached paths reach the UI.
     *
     * Needs a server, and deliberately claims nothing while there isn't one: [boot] reloads the library
     * before `reconnectFromStored` has finished, so the first pass of a session almost always lands
     * offline. Connecting re-triggers it.
     */
    private fun cacheContinuePlayingArt(games: List<Game>) {
        val style = settings.current.continuePlayingArt
        if (!style.isWide || !connection.isConnected) return
        val todo = games.filter { it.continuePlayingArtPath(style) == null && "$style-${it.id}" !in settledRailArt }
        if (todo.isEmpty() || !railArtPassRunning.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            var queued = 0
            var unresolved = 0
            try {
                todo.forEach { game ->
                    val key = "$style-${game.id}"
                    val url = game.continuePlayingArtToFetch(style) ?: run {
                        // Couldn't ask (offline, server error) — leave it unclaimed and try again later.
                        val found = resolveRailArtUrl(game, style).getOrElse { unresolved++; return@forEach }
                        // Asked, and this game genuinely has none: settle it so we stop asking.
                        found ?: run { settledRailArt.add(key); return@forEach }
                    }
                    when (style) {
                        ContinuePlayingArt.TITLE_SCREEN -> imageCache.queueTitleScreen(game.id, url)
                        ContinuePlayingArt.SCREENSHOT -> imageCache.queueScreenshot(game.id, url)
                        ContinuePlayingArt.BOX_ART -> return@forEach
                    }
                    settledRailArt.add(key)
                    queued++
                }
            } finally {
                railArtPassRunning.set(false)
            }
            log.info(
                "Continue Playing art ({}): {} of {} games queued, {} unresolved",
                style, queued, todo.size, unresolved,
            )
            // The style can change while a pass runs; that pass skipped, so pick it up now.
            if (settings.current.continuePlayingArt != style) {
                cacheContinuePlayingArt(_library.value.continuePlaying)
                return@launch
            }
            if (queued == 0) return@launch
            withTimeoutOrNull(60_000) { imageCache.pending.first { it == 0 } }
            reloadLibrary()
        }
    }

    /**
     * Asks the server for one game's media URLs, records them, and returns the one [style] needs — null
     * inside a success when the game genuinely has none, a failure when the server couldn't be asked.
     *
     * A library sync records these too, but only for games synced *after* the build that added the
     * columns — so on an existing library every game starts out with neither URL known. Resolving them
     * here, for the handful of games the rail shows, is what keeps a display setting from silently
     * doing nothing until the user happens to run a full sync.
     */
    private suspend fun resolveRailArtUrl(game: Game, style: ContinuePlayingArt): Result<String?> =
        loadServerRom(game).map { rom ->
            val titleScreen = rom.titleScreenUrl
            val screenshots = (rom.pathScreenshots + rom.urlScreenshots + rom.mergedScreenshots)
                .filter { it.isNotBlank() }
                .distinct()
            if (titleScreen != null) gameDao.setTitleScreenUrl(game.id, titleScreen)
            if (screenshots.isNotEmpty()) gameDao.setScreenshotUrls(game.id, screenshots.joinToString("|"))
            when (style) {
                ContinuePlayingArt.TITLE_SCREEN -> titleScreen
                ContinuePlayingArt.SCREENSHOT -> screenshots.firstOrNull()
                ContinuePlayingArt.BOX_ART -> null
            }
        }

    fun gamesForPlatform(platformId: Long): List<Game> = gameDao.getByPlatform(platformId)

    /** Hidden games, for the Library screen's "Hidden" toggle — otherwise hidden games are excluded everywhere. */
    fun hiddenGames(platformId: Long? = null): List<Game> =
        if (platformId != null) gameDao.getHiddenByPlatform(platformId) else gameDao.getAllHidden()

    fun gameById(id: Long): Game? = gameDao.getById(id)

    /** Batched lookup — one IN-query per chunk instead of a query per id. Chunked under SQLite's bind limit. */
    fun gamesByIds(ids: List<Long>): List<Game> =
        if (ids.isEmpty()) emptyList() else ids.chunked(900).flatMap { gameDao.getByIds(it) }

    fun collectionById(id: Long): Collection? = collectionDao.getById(id)
    fun searchGames(term: String): List<Game> = if (term.isBlank()) emptyList() else gameDao.search(term)

    fun platformById(id: Long): Platform? = platformDao.getById(id)
    fun firmwareForPlatform(id: Long) = firmwareDao.getByPlatform(id)

    /** All firmware/BIOS files across every platform (a DB read; call off the UI thread). */
    fun allFirmware() = firmwareDao.getAll()

    // -- Actions -------------------------------------------------------------

    fun syncLibrary() {
        scope.launch { runLibrarySync() }
    }

    /** The body of [syncLibrary], suspending so callers can chain passes — see [runSyncButton]. */
    private suspend fun runLibrarySync() {
        librarySync.syncLibrary().onSuccess {
            imageCache.refreshMissing()
            reloadLibrary()
            showToast("Library synced")
            // Once covers have finished caching, build each collection's mosaic thumbnail.
            scope.launch(Dispatchers.IO) {
                withTimeoutOrNull(60_000) { imageCache.pending.first { it == 0 } }
                collectionCovers.regenerateAll()
                reloadLibrary()
            }
            // Opt-in: pull every synced game's full media set locally (potentially large).
            if (settings.current.autoDownloadMediaOnSync) {
                scope.launch(Dispatchers.IO) {
                    gameDao.getAllVisible().forEach { runCatching { downloadManager.downloadAllMedia(it) } }
                }
            }
        }.onFailure { showToast("Sync failed: ${it.message}") }
    }

    /** Syncs only the followed collections (their ROMs + collection metadata), not the whole library. */
    fun syncCollections() {
        scope.launch { runCollectionSync() }
    }

    /** The body of [syncCollections], suspending so callers can chain passes — see [runSyncButton]. */
    private suspend fun runCollectionSync() {
        librarySync.syncCollectionsOnly()
            .onSuccess {
                imageCache.refreshMissing()
                reloadLibrary()
                showToast("Collections synced")
                // Once covers finish caching, rebuild each collection's mosaic thumbnail.
                scope.launch(Dispatchers.IO) {
                    withTimeoutOrNull(60_000) { imageCache.pending.first { it == 0 } }
                    collectionCovers.regenerateAll()
                    reloadLibrary()
                }
            }
            .onFailure { showToast("Sync failed: ${it.message}") }
    }

    /** Syncs a single platform's ROMs from the server, leaving the rest of the library untouched. */
    fun syncPlatform(platformId: Long) {
        scope.launch {
            val name = platformById(platformId)?.displayName
            librarySync.syncPlatform(platformId)
                .onSuccess {
                    imageCache.refreshMissing()
                    reloadLibrary()
                    showToast(if (name != null) "$name synced" else "Platform synced")
                }
                .onFailure { showToast("Sync failed: ${it.message}") }
        }
    }

    // True while the Sync button's run is in flight — any of its passes, not just the downloaded one —
    // so the rail can show progress and a second press is ignored until it finishes.
    private val _syncRunning = MutableStateFlow(false)
    val syncRunning: StateFlow<Boolean> = _syncRunning.asStateFlow()

    private val _saveSyncProgress = MutableStateFlow(SaveSyncProgress())
    val saveSyncProgress: StateFlow<SaveSyncProgress> = _saveSyncProgress.asStateFlow()

    private val _syncTask = MutableStateFlow(SyncTaskProgress())
    val syncTask: StateFlow<SyncTaskProgress> = _syncTask.asStateFlow()

    // A short-lived "saves synced" message shown in the dock after a sync completes, then auto-cleared
    // (the UI fades it out). Used for the automatic post-play sync.
    private val _saveSyncFlash = MutableStateFlow<SaveSyncFlashState?>(null)
    val saveSyncFlash: StateFlow<SaveSyncFlashState?> = _saveSyncFlash.asStateFlow()
    private var saveSyncFlashJob: kotlinx.coroutines.Job? = null
    private fun flashSaveSync(message: String, error: Boolean = false) {
        saveSyncFlashJob?.cancel()
        _saveSyncFlash.value = SaveSyncFlashState(message, error)
        saveSyncFlashJob = scope.launch { kotlinx.coroutines.delay(4500); _saveSyncFlash.value = null }
    }

    /**
     * Reconciles saves (bidirectional, via the negotiate API) and uploads any changed save-states,
     * across every downloaded game. Fire-and-forget action (like [syncDownloaded]) — progress shows in
     * the floating dock, and any conflicts surface there as a link to the Save Sync resolution screen.
     */
    fun syncAllSaves() {
        if (_saveSyncProgress.value.running) return
        scope.launch(Dispatchers.IO) {
            val downloaded = gameDao.getAllVisible().filter { it.isDownloaded }
            when {
                downloaded.isEmpty() -> { showToast("No downloaded games to sync"); return@launch }
                !connection.isConnected -> { showToast("Not connected to the server"); return@launch }
            }
            _saveSyncProgress.value = SaveSyncProgress(running = true, total = downloaded.size, message = "Syncing saves…")
            try {
                var games = 0; var states = 0; var failed = 0
                downloaded.forEachIndexed { index, g ->
                    _saveSyncProgress.value = SaveSyncProgress(running = true, done = index, total = downloaded.size, message = "Syncing saves — ${g.title}")
                    runCatching {
                        saveSyncEngine.syncGame(g).getOrThrow()
                        states += saveSyncEngine.uploadChangedStates(g)
                        games++
                    }.onFailure { failed++ }
                }
                reloadLibrary()
                val summary = buildString {
                    append("Synced saves for $games game${if (games == 1) "" else "s"}")
                    if (states > 0) append(" · uploaded $states state${if (states == 1) "" else "s"}")
                    if (failed > 0) append(" · $failed failed")
                }
                showToast(summary)
            } finally {
                _saveSyncProgress.value = SaveSyncProgress(running = false)
            }
        }
    }

    /** Enables/disables the periodic background save-sync job, starting or stopping it immediately. */
    fun setBackgroundSaveSyncEnabled(enabled: Boolean) {
        settings.update { it.copy(backgroundSaveSyncEnabled = enabled) }
        if (enabled && connection.isConnected) backgroundScheduler.start() else backgroundScheduler.stop()
    }

    /**
     * Syncs only downloaded games with the server: refreshes their metadata/props and reconciles
     * their saves — no full library scan.
     */
    fun syncDownloaded() {
        if (_syncRunning.value) return
        scope.launch(Dispatchers.IO) {
            _syncRunning.value = true
            try {
                runDownloadedSync()
            } finally {
                _syncRunning.value = false
            }
        }
    }

    /**
     * The nav rail's Sync button. Runs whichever passes the "Sync button behavior" settings enable, in
     * sequence rather than concurrently — each pass writes the library DB, and a full platform sync
     * landing on top of a downloaded-games sync would have them fighting over the same rows.
     */
    fun runSyncButton() {
        if (_syncRunning.value) return
        val prefs = settings.current
        if (!prefs.syncButtonDownloadedGames && !prefs.syncButtonSelectedPlatforms && !prefs.syncButtonSelectedCollections) {
            showToast("No sync actions enabled — pick one in Settings › App Sync Options")
            return
        }
        scope.launch(Dispatchers.IO) {
            _syncRunning.value = true
            try {
                // Platforms first: it can pull in games the collection pass then groups, and both can
                // add games the downloaded pass would otherwise miss on this run.
                if (prefs.syncButtonSelectedPlatforms) runLibrarySync()
                if (prefs.syncButtonSelectedCollections) runCollectionSync()
                if (prefs.syncButtonDownloadedGames) runDownloadedSync()
            } finally {
                _syncRunning.value = false
            }
        }
    }

    /**
     * The downloaded-games pass. Reports its own reasons for doing nothing (empty/offline).
     *
     * Every phase drives a dock row, because the metadata phase is the *short* one: reconciling saves
     * and refreshing achievements each make a round trip per game, so a dock that went quiet after the
     * metadata pass left the rail claiming "Syncing…" over what looked like an idle app.
     */
    private suspend fun runDownloadedSync() {
        val downloaded = gameDao.getAllVisible().filter { it.isDownloaded }
        when {
            downloaded.isEmpty() -> { showToast("No downloaded games to sync"); return }
            !connection.isConnected -> { showToast("Not connected to the server"); return }
        }
        try {
            // Metadata/props — reports through librarySync's own progress flow (the dock's sync row).
            librarySync.syncGames(downloaded)

            // Saves + states, one round trip per game. The save-sync row already exists for exactly
            // this, and is what [syncAllSaves] drives.
            _saveSyncProgress.value = SaveSyncProgress(running = true, total = downloaded.size, message = "Syncing saves…")
            downloaded.forEachIndexed { index, g ->
                _saveSyncProgress.value = SaveSyncProgress(running = true, done = index, total = downloaded.size, message = "Syncing saves — ${g.title}")
                runCatching { saveSyncEngine.syncGame(g); saveSyncEngine.uploadChangedStates(g) }
            }
            _saveSyncProgress.value = SaveSyncProgress(running = false)

            // Honor the auto-media preference here too — re-read each game so we use the media
            // URLs the sync just refreshed, rather than the pre-sync snapshot.
            if (settings.current.autoDownloadMediaOnDownload) {
                downloaded.forEachIndexed { index, g ->
                    _syncTask.value = SyncTaskProgress(running = true, done = index, total = downloaded.size, message = "Downloading media — ${g.title}")
                    gameDao.getById(g.id)?.let { runCatching { downloadManager.downloadAllMedia(it) } }
                }
            }
            // Pull fresh RA earned state + badge art, so achievements unlocked since the last sync
            // show up here rather than only when a game's detail view is opened. No per-game callback
            // to count against, so this line runs indeterminate.
            _syncTask.value = SyncTaskProgress(running = true, message = "Refreshing achievements…")
            runCatching { achievementService.refreshProgression() }
            runCatching { achievementService.refreshForGames(downloaded.mapNotNull { gameDao.getById(it.id) }) }
        } finally {
            // Clear both rows even if a phase throws, so a failure can't strand the dock mid-report.
            _saveSyncProgress.value = SaveSyncProgress(running = false)
            _syncTask.value = SyncTaskProgress(running = false)
        }
        reloadLibrary()
        showToast("Synced ${downloaded.size} downloaded game${if (downloaded.size == 1) "" else "s"}")
    }

    fun download(game: Game) {
        downloadManager.enqueueGame(game)
        showToast("Queued ${game.title}")
    }

    fun toggleFavorite(game: Game) {
        val nowFavorite = !game.isFavorite
        gameDao.setFavorite(game.id, nowFavorite)
        reloadLibrary()
        // Mirror to RomM's Favorites collection (found by is_favorite), creating it if needed.
        val rommId = game.rommId ?: return
        scope.launch(Dispatchers.IO) {
            val api = connection.api?.takeIf { connection.isConnected } ?: return@launch
            runCatching {
                val favId = api.getCollections().firstOrNull { it.isFavorite }?.id
                    ?: if (nowFavorite) api.createCollection("Favorites", null, isFavorite = true).id else null
                favId?.let {
                    if (nowFavorite) api.addRomsToCollection(it, listOf(rommId))
                    else api.removeRomsFromCollection(it, listOf(rommId))
                }
            }.onFailure { showToast("Couldn't sync favorite: ${it.message}") }
        }
    }

    fun toggleHidden(game: Game) {
        setHidden(game, !game.isHidden)
    }

    /** Current server user's id, for distinguishing "my" notes from other users' public ones. */
    fun currentUserId(): Long? = (connection.state.value as? ConnectionState.Connected)?.user?.id

    /**
     * All notes visible for this game (the caller's own, plus other users' public ones), newest first.
     * Requires a live connection.
     *
     * Sourced from the ROM detail payload rather than `GET /roms/{id}/notes`, which 500s whenever the
     * ROM has any notes — see [dev.rommcart.core.api.RomMApi.getRomNotes].
     */
    suspend fun loadNotes(game: Game): Result<List<dev.rommcart.core.api.RomMNote>> {
        val rommId = game.rommId ?: return Result.failure(IllegalStateException("Game isn't synced from a server"))
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        return runCatching { withContext(Dispatchers.IO) { api.getRom(rommId).allUserNotes } }
    }

    /** Fresh server-side ROM detail (files with hashes, Hasheous match) for the Files tab. */
    suspend fun loadServerRom(game: Game): Result<dev.rommcart.core.api.RomMRom> {
        val rommId = game.rommId ?: return Result.failure(IllegalStateException("Game isn't synced from a server"))
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        return runCatching { withContext(Dispatchers.IO) { api.getRom(rommId) } }
    }

    /** Queues a single server file (by its RomM file id) for download — used by the Files tab. */
    fun downloadServerFile(game: Game, fileId: Long, fileName: String, sizeBytes: Long) {
        downloadManager.enqueueGameFile(game, fileId, fileName, sizeBytes, discIndex = null)
        showToast("Queued $fileName — ${game.title}")
    }

    /** Which of [serverFileNames] are already present in the game's roms folder on disk. */
    fun downloadedServerFiles(game: Game, serverFileNames: List<String>): Set<String> =
        downloadManager.downloadedServerFiles(game, serverFileNames)

    /** True when the game's manual is already downloaded to the Manuals folder. */
    fun manualOnDisk(game: Game): Boolean = downloadManager.manualOnDisk(game)

    /**
     * Fetches a media asset to the ephemeral display cache and returns its local path (for the Media
     * tab's transient rendering). Null when offline or on failure. Never persists past the session.
     */
    suspend fun fetchMediaTemp(pathOrUrl: String): String? {
        if (!connection.isConnected) return null
        return mediaStore.fetchToTemp(pathOrUrl)?.path
    }

    /**
     * Server-wide library stats across all platforms (counts + total ROM bytes), or null when
     * offline or on error. A network call — invoke from a coroutine, and cache the last good value.
     */
    suspend fun fetchServerStats(): dev.rommcart.core.api.RomMStats? {
        val api = connection.api?.takeIf { connection.isConnected } ?: return null
        return runCatching { api.getStats() }.getOrNull()
    }

    // -- Update check --------------------------------------------------------

    private val _updateStatus = MutableStateFlow<dev.rommcart.core.update.UpdateStatus>(dev.rommcart.core.update.UpdateStatus.Idle)
    /** State of the About tab's "Check for Updates" flow. */
    val updateStatus: StateFlow<dev.rommcart.core.update.UpdateStatus> = _updateStatus.asStateFlow()

    /**
     * Asks GitHub whether a newer release than [currentVersion] (the baked-in `BuildInfo.version`)
     * exists. No-ops while a check is already running.
     */
    fun checkForUpdates(currentVersion: String) {
        if (_updateStatus.value is dev.rommcart.core.update.UpdateStatus.Checking) return
        _updateStatus.value = dev.rommcart.core.update.UpdateStatus.Checking
        updateInstaller.reset()
        scope.launch {
            _updateStatus.value = updateChecker.check(currentVersion)
        }
    }

    // -- In-app update install -----------------------------------------------

    /** Progress of the download-verify-install flow behind the About tab's Install button. */
    val updateInstallState: StateFlow<dev.rommcart.core.update.UpdateInstallState> = updateInstaller.state

    private var updateDownloadJob: kotlinx.coroutines.Job? = null

    /** Downloads and verifies [asset]; the UI then offers "Restart & Install". */
    fun downloadUpdate(asset: dev.rommcart.core.update.UpdateAsset, version: String) {
        if (updateDownloadJob?.isActive == true) return
        updateDownloadJob = scope.launch(Dispatchers.IO) { updateInstaller.download(asset, version) }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
    }

    /**
     * Hands the verified installer to the OS and exits so it can replace this installation. The helper
     * waits for this process to disappear before touching anything, then relaunches us — so the
     * teardown here mirrors [factoryReset]: stop background work and release the DB and the
     * single-instance lock, or the relaunched app can't start.
     */
    fun applyUpdate(file: java.io.File) {
        scope.launch(Dispatchers.IO) {
            updateInstaller.stageInstall(file)
                .onFailure { showToast(it.message ?: "Couldn't start the update") }
                .onSuccess {
                    runCatching {
                        backgroundScheduler.stop()
                        database.close()
                        dev.rommcart.desktop.util.SingleInstance.release()
                    }
                    kotlin.system.exitProcess(0)
                }
        }
    }

    /**
     * Games released on today's calendar day, for the home widget (cached per day in the service). Wrapped
     * in a [Result] because it's a live call to Wikidata's public SPARQL endpoint, which can time out or
     * rate-limit — the widget shows a fallback link on failure.
     */
    suspend fun fetchGamingHistory(): Result<List<dev.rommcart.core.gaming.GamingHistoryEntry>> =
        runCatching { thisDayInGaming.fetch() }

    /** Opens an external URL (e.g. a YouTube watch link) in the system browser. */
    fun openUrl(url: String) {
        scope.launch(Dispatchers.IO) {
            runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
                .onFailure { showToast("Couldn't open link: ${it.message}") }
        }
    }

    /** Opens a local folder in the system file browser (creating it if it doesn't exist yet). */
    fun openFolder(path: String) {
        scope.launch(Dispatchers.IO) {
            val dir = java.io.File(path)
            runCatching {
                if (!dir.exists()) dir.mkdirs()
                java.awt.Desktop.getDesktop().open(dir)
            }.onFailure { showToast("Couldn't open folder: ${it.message}") }
        }
    }

    /** The folder a queued/finished download's file lands in — for the Downloads screen's reveal button. */
    fun downloadFolder(item: dev.rommcart.core.model.DownloadItem): String? {
        if (item.kind == dev.rommcart.core.model.DownloadKind.FIRMWARE) return settings.current.effectiveBiosDir
        val game = item.gameId?.let { gameDao.getById(it) } ?: return settings.current.effectiveRomsDir
        return downloadManager.gameDownloadDir(game).path
    }

    /** The folder a logged save/media activity's files live in — resolved by game title. */
    fun activityFolder(entry: dev.rommcart.core.activity.ActivityEntry): String? {
        val game = _library.value.allGames.firstOrNull { it.title == entry.title } ?: return null
        return when (entry.category) {
            dev.rommcart.core.activity.ActivityCategory.MEDIA -> mediaStore.libraryDirFor(game.platformSlug, game.title).path
            dev.rommcart.core.activity.ActivityCategory.SAVE -> saveSyncEngine.saveFolderFor(game)
        }
    }

    /** Resolves a Downloads-screen row's folder and opens it, toasting if the location can't be determined. */
    fun revealDownload(item: dev.rommcart.core.model.DownloadItem) =
        downloadFolder(item)?.let { openFolder(it) } ?: showToast("Couldn't locate that download")

    fun revealActivity(entry: dev.rommcart.core.activity.ActivityEntry) =
        activityFolder(entry)?.let { openFolder(it) } ?: showToast("Couldn't locate those files")

    /** True when this media file is already saved to the library for the game. */
    fun mediaSaved(game: Game, fileName: String): Boolean = mediaStore.isSaved(game.platformSlug, game.title, fileName)

    /** Local path of a saved media file, or null — lets the Media tab display downloaded media offline. */
    fun savedMediaPath(game: Game, fileName: String): String? = mediaStore.savedFile(game.platformSlug, game.title, fileName)?.path

    /** Paths of all media saved to the library for a game (for offline display). */
    fun savedMediaFiles(game: Game): List<String> = mediaStore.savedFiles(game.platformSlug, game.title).map { it.path }

    /**
     * Explicitly saves a media asset to the persistent media folder — the only disk write for media.
     * Returns true if it's now on disk (suspending so the UI can reflect the result immediately).
     */
    suspend fun saveMediaAsset(game: Game, pathOrUrl: String, fileName: String): Boolean {
        if (!connection.isConnected) { showToast("Not connected to the server"); return false }
        // Routed through the download manager so it's logged on the Downloads screen (with retry).
        val ok = runCatching { downloadManager.downloadMedia(game, pathOrUrl, fileName) }.getOrDefault(false)
        showToast(if (ok) "Saved $fileName" else "Couldn't save $fileName")
        return ok
    }

    /** Retries every failed download and every failed logged activity (Downloads screen "Retry"). */
    fun retryAllFailed() {
        downloadManager.retryFailed()
        activityLog.retryFailed()
    }

    /** Clears finished downloads and finished activity-log entries (Downloads screen "Clear"). */
    fun clearFinishedActivity() {
        downloadManager.clearCompletedAndFailed()
        activityLog.clearFinished()
    }

    /**
     * Creates a note on the server. Titles are unique per (rom, user) server-side, so reusing an
     * existing title fails rather than creating a duplicate.
     */
    suspend fun createNote(game: Game, title: String, content: String, isPublic: Boolean, tags: List<String> = emptyList()): Result<dev.rommcart.core.api.RomMNote> {
        val rommId = game.rommId ?: return Result.failure(IllegalStateException("Game isn't synced from a server"))
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        return runCatching {
            withContext(Dispatchers.IO) { api.createRomNote(rommId, dev.rommcart.core.api.RomNoteRequest(title, content, isPublic, tags)) }
        }
    }

    /** [tags] replaces the note's tags wholesale, so pass the full set the note should end up with. */
    suspend fun updateNote(game: Game, noteId: Long, title: String, content: String, isPublic: Boolean, tags: List<String>): Result<dev.rommcart.core.api.RomMNote> {
        val rommId = game.rommId ?: return Result.failure(IllegalStateException("Game isn't synced from a server"))
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        return runCatching {
            withContext(Dispatchers.IO) { api.updateRomNote(rommId, noteId, dev.rommcart.core.api.RomNoteRequest(title, content, isPublic, tags)) }
        }
    }

    suspend fun deleteNote(game: Game, noteId: Long): Result<Unit> {
        val rommId = game.rommId ?: return Result.failure(IllegalStateException("Game isn't synced from a server"))
        val api = connection.api ?: return Result.failure(IllegalStateException("Not connected"))
        return runCatching { withContext(Dispatchers.IO) { api.deleteRomNote(rommId, noteId) } }
    }

    /** Whether this game has a manual, for gating a "Manual" button in the UI. */
    fun hasManual(game: Game): Boolean = downloadManager.hasManual(game)

    /** Opens the game's manual, downloading it to the Manuals folder first if it isn't local yet. */
    fun openManual(game: Game) {
        scope.launch(Dispatchers.IO) { openManualAwait(game) }
    }

    /** Suspending variant: downloads (if needed) + opens the manual; returns true if it's now on disk. */
    suspend fun openManualAwait(game: Game): Boolean {
        downloadManager.fetchManual(game)
            .onSuccess { f ->
                runCatching { java.awt.Desktop.getDesktop().open(f) }
                    .onFailure { showToast("Couldn't open manual: ${it.message}") }
            }
            .onFailure { showToast("Couldn't download manual: ${it.message}") }
        return downloadManager.manualOnDisk(game)
    }

    fun setUserRating(game: Game, rating: Int) {
        gameDao.setUserRating(game.id, rating)
        reloadLibrary()
        val rommId = game.rommId
        scope.launch(Dispatchers.IO) {
            if (rommId != null && connection.isConnected) {
                runCatching {
                    connection.api?.updateRomProps(rommId, dev.rommcart.core.api.RomUserProps(rating = rating))
                }
            }
        }
    }

    fun setUserDifficulty(game: Game, difficulty: Int) {
        gameDao.setUserDifficulty(game.id, difficulty)
        reloadLibrary()
        val rommId = game.rommId
        scope.launch(Dispatchers.IO) {
            if (rommId != null && connection.isConnected) {
                runCatching {
                    connection.api?.updateRomProps(rommId, dev.rommcart.core.api.RomUserProps(difficulty = difficulty))
                }
            }
        }
    }

    fun setUserCompletion(game: Game, completion: Int) {
        gameDao.setCompletion(game.id, completion)
        reloadLibrary()
        val rommId = game.rommId
        scope.launch(Dispatchers.IO) {
            if (rommId != null && connection.isConnected) {
                runCatching {
                    connection.api?.updateRomProps(rommId, dev.rommcart.core.api.RomUserProps(completion = completion))
                }
            }
        }
    }

    /** Sets (or clears, with null) the play status enum and syncs it to the server. */
    fun setUserStatus(game: Game, status: String?) {
        gameDao.setStatus(game.id, status)
        reloadLibrary()
        val rommId = game.rommId
        scope.launch(Dispatchers.IO) {
            if (rommId != null && connection.isConnected) {
                runCatching { connection.api?.updateRomStatus(rommId, status) }
            }
        }
    }

    fun setNowPlaying(game: Game, value: Boolean) {
        gameDao.setNowPlaying(game.id, value)
        reloadLibrary()
        val rommId = game.rommId
        scope.launch(Dispatchers.IO) {
            if (rommId != null && connection.isConnected) {
                runCatching { connection.api?.updateRomProps(rommId, dev.rommcart.core.api.RomUserProps(nowPlaying = value)) }
            }
        }
    }

    fun setBacklogged(game: Game, value: Boolean) {
        gameDao.setBacklogged(game.id, value)
        reloadLibrary()
        val rommId = game.rommId
        scope.launch(Dispatchers.IO) {
            if (rommId != null && connection.isConnected) {
                runCatching { connection.api?.updateRomProps(rommId, dev.rommcart.core.api.RomUserProps(backlogged = value)) }
            }
        }
    }

    /** Sets hidden state and syncs it to the server. */
    fun setHidden(game: Game, hidden: Boolean) {
        gameDao.setHidden(game.id, hidden)
        reloadLibrary()
        val rommId = game.rommId
        scope.launch(Dispatchers.IO) {
            if (rommId != null && connection.isConnected) {
                runCatching { connection.api?.updateRomProps(rommId, dev.rommcart.core.api.RomUserProps(hidden = hidden)) }
            }
        }
    }

    /** Number of known local save + state records for a game, for the Save Data tab badge. */
    fun saveDataCount(game: Game): Int = saveSyncEngine.localRecordCount(game.id)

    /** Game-id sets for the library's "Has saves" / "Has save states" filters. */
    fun gamesWithSaves(): Set<Long> = saveSyncEngine.gameIdsWithSaves()
    fun gamesWithSaveStates(): Set<Long> = saveSyncEngine.gameIdsWithSaveStates()

    /** Applies collection-membership changes for [game]: adds to [toAdd], removes from [toRemove]. */
    fun updateGameCollections(game: Game, toAdd: List<Collection>, toRemove: List<Collection>) {
        if (toAdd.isEmpty() && toRemove.isEmpty()) return
        toAdd.forEach { collectionDao.addGame(it.id, game.id) }
        toRemove.forEach { collectionDao.removeGame(it.id, game.id) }
        reloadLibrary()
        // Rebuild the mosaic covers of the collections whose membership just changed.
        val affected = (toAdd + toRemove).map { it.id }.distinct()
        scope.launch(Dispatchers.IO) {
            if (affected.map { collectionCovers.regenerate(it) }.any { it }) reloadLibrary()
        }
        val rommId = game.rommId
        if (rommId != null) {
            scope.launch(Dispatchers.IO) {
                val api = connection.api?.takeIf { connection.isConnected } ?: return@launch
                toAdd.filter { it.rommId != null }.forEach { col ->
                    runCatching { api.addRomsToCollection(col.rommId!!, listOf(rommId)) }
                        .onFailure { showToast("Couldn't add to ${col.name}: ${it.message}") }
                }
                toRemove.filter { it.rommId != null }.forEach { col ->
                    runCatching { api.removeRomsFromCollection(col.rommId!!, listOf(rommId)) }
                        .onFailure { showToast("Couldn't remove from ${col.name}: ${it.message}") }
                }
            }
        }
        val added = toAdd.size
        val removed = toRemove.size
        showToast(
            when {
                added > 0 && removed > 0 -> "Added to $added, removed from $removed"
                added > 0 -> "Added to $added collection${if (added == 1) "" else "s"}"
                else -> "Removed from $removed collection${if (removed == 1) "" else "s"}"
            },
        )
    }

    /** Makes [file] the active file to play, without launching (used by the download picker). */
    fun setActiveFile(game: Game, file: dev.rommcart.core.model.GameFile) {
        val path = file.localPath?.takeIf { java.io.File(it).exists() } ?: return
        gameDao.setLocalPath(game.id, path, java.io.File(path).length())
        reloadLibrary()
    }

    fun launch(game: Game, chosenDiscPath: String? = null) {
        scope.launch {
            try {
                // Pre-launch: pull the latest save + state from the server, when auto-sync-on-start is on.
                if (settings.current.autoSyncOnGameStart && connection.isConnected) {
                    _saveSyncProgress.value = SaveSyncProgress(running = true, message = "Syncing saves — ${game.title}")
                    saveSyncEngine.syncBeforeLaunch(game)
                }
                // Booting: show the same dock popup while the emulator process spins up.
                _saveSyncProgress.value = SaveSyncProgress(running = true, message = "Launching ${game.title}", launching = true)
                val result = withContext(Dispatchers.IO) { gameLauncher.launch(game, chosenDiscPath) }
                when (result) {
                    is LaunchResult.Started -> {
                        playSessionTracker.track(result.game, result.process)
                        // Watch the emulator's save/state dirs during the session so changes are picked up.
                        if (settings.current.saveWatcherEnabled) {
                            runCatching { saveWatcher.start(result.game, saveSyncEngine.watchDirsFor(result.game)) }
                        }
                    }
                    is LaunchResult.NeedsDiscChoice, is LaunchResult.NeedsEmulator -> _launchResult.value = result
                    is LaunchResult.Error -> showToast(result.message)
                }
            } finally {
                _saveSyncProgress.value = SaveSyncProgress(running = false)
            }
        }
    }

    fun dismissLaunchResult() { _launchResult.value = null }

    // -- Multi-file games (base + translation/hack/… variants) ----------------

    /** All downloadable files for a game, or empty if it isn't a multi-file ROM. */
    fun gameFiles(game: Game): List<dev.rommcart.core.model.GameFile> = downloadManager.filesFor(game)

    /** True when the game has alternate playable versions worth showing a picker for. */
    fun hasVariants(game: Game): Boolean = downloadManager.hasVariants(game)

    /** Downloads one specific file (base or variant); it becomes the active file to play when done. */
    fun downloadFile(game: Game, file: dev.rommcart.core.model.GameFile) {
        downloadManager.enqueueGameFile(game, file.rommFileId, file.fileName, file.fileSizeBytes, discIndex = null)
        showToast("Queued ${file.variantLabel} — ${game.title}")
    }

    /** Makes [file] the active file and launches it (used by the Play button after a dropdown pick). */
    fun launchFile(game: Game, file: dev.rommcart.core.model.GameFile) {
        val path = file.localPath?.takeIf { java.io.File(it).exists() } ?: return
        gameDao.setLocalPath(game.id, path, java.io.File(path).length())
        reloadLibrary()
        gameById(game.id)?.let { launch(it) }
    }

    fun pinCollection(collection: Collection, pinned: Boolean) {
        collectionDao.setPinned(collection.id, pinned, collection.pinOrder)
        reloadLibrary()
    }

    fun toggleCollectionHidden(collection: Collection) {
        collectionDao.setHidden(collection.id, !collection.isHidden)
        reloadLibrary()
    }

    /** Enqueues every game in the collection that isn't already downloaded. */
    fun downloadCollection(collection: Collection) {
        val games = collection.gameIds.mapNotNull { gameDao.getById(it) }.filterNot { it.isDownloaded }
        games.forEach { downloadManager.enqueueGame(it) }
        showToast(if (games.isEmpty()) "All games already downloaded" else "Queued ${games.size} game${if (games.size == 1) "" else "s"}")
    }

    /** Enqueues the given firmware/BIOS files; they all land in the configured BIOS directory. */
    fun downloadFirmware(firmware: List<dev.rommcart.core.model.Firmware>, platformSlug: String) {
        firmware.forEach { downloadManager.enqueueFirmware(it, platformSlug) }
        if (firmware.isNotEmpty()) showToast("Queued ${firmware.size} file${if (firmware.size == 1) "" else "s"}")
    }

    /** Enqueues every game on the platform that isn't already downloaded. */
    fun downloadPlatform(platformId: Long) {
        val games = gameDao.getByPlatform(platformId).filterNot { it.isDownloaded }
        games.forEach { downloadManager.enqueueGame(it) }
        showToast(if (games.isEmpty()) "All games already downloaded" else "Queued ${games.size} game${if (games.size == 1) "" else "s"}")
    }

    // -- Selective sync ------------------------------------------------------

    /** Fetches platform + collection metadata for the selection picker. */
    suspend fun fetchServerCatalog(): Result<dev.rommcart.core.sync.ServerCatalog> {
        val result = librarySync.fetchServerCatalog()
        result.onSuccess { reloadLibrary() }
        return result
    }

    /**
     * Removes a desynced platform's games. When "show all collection games" is on, games that belong
     * to a server-backed collection are kept so the collection still shows them; otherwise every game
     * on the platform is removed. Downloaded files on disk are left untouched either way.
     */
    private fun purgePlatformGames(platformId: Long) {
        if (settings.current.showAllCollectionGames) {
            gameDao.deleteByPlatformKeepingCollectionMembers(platformId)
        } else {
            gameDao.deleteByPlatform(platformId)
        }
    }

    fun setPlatformSyncEnabled(platformId: Long, enabled: Boolean) {
        val slug = platformById(platformId)?.slug
        platformDao.setSyncEnabled(platformId, enabled)
        // Disabling a platform removes its synced games so it stops appearing in
        // the library. Downloaded files on disk are left untouched; its cached media is scrubbed on close.
        if (!enabled) purgePlatformGames(platformId)
        slug?.let { if (enabled) platformMediaToScrub.remove(it) else platformMediaToScrub.add(it) }
        reloadLibrary()
    }

    fun setAllPlatformsSyncEnabled(enabled: Boolean) {
        platformDao.getAll().forEach {
            platformDao.setSyncEnabled(it.id, enabled)
            if (!enabled) purgePlatformGames(it.id)
            if (enabled) platformMediaToScrub.remove(it.slug) else platformMediaToScrub.add(it.slug)
        }
        reloadLibrary()
    }

    /** Applies a specific per-platform sync selection (id -> enabled) in one pass, reloading once. */
    fun setPlatformsSyncSelection(selection: Map<Long, Boolean>) {
        var changed = false
        platformDao.getAll().forEach { platform ->
            val target = selection[platform.id] ?: return@forEach
            if (platform.syncEnabled == target) return@forEach
            platformDao.setSyncEnabled(platform.id, target)
            if (!target) purgePlatformGames(platform.id)
            if (target) platformMediaToScrub.remove(platform.slug) else platformMediaToScrub.add(platform.slug)
            changed = true
        }
        if (changed) reloadLibrary()
    }

    /**
     * Toggles whether followed collections show every member game regardless of platform sync status.
     * Turning it on pulls the now-included games in via a collections sync; turning it off prunes the
     * non-synced, non-downloaded games back out and reloads the library.
     */
    fun setShowAllCollectionGames(enabled: Boolean) {
        settings.update { it.copy(showAllCollectionGames = enabled) }
        if (enabled) {
            syncCollections()
        } else {
            gameDao.deleteUnsyncedUndownloadedGames()
            reloadLibrary()
        }
    }

    fun toggleFollowedCollection(rommId: Long) {
        settings.update {
            val set = it.followedCollectionRommIds.toMutableSet()
            if (!set.add(rommId)) set.remove(rommId)
            it.copy(followedCollectionRommIds = set.toList())
        }
    }

    /** Follows or unfollows the given collections in one settings update (for Select All / Select None). */
    fun setCollectionsFollowed(rommIds: List<Long>, followed: Boolean) {
        settings.update {
            val set = it.followedCollectionRommIds.toMutableSet()
            if (followed) set.addAll(rommIds) else set.removeAll(rommIds.toSet())
            it.copy(followedCollectionRommIds = set.toList())
        }
    }

    fun isCollectionFollowed(rommId: Long): Boolean =
        rommId in settings.current.followedCollectionRommIds

    /** Marks the initial selective-sync selection as made. */
    fun markSyncSelectionMade() {
        settings.update { it.copy(syncSelectionMade = true) }
    }

    /**
     * Scans for installed emulators and returns every emulator known afterwards. Suspends — unlike
     * [detectEmulators] — so the first-run wizard can drive its own scanning/results UI instead of
     * relying on a toast.
     */
    suspend fun scanEmulators(): List<Emulator> = withContext(Dispatchers.IO) {
        val emulators = emulatorDetector.detectAndStore()
        reloadLibrary()
        emulators
    }

    fun detectEmulators() {
        scope.launch {
            scanEmulators()
            showToast("Emulator scan complete")
        }
    }

    fun addEmulatorManually(emulator: Emulator) {
        emulatorDao.upsert(emulator)
        reloadLibrary()
    }

    /** Persists edits to an existing emulator (executable, kind, cores/saves/states/system dirs). */
    fun updateEmulator(emulator: Emulator) {
        emulatorDao.upsert(emulator)
        reloadLibrary()
    }

    fun removeEmulator(id: String) {
        emulatorConfigDao.clearForEmulator(id)
        emulatorDao.delete(id)
        reloadLibrary()
    }

    fun reorderEmulators(orderedIds: List<String>) {
        emulatorDao.reorder(orderedIds)
        reloadLibrary()
    }

    fun setPlatformEmulator(platformId: Long, emulatorId: String, coreId: String?, customArgs: String? = null) {
        // Preserve any existing custom args unless the caller explicitly supplies new ones.
        val args = customArgs ?: emulatorConfigDao.getForPlatform(platformId)?.customArgs
        emulatorConfigDao.setForPlatform(platformId, emulatorId, coreId, args?.takeIf { it.isNotBlank() })
        reloadLibrary()
    }

    fun clearPlatformEmulator(platformId: Long) {
        emulatorConfigDao.clearForPlatform(platformId)
        reloadLibrary()
    }

    /**
     * Persists the per-platform directory/behaviour overrides in one shot (a single library reload):
     * ROM/saves/states dir overrides, preferred file extension, and the custom launch args on the
     * platform's existing emulator assignment (args are ignored when the platform is unassigned).
     * Blank strings are stored as null (i.e. "fall back to the default").
     */
    fun setPlatformOverrides(
        platformId: Long,
        romPath: String?,
        savesPath: String?,
        statesPath: String?,
        preferredExtension: String?,
        customArgs: String?,
    ) {
        platformDao.setCustomRomPath(platformId, romPath?.takeIf { it.isNotBlank() })
        platformDao.setCustomSavesPath(platformId, savesPath?.takeIf { it.isNotBlank() })
        platformDao.setCustomStatesPath(platformId, statesPath?.takeIf { it.isNotBlank() })
        platformDao.setPreferredExtension(platformId, preferredExtension?.takeIf { it.isNotBlank() })
        emulatorConfigDao.getForPlatform(platformId)?.let { cfg ->
            emulatorConfigDao.setForPlatform(platformId, cfg.emulatorId, cfg.coreId, customArgs?.takeIf { it.isNotBlank() })
        }
        reloadLibrary()
    }

    fun platformConfig(platformId: Long): dev.rommcart.core.model.EmulatorConfig? =
        emulatorConfigDao.getForPlatform(platformId)

    fun installedCores(emulatorId: String): List<String> = gameLauncher.listInstalledCores(emulatorId)

    // -- Per-game overrides (Game Detail > Settings) -------------------------

    /** The game's explicit emulator/core assignment, or null when it inherits the platform's. */
    fun gameConfig(gameId: Long): dev.rommcart.core.model.EmulatorConfig? =
        emulatorConfigDao.getForGame(gameId)

    /** Assigns an emulator (+ optional core) to a single game, overriding the platform default. */
    fun setGameEmulator(gameId: Long, platformId: Long, emulatorId: String, coreId: String?) {
        // Preserve any existing per-game custom args.
        val args = emulatorConfigDao.getForGame(gameId)?.customArgs
        emulatorConfigDao.setForGame(gameId, platformId, emulatorId, coreId, args?.takeIf { it.isNotBlank() })
        reloadLibrary()
    }

    /** Clears the game's emulator override so it inherits the platform assignment again. */
    fun clearGameEmulator(gameId: Long) {
        emulatorConfigDao.clearForGame(gameId)
        reloadLibrary()
    }

    /** Sets (blank = clear) the game-specific save dir override. */
    fun setGameSavesPath(gameId: Long, path: String?) {
        gameDao.setCustomSavesPath(gameId, path?.takeIf { it.isNotBlank() })
        reloadLibrary()
    }

    /** Clears all per-game overrides (emulator/core + save dir) so the game inherits the platform again. */
    fun resetGameToPlatformDefaults(gameId: Long) {
        emulatorConfigDao.clearForGame(gameId)
        gameDao.setCustomSavesPath(gameId, null)
        reloadLibrary()
    }

    // Deep-link: one-shot signal that a platform's detail view should open on its Settings tab (used by
    // the "Open Platform Settings" link on a game's Settings tab).
    private var pendingPlatformSettingsId: Long? = null

    fun openPlatformSettings(platformId: Long) {
        pendingPlatformSettingsId = platformId
        navigate(Screen.PlatformLibrary(platformId))
    }

    /** True (once) if the given platform was navigated to via [openPlatformSettings]; clears the signal. */
    fun takePlatformSettingsRequest(platformId: Long): Boolean {
        if (pendingPlatformSettingsId == platformId) {
            pendingPlatformSettingsId = null
            return true
        }
        return false
    }

    fun resolveConflict(record: dev.rommcart.core.model.SaveSyncRecord, keepLocal: Boolean) {
        scope.launch { saveSyncEngine.resolveConflict(record, keepLocal) }
    }

    /** Both sides of a save conflict, so the resolution UI can describe what the user is choosing between. */
    suspend fun saveConflictDetail(record: dev.rommcart.core.model.SaveSyncRecord) =
        saveSyncEngine.conflictDetail(record)

    // -- Storage -------------------------------------------------------------

    fun storageDir(kind: StorageDir): String = storageManager.currentDir(kind)

    fun storageHasContents(kind: StorageDir): Boolean = storageManager.hasContents(kind)

    fun changeStorageDirectory(kind: StorageDir, newPath: String, moveContents: Boolean) {
        scope.launch {
            storageManager.changeDirectory(kind, newPath, moveContents)
                .onSuccess {
                    reloadLibrary()
                    showToast(if (moveContents) "Moved to new location" else "Location updated")
                }
                .onFailure { showToast("Couldn't change location: ${it.message}") }
        }
    }

    /**
     * Factory reset: wipes all local state (SQLite DB, settings, cached images — and, when
     * [includeLibrary], the downloaded ROM and BIOS folders) and exits. The next launch starts fresh at
     * the First-Run wizard. Resolves library paths before wiping, stops background work, and closes the
     * DB so its file lock releases before the data dir is deleted.
     */
    fun factoryReset(includeLibrary: Boolean) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val roms = java.io.File(settings.current.effectiveRomsDir)
                val bios = java.io.File(settings.current.effectiveBiosDir)
                val image = java.io.File(settings.current.effectiveImageCacheDir)
                backgroundScheduler.stop()
                database.close()
                buildList {
                    add(dev.rommcart.core.util.AppPaths.dataDir)
                    add(dev.rommcart.core.util.AppPaths.cacheDir)
                    add(image)
                    if (includeLibrary) { add(roms); add(bios) }
                }.forEach { runCatching { it.deleteRecursively() } }
            }
            kotlin.system.exitProcess(0)
        }
    }

    fun setConcurrentDownloads(count: Int) {
        settings.update { it.copy(maxConcurrentDownloads = count.coerceIn(1, 8)) }
    }

    /**
     * Scans the RomMCart ROM/BIOS directories for files already on disk and marks the matching library
     * games/firmware as installed — for a fresh install or after a desync, where the files exist but
     * weren't recorded. Never downloads or deletes anything.
     */
    fun scanRomDirectories() {
        scope.launch(Dispatchers.IO) {
            val result = downloadManager.scanInstalledFromDisk()
            reloadLibrary()
            val msg = if (result.gamesMatched == 0 && result.firmwareMatched == 0) {
                "No unlinked games or BIOS files found on disk"
            } else {
                val games = "${result.gamesMatched} game" + (if (result.gamesMatched == 1) "" else "s")
                val bios = if (result.firmwareMatched > 0) {
                    " and ${result.firmwareMatched} BIOS file" + (if (result.firmwareMatched == 1) "" else "s")
                } else {
                    ""
                }
                "Matched $games$bios"
            }
            showToast(msg)
        }
    }

    fun completeFirstRun() {
        settings.update { it.copy(firstRunComplete = true) }
        goTop(Screen.Home)
        boot()
    }

    fun showToast(msg: String) {
        _toast.value = msg
        scope.launch {
            kotlinx.coroutines.delay(2500)
            if (_toast.value == msg) _toast.value = null
        }
    }
}
