# Core Services

The engines in `:core` that do the real work. All are registered in [`coreModule`](../core/src/main/kotlin/dev/rommcart/core/di/CoreModule.kt) as singletons, take the shared app `CoroutineScope` where they own ongoing work, and are surfaced to the UI through [`AppState`](../desktop/src/main/kotlin/dev/rommcart/desktop/app/AppState.kt). They are ports of Argosy Launcher's Android services with platform APIs swapped out (see [architecture.md](architecture.md)).

## Library sync

[`LibrarySync`](../core/src/main/kotlin/dev/rommcart/core/sync/LibrarySync.kt)

Pulls the catalog from RomM and upserts it into SQLite so the UI can render offline-first. Covers:

- Paginated ROM sync, platforms, and collections (user / smart / virtual / favorites).
- Locally-derived virtual collections and favorites.
- Firmware discovery per platform (verification and placement into the emulator's system directory are covered in [emulator-paths.md](emulator-paths.md)).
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
- [`EmulatorDetector`](../core/src/main/kotlin/dev/rommcart/core/emulator/EmulatorDetector.kt) — scans the machine (Program Files / LocalAppData / portable roots / PATH on Windows; PATH + conventional locations on macOS/Linux) and records what it finds in the `emulators` table. Triggered by Settings → Emulators → Rescan, and on every boot. Directory columns are refreshed only where `Emulator.dirsUserEdited` is unset, so a manual correction is never silently overwritten.
- [`RetroArchConfig`](../core/src/main/kotlin/dev/rommcart/core/emulator/RetroArchConfig.kt) / [`RetroArchCoreFolders`](../core/src/main/kotlin/dev/rommcart/core/emulator/RetroArchCoreFolders.kt) — where a RetroArch install keeps saves, states and BIOS, read from the user's real `retroarch.cfg` through a precedence ladder. **[emulator-paths.md](emulator-paths.md) is required reading before changing any of it.**
- [`GameLauncher`](../core/src/main/kotlin/dev/rommcart/core/emulator/GameLauncher.kt) — resolves the assigned emulator/core for a game (per-game override → per-platform assignment), builds the command line, and launches via `ProcessBuilder`. Returns a `LaunchResult` (launched, needs-disc-pick, no-emulator, …). A disc picker appears for multi-disc games lacking an `.m3u`.
- [`PlaySessionTracker`](../core/src/main/kotlin/dev/rommcart/core/emulator/PlaySessionTracker.kt) — watches the launched process; on exit records a `PlaySession`, updates play stats, and (on RomM ≥ 4.9) batches sessions to the server. It fires **start/end hooks** that save-sync subscribes to for pre-launch / post-session sync.

Per-platform and per-game assignments live in the `emulators` / `emulator_configs` tables and are edited on the Settings and Game-detail screens.

## Save sync

[`SaveSyncEngine`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveSyncEngine.kt)

Bidirectional reconciliation of save files and save states with RomM. Two paths, chosen by [capabilities](data-and-api.md#server-version-gating):

- **Negotiate API (RomM ≥ 4.9):** the server participates in change detection and is trusted for hashes.
- **Legacy hash path (< 4.9):** the client hashes local saves ([`ContentHash`](../core/src/main/kotlin/dev/rommcart/core/savesync/ContentHash.kt)) and reconciles against server metadata itself.

Records carry a `SaveSyncStatus` (`SYNCED`, `CONFLICT`, `UNKNOWN` — `LOCAL_NEWER`/`SERVER_NEWER` are declared but never written or read); `CONFLICT`s are surfaced to the UI for the user to resolve (Keep Local / Keep Server) on the Save Sync screen and via the persistent conflict card in the progress dock. The conflict flow is seeded from the DB at construction, so conflicts recorded in an earlier run show up on a cold start.

### The upload guard — read this before touching any upload path

RomM's `POST /api/saves` refuses an `overwrite=false` upload with **409** when the calling device isn't current on the newest save in the slot. That refusal is the *only* cross-device protection at upload time; `overwrite=true` disables it, and disables the server's content dedupe along with it.

**Automatic uploads must never send `overwrite=true`.** It is reserved for explicit, already-confirmed user intent — resolving a conflict as Keep Local, or a manual upload the user confirmed past a divergence warning — which `uploadSave` takes as its `force` parameter.

A 409 is ambiguous on its face: it fires both when our sync bookkeeping is merely stale *and* when another device pushed progress we have never seen. A missing device-sync row proves nothing on its own. The safe discriminator is **head-ownership** — the slot's newest save is demonstrably ours, by the server's own `device_syncs[].is_current`, by row identity (`serverSaveId == head.id`), or by content matching our baseline (`lastUploadedHash`).

That decision lives in [`SaveUploadPolicy`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveUploadPolicy.kt) — a pure, fully-tested function over value types; the engine only performs the IO around it. Its invariant is that `Upload(overwrite = true)` is never returned unless head-ownership holds. Put new reconciliation logic there rather than inlining decisions into the engine.

Two details that bite:

- **Slot matching is strict.** The server's guard and its dedupe both query `Save.slot == slot`, and SQL never matches a NULL slot against a named one — so null-slot archival saves are invisible to the guard. `slotViewOf` mirrors that exactly; folding them in would invent conflicts. The *download* selection deliberately keeps the looser `(slot ?: "autosave")` folding, since pulling an archival save is still legitimate.
- **`GET /api/saves` populates `device_syncs` only when passed a `device_id`** (and the token holds `devices.read`). That's what makes the guard predictable instead of something discovered by being rejected. `fetchServerSaves` falls back to a device-less fetch on 403/404 and loses only the preflight.

### Concurrency and record lifetime

- **One lock per game.** Every public entry point takes it; internal helpers use an unlocked `*Internal` form, because `Mutex` is not reentrant. This keeps the background scheduler, `SaveWatcher`, and user-initiated syncs from interleaving on the same game. It serializes *this process only* — it does not close the cross-device race (RomM's API has no compare-and-swap) and does not cover two launcher instances on one SQLite file.
- **Missing files tombstone; they don't vanish.** A record whose local file disappears keeps its row with `localPath = null` when it has sync history, because `lastUploadedHash` is the only baseline three-way resolution has — deleting it makes the next sync read the file as "changed, no baseline". Anything that means *files on this device* must therefore filter `localPath != null`: `snapshot`, `localRecordCount`, the negotiate inventory, and the `gameIdsWith` / `getConflicts` queries all do.

Supporting pieces:

- [`SaveUploadPolicy`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveUploadPolicy.kt) — the pure upload/download/conflict decision described above, plus the tombstone rule. Covered by `SaveUploadPolicyTest`.
- [`SaveHandlers`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveHandlers.kt)
  + [`StandaloneSaveConventions`](../core/src/main/kotlin/dev/rommcart/core/savesync/StandaloneSaveConventions.kt)
  + [`DuckStationCatalog`](../core/src/main/kotlin/dev/rommcart/core/savesync/DuckStationCatalog.kt) — pluggable per-emulator discovery of where saves/states live on disk (a
  cross-platform seam). The RetroArch handler resolves a root from the emulator's config and the per-game
  leaf at call time, because `savefiles_in_content_dir` and the content sort stage make the answer a
  function of *which ROM is running* — see [emulator-paths.md](emulator-paths.md).
- [`SaveWatcher`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveWatcher.kt) — `java.nio.WatchService` folder watching during an active session (replacing Android's `FileObserver`), so post-session sync uploads the latest.

**Timing:** `PlaySessionTracker`'s hooks drive a sync *before* launch (pull latest) and *after* the session ends (push local changes) automatically; the "Save Sync" action runs a bulk reconciliation on demand.

## Achievements

[`AchievementService`](../core/src/main/kotlin/dev/rommcart/core/achievement/AchievementService.kt)

**Display-only** RetroAchievements. Definitions come from RomM's ROM metadata (`ra_metadata`) and earned state from the user's `ra_progression`; badge images are cached locally by `ImageCache`. RomMCart does not itself talk to RetroAchievements or unlock achievements — it mirrors what RomM knows, shown on the game-detail Achievements tab.

## Media & image caching

- [`ImageCache`](../core/src/main/kotlin/dev/rommcart/core/cache/ImageCache.kt)   downloads and caches covers, backgrounds, title screens, screenshots, platform logos, and RA badges, organized per-platform/per-game, and records the local path in the DB so the UI renders offline. Covers/backgrounds are downscaled and re-encoded to WebP on download (via the desktop `ImageReencoder`) to bound file sizes. Exposes `convertProgress` for the "Optimizing images…" dock row. Title screens and screenshots are the exception to the "cache everything after a sync" rule: they exist only for the Home screen's Continue Playing rail, so `AppState` queues them per-game for the ≤20 games that rail shows rather than `refreshMissing()` pulling a second image for the whole library.
- [`MediaStore`](../core/src/main/kotlin/dev/rommcart/core/cache/MediaStore.kt) fetches screenshots / video thumbnails / manuals for the Media tab, distinguishing transient temp copies (wiped on launch and JVM shutdown) from copies the user explicitly keeps in their library.

## Storage management

[`StorageManager`](../core/src/main/kotlin/dev/rommcart/core/storage/StorageManager.kt)

Manages the three user-relocatable roots (`StorageDir`: `ROMS`, `BIOS`, `IMAGES`). Moving a root physically relocates the files and rewrites the stored absolute paths in the DB via `Database.remapPathPrefix` (an exact-prefix update, table/column are caller-controlled constants — never user input).

## Preferences & activity

- [`SettingsStore`](../core/src/main/kotlin/dev/rommcart/core/prefs/Settings.kt) persists `AppSettings` (~65 fields: theme, highlight color, focus-chrome tuning, box-art size/crop, gamepad hint-bar mode, storage paths, sync options, …) to a file (the DataStore replacement). `AppState.settingsFlow` exposes it; the whole UI reacts to changes live.
- [`ActivityLog`](../core/src/main/kotlin/dev/rommcart/core/activity/ActivityLog.kt) records high-level operations (`ActivityCategory.MEDIA` / `SAVE`) shown on the Downloads screen.