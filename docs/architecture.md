# Architecture

RomMCart is a desktop reimplementation of the Android Argosy Launcher. It reuses Argosy's proven sync/download/save-sync logic and replaces Android platform APIs with desktop equivalents:

| Android (Argosy) | Desktop (RomMCart) |
|------------------|--------------------|
| `Intent` app launching | `ProcessBuilder` ([GameLauncher](../core/src/main/kotlin/dev/rommcart/core/emulator/GameLauncher.kt)) |
| Room | raw SQLite via JDBC ([Database](../core/src/main/kotlin/dev/rommcart/core/db/Database.kt)) |
| DataStore | file-backed `SettingsStore` ([Settings](../core/src/main/kotlin/dev/rommcart/core/prefs/Settings.kt)) |
| WorkManager | `BackgroundScheduler` + the app `CoroutineScope` |
| `FileObserver` | `java.nio.WatchService` ([SaveWatcher](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveWatcher.kt)) |
| Android View system | Compose Multiplatform (JVM desktop) |

## Modules

```
:core     Pure Kotlin/JVM, no Compose. RomM API client, SQLite DB + DAOs, sync
          engines, download manager, emulator launcher, save sync, achievements,
          preferences. Fully testable headlessly (Database.openInMemory()).
:desktop  Compose Desktop app. Depends on :core. Theme/tokens, screens, the
          unified input model, system tray, single-instance guard, packaging.
```

Both share the namespace `dev.rommcart`. `:core` never depends on `:desktop`; when core needs a platform capability it can't implement (image re-encoding), it declares an interface and `:desktop` supplies the implementation — see the [Cross-platform seams](#cross-platform-seams) section.

## Dependency injection: Koin

DI is [Koin](https://insert-koin.io/). Two modules are combined at startup in [Main.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/Main.kt):

- [`coreModule`](../core/src/main/kotlin/dev/rommcart/core/di/CoreModule.kt) — the `Database`, `SettingsStore`, every DAO, the `RomMConnection`, and each engine (`LibrarySync`, `DownloadManager`, `SaveSyncEngine`, `GameLauncher`, `AchievementService`, `BackgroundScheduler`, `ImageCache`, …).
- [`desktopModule`](../desktop/src/main/kotlin/dev/rommcart/desktop/app/DesktopModule.kt) — the `ModalityTracker`, `InputDispatcher`, the Skia `ImageReencoder` implementation, and the single `AppState`.

### The shared app scope

`coreModule` registers one long-lived scope under a Koin qualifier:

```kotlin
single(named("appScope")) { CoroutineScope(SupervisorJob()) }
```

Every background engine takes this scope so its work (downloads, sync, save-watching) survives navigation and screen disposal. When you add a service that owns ongoing coroutines, inject `get(named("appScope"))` rather than creating a scope tied to a composable.

## `AppState`: the one UI-facing coordinator

[`AppState`](../desktop/src/main/kotlin/dev/rommcart/desktop/app/AppState.kt) (~1200 lines) is the single object injected into the composable tree. It is the spine of the app. It:

- **Owns navigation.** The `Screen` sealed interface enumerates destinations (`Home`, `Library`, `Collections`, `Platforms`, `Downloads`, `SaveSync`, `Settings`, `FirstRun`, plus parameterized `GameDetail`, `PlatformLibrary`, `CollectionView`). It also tracks the *active tab* (so a game opened from Home keeps Home lit) and back/forward history (`NavArrows`).
- **Exposes `StateFlow`s** the UI collects: `libraryState`, `settingsFlow`, `connectionState`, `downloadQueue`, `syncProgress`, `saveSyncProgress`, `saveConflicts`, `toast`, and more.
- **Forwards actions** into the core engines (start a download, launch a game, run a sync, resolve a conflict) and reflects their results back through the flows.
- **Boots the app** in `boot()`, called once from `Main.kt`'s `LaunchedEffect`.

### The feature pattern

To add a feature, follow the data direction:

```
new engine/DAO in :core
      │  registered in coreModule (or desktopModule)
      ▼
surfaced through AppState (a StateFlow to read, a function to act)
      ▼
consumed by a screen (collectAsState) — screens never call engines directly
```

Screens **read** state via flows and **act** by calling `AppState` methods. They do not reach into `:core` services. This keeps the UI declarative and the wiring in one place.

## Offline-first data flow

The UI **always reads the local SQLite database**, never the server directly.

```
RomM server ──(RomMApi)──▶ sync engines ──write──▶ SQLite DB ──observe──▶ AppState ──▶ screens
                                                        ▲
                                                   the single source
                                                   of truth for the UI
```

- [`LibrarySync`](../core/src/main/kotlin/dev/rommcart/core/sync/LibrarySync.kt) pulls platforms, ROMs, collections, firmware from RomM and upserts them.
- The UI observes the DB through DAOs surfaced on `AppState`, so it renders the same whether or not the server is reachable.
- Server actions **degrade gracefully**: when disconnected, `RootShell` shows an `OfflineBadge` and write actions no-op or queue. See [`ConnectionState`](../core/src/main/kotlin/dev/rommcart/core/api/RomMConnection.kt).

The database is a single shared JDBC connection guarded by one lock (SQLite serializes writes anyway); details in [data-and-api.md](data-and-api.md).

## Server-version gating

RomM's API surface has grown across releases. Feature availability is centralized in [`RomMCapabilities`](../core/src/main/kotlin/dev/rommcart/core/api/RomMCapabilities.kt):

| Capability | Min RomM version |
|------------|------------------|
| `supportsDeviceApi` | 4.7 |
| `supportsDeviceSyncMode` | 4.8 |
| `supportsSyncNegotiate`, `supportsPlaySessionIngest`, `trustsServerHash` | 4.9 |
| `supportsDeviceAuth` (QR / RFC 8628) | 5.0 |

`RomMCapabilities.from(version)` parses pre-release tags too (`5.0.0-alpha.2`). Any code touching a version-dependent endpoint must check the relevant flag and provide a legacy fallback — e.g. save-sync uses the negotiate API on ≥ 4.9 and a content-hash reconciliation below it.

## Unified input model (desktop-specific)

Mouse, keyboard, and gamepad are collapsed into abstract [`InputEvent`](../desktop/src/main/kotlin/dev/rommcart/desktop/input/InputModel.kt) (`UP/DOWN/LEFT/RIGHT`, `CONFIRM`, `BACK`, `CONTEXT_MENU`, `QUICK_MENU`, …) and dispatched through a **priority-stacked `InputDispatcher`**:

```
PRIORITY_MODAL (200)  >  PRIORITY_DRAWER (100)  >  PRIORITY_SCREEN (0)
```

The highest-priority handler that consumes an event wins; within a tier the newest handler gets first refusal (so the topmost modal shadows an older one). Screens and modals register handlers for their lifetime via the `ScreenInputHandler` composable.

A [`ModalityTracker`](../desktop/src/main/kotlin/dev/rommcart/desktop/input/InputModel.kt) records the last device used and drives **focus-chrome visibility**: highlight borders/glows show under keyboard/gamepad focus and mouse hover, but never linger under a resting cursor during controller navigation. See [design-system.md](design-system.md#focus--input-chrome) for the chrome rules.

### The critical threading rule

Gamepad polling ([`GamepadService`](../desktop/src/main/kotlin/dev/rommcart/desktop/input/GamepadService.kt), Jamepad/SDL under the hood) runs on a **background thread**, but dispatching drives Compose focus/state, which **must** happen on the AWT EDT. `Main.kt` marshals every gamepad event with `EventQueue.invokeLater`:

```kotlin
GamepadService(onEvent = { e -> java.awt.EventQueue.invokeLater { dispatcher.dispatch(e) } }, …)
```

Driving Compose focus off-thread corrupts or crashes composition. Preserve this whenever you touch gamepad handling.

## Application shell & lifecycle

[`Main.kt`](../desktop/src/main/kotlin/dev/rommcart/desktop/Main.kt) `application {}`:

1. Configures slf4j-simple logging (quiet third-party, `info` for `dev.rommcart`).
2. Acquires the **single-instance guard** ([`SingleInstance`](../desktop/src/main/kotlin/dev/rommcart/desktop/util/SingleInstance.kt), a loopback socket on port 47599); a second launch exits immediately.
3. Starts Koin, pulls `AppState`, and calls `appState.boot()` + `gamepad.start()`.
4. Installs a **system tray** icon. Closing the window hides it (downloads/sync keep running); tray **Quit** releases the guard and exits.
5. Renders `RomMCartTheme { RootShell(appState) }`.

[`RootShell`](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/RootShell.kt) is the layout: it wires the global input handler, provides the design-system `CompositionLocal`s from settings (highlight/glow/inner-shadow configs), hosts the nav rail + backdrop + animated screen content, and overlays the offline badge, floating progress dock, toasts, quick menu, and gamepad hint bar.

## Cross-platform seams

Windows is the primary target. OS differences are isolated behind adapters — keep platform-specific logic in these, not scattered through the code:

- [`EmulatorDetector`](../core/src/main/kotlin/dev/rommcart/core/emulator/EmulatorDetector.kt) / [`EmulatorRegistry`](../core/src/main/kotlin/dev/rommcart/core/emulator/EmulatorRegistry.kt) — where emulators are found and how platforms map to cores.
- [`SaveHandlers`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveHandlers.kt) / [`StandaloneSaveConventions`](../core/src/main/kotlin/dev/rommcart/core/savesync/StandaloneSaveConventions.kt) — per-emulator save-file locations.
- [`AppPaths`](../core/src/main/kotlin/dev/rommcart/core/util/AppPaths.kt) — app data / cache / ROM / BIOS directories per OS.
- [`MacAppBundle`](../core/src/main/kotlin/dev/rommcart/core/emulator/MacAppBundle.kt) — resolving the executable inside a macOS `.app`.
- [`RetroArchConfig`](../core/src/main/kotlin/dev/rommcart/core/emulator/RetroArchConfig.kt) / [`RetroArchCoreFolders`](../core/src/main/kotlin/dev/rommcart/core/emulator/RetroArchCoreFolders.kt) — RetroArch's save / state / system directories, read from the user's real `retroarch.cfg`. The parsing and directory math are OS-agnostic (ported from `config_file.c` / `runloop.c`); only `platformDefaultRoot` is per-OS — and it answers the common case, where the config sets nothing at all.

Resolution runs through one precedence ladder that **falls back to the per-OS default rather than emitting a computed path it isn't sure of**: looking in the wrong folder is visible and harmless, writing a save to a confidently wrong path is neither. Full detail, plus the vendored emu-atlas data behind BIOS verification, is in [emulator-paths.md](emulator-paths.md).

The `ImageReencoder` interface (in `:core`) implemented by [`SkiaImageReencoder`](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/SkiaImageReencoder.kt) (in `:desktop`) is the template to follow when core needs a capability only the UI module can provide.