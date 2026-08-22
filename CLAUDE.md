# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

**RomMCart** — a Kotlin + Compose Multiplatform (JVM desktop) client for a [RomM](https://github.com/rommapp/romm) game-library server. It's a Windows-first port of the Android [Argosy Launcher](https://github.com/rommapp/argosy-launcher), reusing Argosy's sync/download/save-sync logic while swapping Android APIs (Intents, Room, DataStore, WorkManager, `FileObserver`) for desktop equivalents (`ProcessBuilder`, raw SQLite/JDBC, a file-backed settings store, coroutine schedulers, `WatchService`).

Two upstream repos are cloned alongside for reference only and are gitignored — do not treat them as part of the build:
- `argosy-launcher/` — the Android app this is derived from; consult it when porting logic.
- `romm/` — the RomM server (backend + API contract).

Requires **JDK 21**. See [BUILD.md](BUILD.md) for the full build/test/package/troubleshooting guide and [README.md](README.md) for the feature list.

**Deep-dive docs live in [docs/](docs/)** — start at [docs/README.md](docs/README.md). Consult them before non-trivial work: [architecture](docs/architecture.md), [codebase-map](docs/codebase-map.md) ("where does X live"), [design-system](docs/design-system.md) (tokens/components/focus chrome — read before touching UI), [core-services](docs/core-services.md), and [data-and-api](docs/data-and-api.md).

## Commands

Run from the repo root (`.\gradlew.bat` on Windows). Gradle 8.9 is fetched by the wrapper.

```bash
./gradlew :desktop:run              # run the app (opens at 1440x900 + tray icon)
./gradlew :core:test                # unit tests (:core holds nearly all of them)
./gradlew check                     # compile + tests
./gradlew :core:compileKotlin       # compile one module
./gradlew resetData                 # wipe DB + settings + image cache (keeps ROMs)
./gradlew resetData -Pall           # also wipe downloaded ROMs/BIOS
./gradlew --stop                    # kill a stuck Gradle daemon
```

Run a single test class (note the package is `dev.rommcart.core`, not `...core.api`):
```bash
./gradlew :core:test --tests "dev.rommcart.core.RomMCapabilitiesTest"
```

Packaging (`jpackage` only builds for the host OS): `:desktop:createDistributable` (bundled JRE, no installer), `:desktop:packageMsi` / `packageDmg` / `packageDeb`. CI ([.github/workflows/release.yml](.github/workflows/release.yml)) builds all three on separate runners, triggered by a `v*` tag.

**JDK note:** [gradle.properties](gradle.properties) pins `org.gradle.java.home` to a local Windows dev path. On any other machine, remove that line and rely on `JAVA_HOME`, or it will fail to find the JDK.

## Architecture

Two Gradle modules, one namespace `dev.rommcart`:

- **`:core`** — pure Kotlin/JVM, no Compose, fully headless-testable. RomM API client, SQLite persistence, sync/download/save-sync/emulator/achievement engines.
- **`:desktop`** — the Compose Desktop UI (theme, screens, input model, tray). Depends on `:core`.

### Wiring: Koin + AppState

Dependency injection is **Koin**. `:core` exposes `coreModule` ([core/.../di/CoreModule.kt](core/src/main/kotlin/dev/rommcart/core/di/CoreModule.kt)); `:desktop` adds `desktopModule` and starts Koin in [Main.kt](desktop/src/main/kotlin/dev/rommcart/desktop/Main.kt). A single app-lifetime `CoroutineScope` is shared under the Koin qualifier `named("appScope")` — background engines take it so their work outlives any one screen.

**`AppState`** ([desktop/.../app/AppState.kt](desktop/src/main/kotlin/dev/rommcart/desktop/app/AppState.kt), ~1200 lines) is the single UI-facing coordinator. It's the one big object injected into the composable tree; it owns navigation (`Screen` sealed interface), exposes `StateFlow`s the UI collects, and forwards actions into the core engines. `AppState.boot()` runs at startup. When adding a feature, the pattern is: engine/DAO in `:core` → registered in a Koin module → surfaced through `AppState` → consumed by a screen. Screens read state via flows, not by calling core services directly.

### Offline-first data flow

The UI **always reads the local SQLite DB**, never the server directly. Sync engines pull from RomM and write to the DB; the UI observes the DB. Server calls degrade gracefully behind an offline badge. [Database.kt](core/src/main/kotlin/dev/rommcart/core/db/Database.kt) is a single shared JDBC connection guarded by one lock (SQLite serializes writes); DAOs live in [Daos.kt](core/src/main/kotlin/dev/rommcart/core/db/Daos.kt). `Database.openInMemory()` makes the whole persistence + sync layer testable with no filesystem or server.

### Server version gating

RomM features are version-gated through `RomMCapabilities` ([RomMCapabilities.kt](core/src/main/kotlin/dev/rommcart/core/api/RomMCapabilities.kt)): device API (4.7), device sync (4.8), sync-negotiate + play-session ingest + server-hash trust (4.9), device/QR auth (5.0). Any code touching a version-dependent endpoint must check the relevant `supports*` flag and provide a legacy fallback (e.g. save-sync falls back to content-hash reconciliation below 4.9).

### Input model (desktop-specific)

Mouse, keyboard, and gamepad are unified into abstract `InputEvent`s dispatched through a **priority-stacked `InputDispatcher`** ([input/InputModel.kt](desktop/src/main/kotlin/dev/rommcart/desktop/input/InputModel.kt)): `PRIORITY_MODAL(200) > PRIORITY_DRAWER(100) > PRIORITY_SCREEN(0)`; the newest handler in a tier gets first refusal. Screens/modals register via the `ScreenInputHandler` composable for their lifetime. A `ModalityTracker` records the last device used and drives focus-chrome visibility (chrome hidden for mouse). **Critical threading rule:** gamepad polling ([GamepadService](desktop/src/main/kotlin/dev/rommcart/desktop/input/GamepadService.kt), Jamepad/SDL) runs on a background thread, but dispatch must be marshalled onto the AWT EDT (`EventQueue.invokeLater`) — driving Compose focus/state off-thread corrupts composition.

### Cross-platform seams

Windows is primary; macOS/Linux differences are isolated behind adapters — keep OS-specific logic in these, not scattered:
- `EmulatorDetector` / `EmulatorRegistry` — where emulators are found per OS.
- `SaveHandlers` / `StandaloneSaveConventions` — per-emulator save file locations.
- `AppPaths` — app data / cache / ROM / BIOS directories per OS.
- `RetroArchConfig` / `RetroArchCoreFolders` — RetroArch's save/state/system directories. The parsing and
  the directory math are OS-agnostic (ported from `config_file.c` / `runloop.c`); what stays per-OS is
  `platformDefaultRoot`, which answers the common case where the config sets nothing at all.

**Resolving a RetroArch save directory** goes through one precedence ladder, first hit wins, in
`RetroArchCoreFolders.saveRoot` + `applySorting`: a manual Settings override, then
`savefiles_in_content_dir` (the ROM's own folder), then `savefile_directory`, then the per-OS platform
default; then the content-sort stage, then the core-sort stage. Anything unresolvable **drops to the
platform default rather than emitting a computed path** — looking in the wrong folder is visible and
harmless, writing a save to a confidently wrong path is neither.

Detected directories are refreshed on rescan **only where `Emulator.dirsUserEdited` is unset**. Going
through `EmulatorDao.upsert` (the Settings edit dialog) sets that flag in SQL, not from the model, so a
correction can never be silently overwritten; `upsertDetected` refreshes everything else, which is how a
corrected resolution reaches an install that was first detected by an older build.

The `:desktop` module supplies a Skia-based `ImageReencoder` implementing a `:core` interface — the same pattern to follow when core needs a platform capability it can't implement itself.

## Testing

Tests are `kotlin.test` + JUnit, almost entirely in `core/src/test/` (`:desktop` has only `MarkdownTest`). Prefer adding coverage in `:core` against `Database.openInMemory()` rather than in the UI module. HTML report: `core/build/reports/tests/test/index.html`.

There is **no mocking framework and no HTTP-mocking library** — `testImplementation(kotlin("test"))` is the only test dependency, and there's no `kotlinx-coroutines-test` either (so `runBlocking`, not `runTest`). `RomMApi` is a final class that builds a real OkHttp client in its constructor and isn't registered in Koin, so anything that talks to the server can't be tested directly. The established way around this is to **extract the decision logic into a pure function and test that** — see `ThisDayInGamingService.parse` (fed a string fixture) and `SaveUploadPolicy` (pure value types), leaving only IO plumbing untested.

Current core tests:

| Test | Covers |
|------|--------|
| `DatabaseTest` | Platform/Game/Collection DAOs over `Database.openInMemory()`. |
| `EmulatorDaoTest` | The `dirsUserEdited` refresh rule: detection corrects untouched rows, never hand-edited ones. |
| `SaveUploadPolicyTest` | Save-sync upload/conflict decisions, incl. the "never force without head-ownership" invariant sweep. |
| `SaveSyncDaoTombstoneTest` | Tombstoned save records keep their sync baseline and stay out of file-facing queries. |
| `RomMCapabilitiesTest` | Server-version feature gating. |
| `RetroArchConfigTest` | RetroArch's own `config_file.c` grammar: dropped lines, first-key-wins, `:`/`~` expansion, unset spellings. |
| `RetroArchCoreFoldersTest` | `retroarch.cfg` discovery across install layouts, the save-root precedence ladder, both sort stages, cache invalidation, `corename` lookup. |
| `AtlasDataTest` | The vendored emu-atlas firmware table and core rule cards load at the expected schema. |
| `FirmwareVerifierTest` | BIOS verdicts: verified / mismatch / unchecked / unknown, incl. non-comparable containers. |
| `ContinuePlayingArtTest` | Which art a Continue Playing card paints per style, and what's still worth fetching. |
| `ContentHashTest` | File/zip content hashing. |
| `TextUtilsTest` | Search normalization, sort titles, year extraction. |
| `SemVerTest` | Update-check version comparison. |
| `PlatformTargetTest` | Which release asset suffix a given OS/arch wants. |
| `UpdateAssetTest` | Release-asset matching and `SHA256SUMS.txt` parsing for the in-app updater. |
| `ThisDayInGamingServiceTest` | SPARQL response parsing from a fixture. |
| `GamingHistoryMatcherTest` | Matching history entries to library games. |

## License

GPL-3.0 (derivative of Argosy Launcher). Keep new files compatible.

`core/src/main/resources/atlas/` holds world knowledge vendored from
[emu-atlas](https://github.com/danielcopper/emu-atlas) (MIT, compatible inbound; its notice ships beside
the data): the firmware identity table and per-core save rule cards. We do not depend on emu-atlas —
it is a Python library with no Windows or macOS path knowledge. Refresh with
`python3 scripts/sync_atlas_data.py`, which is also what `.github/workflows/atlas-sync.yml` runs weekly to
open a PR. **Never hand-edit those files**; `AtlasDataTest` fails closed on an unrecognised schema.
