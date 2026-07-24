# Core Services

The engines in `:core` that do the real work. All are registered in [`coreModule`](../core/src/main/kotlin/dev/rommcart/core/di/CoreModule.kt) as singletons, take the shared app `CoroutineScope` where they own ongoing work, and are surfaced to the UI through [`AppState`](../desktop/src/main/kotlin/dev/rommcart/desktop/app/AppState.kt). They are ports of Argosy Launcher's Android services with platform APIs swapped out (see [architecture.md](architecture.md)).

## Library sync

[`LibrarySync`](../core/src/main/kotlin/dev/rommcart/core/sync/LibrarySync.kt)

Pulls the catalog from RomM and upserts it into SQLite so the UI can render offline-first. Covers:

- Paginated ROM sync, platforms, and collections (user / smart / virtual / favorites).
- Locally-derived virtual collections and favorites.
- Firmware discovery per platform.
- Multi-disc consolidation (grouping disc files under one game).

Emits `SyncProgress` (platform counts + per-platform game counts) which the `ProgressDock` renders. The upserts are idempotent — re-syncing never duplicates rows (covered by `DatabaseTest`).

## Background scheduler

[`BackgroundScheduler`](../core/src/main/kotlin/dev/rommcart/core/sync/BackgroundScheduler.kt)

The WorkManager replacement: an in-app periodic loop on the app scope that runs save sync and connection health checks on fixed intervals while the app is alive. Because the app keeps running in the system tray after the window closes, these keep working in the background.

## Downloads

[`DownloadManager`](../core/src/main/kotlin/dev/rommcart/core/download/DownloadManager.kt)

A persistent, coroutine-based download queue (not WorkManager):

- **N concurrent workers** pulling from a DB-backed queue (survives restarts).
- **Resumable** transfers via HTTP Range / 206.
- **Storage gating** — pauses to `WAITING_FOR_STORAGE` when a target root is full.
- **Post-download processing:** archive extraction then multi-disc `.m3u` assembly.

Download items move through `DownloadStatus` (`QUEUED → DOWNLOADING → EXTRACTING → COMPLETED`, plus `FAILED`, `PAUSED`, `WAITING_FOR_STORAGE`) and `DownloadKind` (`ROM`, `ROM_FILE`, `DISC`, `FIRMWARE`).

- [`Extractor`](../core/src/main/kotlin/dev/rommcart/core/download/Extractor.kt) — zip/7z/tar/xz/zstd via commons-compress + xz + zstd-jni. Some platforms (arcade, etc.) consume `.zip` directly, so those pass through untouched.
- [`M3uManager`](../core/src/main/kotlin/dev/rommcart/core/download/M3uManager.kt) — writes a local `.m3u` playlist once all discs of a multi-disc game are present, so emulators see a single launchable entry.

## Emulator launching

The launch path spans four files:

- [`EmulatorRegistry`](../core/src/main/kotlin/dev/rommcart/core/emulator/EmulatorRegistry.kt) — static knowledge of known emulators (RetroArch, Dolphin, PCSX2, DuckStation, PPSSPP, RPCS3, Ryujinx, melonDS, mGBA, Flycast, Cemu, xemu, ares, …) and platform→core mappings.
- [`EmulatorDetector`](../core/src/main/kotlin/dev/rommcart/core/emulator/EmulatorDetector.kt) — scans the machine (Program Files / LocalAppData / portable roots / PATH on Windows; PATH + conventional locations on macOS/Linux) and records what it finds in the `emulators` table. Triggered by Settings → Emulators → Rescan.
- [`GameLauncher`](../core/src/main/kotlin/dev/rommcart/core/emulator/GameLauncher.kt) — resolves the assigned emulator/core for a game (per-game override → per-platform assignment), builds the command line, and launches via `ProcessBuilder`. Returns a `LaunchResult` (launched, needs-disc-pick, no-emulator, …). A disc picker appears for multi-disc games lacking an `.m3u`.
- [`PlaySessionTracker`](../core/src/main/kotlin/dev/rommcart/core/emulator/PlaySessionTracker.kt) — watches the launched process; on exit records a `PlaySession`, updates play stats, and (on RomM ≥ 4.9) batches sessions to the server. It fires **start/end hooks** that save-sync subscribes to for pre-launch / post-session sync.

Per-platform and per-game assignments live in the `emulators` / `emulator_configs` tables and are edited on the Settings and Game-detail screens.

## Save sync

[`SaveSyncEngine`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveSyncEngine.kt)

Bidirectional reconciliation of save files and save states with RomM. Two paths, chosen by [capabilities](data-and-api.md#server-version-gating):

- **Negotiate API (RomM ≥ 4.9):** the server participates in change detection and is trusted for hashes.
- **Legacy hash path (< 4.9):** the client hashes local saves ([`ContentHash`](../core/src/main/kotlin/dev/rommcart/core/savesync/ContentHash.kt)) and reconciles against server metadata itself.

Records carry a `SaveSyncStatus` (`SYNCED`, `LOCAL_NEWER`, `SERVER_NEWER`, `CONFLICT`, `UNKNOWN`); `CONFLICT`s are surfaced to the UI for the user to resolve (Keep Local / Keep Server) on the Save Sync screen and via the persistent conflict card in the progress dock.

Supporting pieces:

- [`SaveHandlers`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveHandlers.kt)
  + [`StandaloneSaveConventions`](../core/src/main/kotlin/dev/rommcart/core/savesync/StandaloneSaveConventions.kt)
  + [`DuckStationCatalog`](../core/src/main/kotlin/dev/rommcart/core/savesync/DuckStationCatalog.kt) — pluggable per-emulator discovery of where saves/states live on disk (a
  cross-platform seam).
- [`SaveWatcher`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveWatcher.kt) — `java.nio.WatchService` folder watching during an active session (replacing Android's `FileObserver`), so post-session sync uploads the latest.

**Timing:** `PlaySessionTracker`'s hooks drive a sync *before* launch (pull latest) and *after* the session ends (push local changes) automatically; the "Save Sync" action runs a bulk reconciliation on demand.

## Achievements

[`AchievementService`](../core/src/main/kotlin/dev/rommcart/core/achievement/AchievementService.kt)

**Display-only** RetroAchievements. Definitions come from RomM's ROM metadata (`ra_metadata`) and earned state from the user's `ra_progression`; badge images are cached locally by `ImageCache`. RomMCart does not itself talk to RetroAchievements or unlock achievements — it mirrors what RomM knows, shown on the game-detail Achievements tab.

## Media & image caching

- [`ImageCache`](../core/src/main/kotlin/dev/rommcart/core/cache/ImageCache.kt)   downloads and caches covers, backgrounds, platform logos, and RA badges, organized per-platform/per-game, and records the local path in the DB so the UI renders offline. Covers/backgrounds are downscaled and re-encoded to WebP on download (via the desktop `ImageReencoder`) to bound file sizes. Exposes `convertProgress` for the "Optimizing images…" dock row.
- [`MediaStore`](../core/src/main/kotlin/dev/rommcart/core/cache/MediaStore.kt) fetches screenshots / video thumbnails / manuals for the Media tab, distinguishing transient temp copies (wiped on launch and JVM shutdown) from copies the user explicitly keeps in their library.

## Storage management

[`StorageManager`](../core/src/main/kotlin/dev/rommcart/core/storage/StorageManager.kt)

Manages the three user-relocatable roots (`StorageDir`: `ROMS`, `BIOS`, `IMAGES`). Moving a root physically relocates the files and rewrites the stored absolute paths in the DB via `Database.remapPathPrefix` (an exact-prefix update, table/column are caller-controlled constants — never user input).

## Preferences & activity

- [`SettingsStore`](../core/src/main/kotlin/dev/rommcart/core/prefs/Settings.kt) persists `AppSettings` (~65 fields: theme, highlight color, focus-chrome tuning, box-art size/crop, gamepad hint-bar mode, storage paths, sync options, …) to a file (the DataStore replacement). `AppState.settingsFlow` exposes it; the whole UI reacts to changes live.
- [`ActivityLog`](../core/src/main/kotlin/dev/rommcart/core/activity/ActivityLog.kt) records high-level operations (`ActivityCategory.MEDIA` / `SAVE`) shown on the Downloads screen.