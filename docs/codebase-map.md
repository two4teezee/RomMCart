# Codebase Map

A "where does X live" index. Every path is relative to the repo root. Deeper behavior for the core engines is in [core-services.md](core-services.md); the data layer and API in [data-and-api.md](data-and-api.md); the UI system in [design-system.md](design-system.md).

## Top level

```
core/            :core module — pure Kotlin/JVM (no Compose)
desktop/         :desktop module — Compose Desktop UI
gradle/          version catalog (libs.versions.toml) + wrapper
build.gradle.kts, settings.gradle.kts, gradle.properties
gradlew, gradlew.bat
README.md, BUILD.md, CLAUDE.md, LICENSE
docs/            this documentation
scripts/         sync_atlas_data.py — refreshes the vendored emu-atlas data
.github/workflows/release.yml      native installer builds (Win/mac/Linux)
.github/workflows/atlas-sync.yml   weekly PR refreshing the vendored emu-atlas data
```

Reference-only, gitignored, **not part of the build**: `argosy-launcher/` (the Android app this is ported from) and `romm/` (the RomM server + API contract). Consult them when porting logic or checking the API shape. 

## `:core` — `core/src/main/kotlin/dev/rommcart/core/`

### api/ — RomM server client
| File | Responsibility |
|------|----------------|
| [RomMApi.kt](../core/src/main/kotlin/dev/rommcart/core/api/RomMApi.kt) | Ktor HTTP client. ~47 suspend endpoints: auth, platforms/ROMs, collections, saves/states, notes, device registration. Refresh-token interceptor. Throws `RomMApiException`. |
| [RomMConnection.kt](../core/src/main/kotlin/dev/rommcart/core/api/RomMConnection.kt) | Session/connection state machine (`ConnectionState`: Disconnected / Connecting / Connected / Failed / SessionExpired). Owns auth flows, heartbeat, device registration. |
| [RomMModels.kt](../core/src/main/kotlin/dev/rommcart/core/api/RomMModels.kt) | `@Serializable` DTOs mirroring RomM's JSON (the wire format, distinct from domain [Models](../core/src/main/kotlin/dev/rommcart/core/model/Models.kt)). |
| [RomMCapabilities.kt](../core/src/main/kotlin/dev/rommcart/core/api/RomMCapabilities.kt) | Server-version feature gating (4.7 / 4.8 / 4.9 / 5.0). |
| [TokenStore.kt](../core/src/main/kotlin/dev/rommcart/core/api/TokenStore.kt) | Abstraction the API's refresh interceptor uses to read/rotate tokens and signal a dead refresh token. |

### db/ — persistence
| File | Responsibility |
|------|----------------|
| [Database.kt](../core/src/main/kotlin/dev/rommcart/core/db/Database.kt) | Single locked JDBC connection, WAL mode, schema create/migrate, `openInMemory()` for tests, `remapPathPrefix` for relocating storage roots. |
| [Daos.kt](../core/src/main/kotlin/dev/rommcart/core/db/Daos.kt) | 11 DAOs (Platform, Game, GameFile, Collection, Firmware, Download, Achievement, Emulator, EmulatorConfig, PlaySession, SaveSync). ~1050 lines. |

### model/ — domain types
| File | Responsibility |
|------|----------------|
| [Models.kt](../core/src/main/kotlin/dev/rommcart/core/model/Models.kt) | `Platform`, `Game`, `GameFile`, `Collection` (+`CollectionType`), `Firmware`, `DownloadItem` (+`DownloadKind`/`DownloadStatus`), `Achievement`, `Emulator` (+`EmulatorKind`), `EmulatorConfig`, `PlaySession`, `SaveSyncRecord` (+`SaveKind`/`SaveSyncStatus`). |

### sync/ — library & scheduling
| File | Responsibility |
|------|----------------|
| [LibrarySync.kt](../core/src/main/kotlin/dev/rommcart/core/sync/LibrarySync.kt) | Paginated ROM/platform/collection/firmware sync; virtual & favorite collections; multi-disc consolidation. Emits `SyncProgress`. |
| [BackgroundScheduler.kt](../core/src/main/kotlin/dev/rommcart/core/sync/BackgroundScheduler.kt) | In-app periodic scheduler (replaces WorkManager): save sync + connection health on fixed intervals. |

### download/ — acquisition
| File | Responsibility |
|------|----------------|
| [DownloadManager.kt](../core/src/main/kotlin/dev/rommcart/core/download/DownloadManager.kt) | Persistent queue, N concurrent workers, resumable (Range/206) transfers, storage gating, post-download extraction + m3u assembly. |
| [Extractor.kt](../core/src/main/kotlin/dev/rommcart/core/download/Extractor.kt) | zip/7z/tar/xz/zstd extraction; zip-as-ROM passthrough for arcade etc. |
| [M3uManager.kt](../core/src/main/kotlin/dev/rommcart/core/download/M3uManager.kt) | Local `.m3u` playlist assembly for multi-disc games once all discs are present. |
| [FirmwareVerifier.kt](../core/src/main/kotlin/dev/rommcart/core/download/FirmwareVerifier.kt) | BIOS checks against the vendored identity table. Four verdicts (verified / mismatch / unchecked / unknown), never a boolean. |
| [FirmwareInstaller.kt](../core/src/main/kotlin/dev/rommcart/core/download/FirmwareInstaller.kt) | Copies BIOS from the app's store into each RetroArch install's `system_directory` — the folder the emulator actually reads. |

### emulator/ — launching
| File | Responsibility |
|------|----------------|
| [GameLauncher.kt](../core/src/main/kotlin/dev/rommcart/core/emulator/GameLauncher.kt) | Builds the command line and launches via `ProcessBuilder`; returns `LaunchResult`. |
| [EmulatorDetector.kt](../core/src/main/kotlin/dev/rommcart/core/emulator/EmulatorDetector.kt) | Scans the machine for installed emulators (Program Files / LocalAppData / PATH / conventional locations). |
| [EmulatorRegistry.kt](../core/src/main/kotlin/dev/rommcart/core/emulator/EmulatorRegistry.kt) | Static knowledge: known emulators, platform→core mappings. |
| [RetroArchConfig.kt](../core/src/main/kotlin/dev/rommcart/core/emulator/RetroArchConfig.kt) | `retroarch.cfg` parsing, ported from RetroArch's own `config_file.c` grammar; `:` / `~` expansion and the three "unset" spellings. |
| [RetroArchCoreFolders.kt](../core/src/main/kotlin/dev/rommcart/core/emulator/RetroArchCoreFolders.kt) | The save/state/system directory ladder + both sort stages, and `corename` lookup from `<core>_libretro.info`. See [emulator-paths.md](emulator-paths.md). |
| [atlas/AtlasData.kt](../core/src/main/kotlin/dev/rommcart/core/emulator/atlas/AtlasData.kt) | Loads the vendored emu-atlas data (`core/src/main/resources/atlas/`): firmware identities + per-core save rule cards. Fail-closed on schema. |
| [PlaySessionTracker.kt](../core/src/main/kotlin/dev/rommcart/core/emulator/PlaySessionTracker.kt) | Watches the launched process; on exit records a `PlaySession`, updates stats, batches to RomM (≥ 4.9). Fires start/end hooks for save-sync. |
| [MacAppBundle.kt](../core/src/main/kotlin/dev/rommcart/core/emulator/MacAppBundle.kt) | Resolves the executable inside a macOS `.app`. |

### savesync/ — save/state reconciliation
| File | Responsibility |
|------|----------------|
| [SaveSyncEngine.kt](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveSyncEngine.kt) | Bidirectional sync: negotiate API on ≥ 4.9, hash-based legacy path otherwise; surfaces conflicts. Serialized per game by a `Mutex`. |
| [SaveUploadPolicy.kt](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveUploadPolicy.kt) | Pure upload/download/conflict decision + the record-tombstone rule. Owns the "never force past RomM's upload guard without head-ownership" invariant — see [core-services.md](core-services.md#the-upload-guard--read-this-before-touching-any-upload-path). |
| [SaveHandlers.kt](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveHandlers.kt) | Pluggable per-emulator save-path discovery; `LocalSave` model. The RetroArch handler resolves the per-game leaf at call time — see [emulator-paths.md](emulator-paths.md). |
| [StandaloneSaveConventions.kt](../core/src/main/kotlin/dev/rommcart/core/savesync/StandaloneSaveConventions.kt) | Save/state path conventions for standalone emulators. |
| [DuckStationCatalog.kt](../core/src/main/kotlin/dev/rommcart/core/savesync/DuckStationCatalog.kt) | DuckStation's game-id → memory-card mapping. |
| [SaveWatcher.kt](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveWatcher.kt) | `WatchService` folder watching during a session (replaces `FileObserver`). |
| [ContentHash.kt](../core/src/main/kotlin/dev/rommcart/core/savesync/ContentHash.kt) | Hashing for the legacy reconciliation path (server-compatible, zip-aware), plus `rawDigests` — raw whole-file digests used by firmware verification. |

### cache/, achievement/, storage/, prefs/, activity/, util/
| File | Responsibility |
|------|----------------|
| [cache/ImageCache.kt](../core/src/main/kotlin/dev/rommcart/core/cache/ImageCache.kt) | Downloads/caches covers, backgrounds, title screens, screenshots, logos, RA badges; downscales+WebP-encodes; records local paths for offline render. |
| [model/GameArt.kt](../core/src/main/kotlin/dev/rommcart/core/model/GameArt.kt) | Which art a Continue Playing card paints for the chosen style, and which one still needs fetching. |
| [cache/MediaStore.kt](../core/src/main/kotlin/dev/rommcart/core/cache/MediaStore.kt) | Screenshots/video-thumb/manual for the Media tab; transient temp vs. explicitly-kept library copies. |
| [cache/ImageReencoder.kt](../core/src/main/kotlin/dev/rommcart/core/cache/ImageReencoder.kt) | Interface implemented by the desktop Skia re-encoder. |
| [achievement/AchievementService.kt](../core/src/main/kotlin/dev/rommcart/core/achievement/AchievementService.kt) | Display-only RetroAchievements from RomM metadata + progression; cached badges. |
| [storage/StorageManager.kt](../core/src/main/kotlin/dev/rommcart/core/storage/StorageManager.kt) | The three relocatable roots (`ROMS`, `BIOS`, `IMAGES`); moving data + remapping DB paths. |
| [prefs/Settings.kt](../core/src/main/kotlin/dev/rommcart/core/prefs/Settings.kt) | `AppSettings` (~65 fields) + `SettingsStore`; `ThemeMode` and other UI enums. |
| [activity/ActivityLog.kt](../core/src/main/kotlin/dev/rommcart/core/activity/ActivityLog.kt) | High-level operation log (`ActivityCategory` MEDIA/SAVE) shown on Downloads. |
| [util/AppPaths.kt](../core/src/main/kotlin/dev/rommcart/core/util/AppPaths.kt) | Per-OS data/cache/rom/bios directory resolution. |
| [util/TextUtils.kt](../core/src/main/kotlin/dev/rommcart/core/util/TextUtils.kt) | Search normalization, sort-title article stripping, year extraction. |
| [di/CoreModule.kt](../core/src/main/kotlin/dev/rommcart/core/di/CoreModule.kt) | The Koin `coreModule`. |

### update/ — in-app update
Registered in `desktopModule`, not `coreModule` — they need `BuildInfo.repo`, which only `:desktop` generates.

| File | Responsibility |
|------|----------------|
| [update/UpdateChecker.kt](../core/src/main/kotlin/dev/rommcart/core/update/UpdateChecker.kt) | Lists GitHub releases (pre-releases included — `/releases/latest` skips them), picks the platform's installer asset, reads `SHA256SUMS.txt`. |
| [update/SemVer.kt](../core/src/main/kotlin/dev/rommcart/core/update/SemVer.kt) | SemVer precedence comparison for "is this newer". |
| [update/PlatformTarget.kt](../core/src/main/kotlin/dev/rommcart/core/update/PlatformTarget.kt) | Which release asset suffix this machine wants, and where the app is installed (`jpackage.app-path`). |
| [update/UpdateInstaller.kt](../core/src/main/kotlin/dev/rommcart/core/update/UpdateInstaller.kt) | Downloads + SHA-256 verifies the installer, then spawns a detached helper that installs and relaunches once we exit. Windows (`msiexec`) and macOS (bundle swap) only; Linux `.deb` needs root, so those users get the browser. |

## `:desktop` — `desktop/src/main/kotlin/dev/rommcart/desktop/`

### Entry & app state
| File | Responsibility |
|------|----------------|
| [Main.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/Main.kt) | `application {}`: logging, single-instance guard, Koin, tray, gamepad wiring, theme + `RootShell`. |
| [app/AppState.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/app/AppState.kt) | The UI-facing coordinator: navigation (`Screen`), state flows, actions. |
| [app/DesktopModule.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/app/DesktopModule.kt) | The Koin `desktopModule`. |
| [app/CollectionCoverComposer.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/app/CollectionCoverComposer.kt) | Builds a mosaic cover for collections lacking artwork. |

### theme/ — design system
| File | Responsibility |
|------|----------------|
| [theme/Tokens.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/Tokens.kt) | Brand/status colors, radii, spacing (4px grid), type scale, focus constants. **The single source of design values.** |
| [theme/Theme.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/Theme.kt) | `RomMCartColors` semantic palette, light/dark resolution, `RomMCartTheme`, hex⇄`Color` helpers. |
| [theme/Components.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/Components.kt) | Shared primitives: `GlassPanel`, `GlassCard`, `ArtBackdrop`, `BoxArtTile`, `Eyebrow`. |
| [theme/PlatformIcons.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/PlatformIcons.kt), [IconTint.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/IconTint.kt) | Platform SVG icons + hue-rotation colorization. |
| [theme/ImageLoading.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/ImageLoading.kt), [RemoteImageLoading.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/RemoteImageLoading.kt), [SkiaImageReencoder.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/SkiaImageReencoder.kt) | Local/remote image painters + Skia re-encode. |

### input/ — unified input
| File | Responsibility |
|------|----------------|
| [input/InputModel.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/input/InputModel.kt) | `InputEvent`, `InputModality`, `ModalityTracker`, `InputDispatcher` (priority stack), `ScreenInputHandler`. |
| [input/GamepadService.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/input/GamepadService.kt) | Jamepad/SDL polling on a background thread; emits events (marshalled to the EDT in `Main.kt`). |
| [input/FocusActions.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/input/FocusActions.kt) | Registry of the focused element's confirm/context/secondary callbacks. |
| [input/InputButton.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/input/InputButton.kt) | Physical button → `InputEvent` mapping. |

### ui/ — shell, shared widgets, screens
| File | Responsibility |
|------|----------------|
| [ui/RootShell.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/RootShell.kt) | Top-level layout, global input handler, design-system `CompositionLocal` providers, screen switching + shared-element transitions. |
| [ui/Nav.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Nav.kt) | `NavRail`, `ProgressDock`, `ToastFlash`/`SaveSyncFlash` (the standardized notification card), `OfflineBadge`. |
| [ui/Interaction.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Interaction.kt) | Focus/hover chrome: `focusItem`, `highlightBorder`, `focusGlow`, `boxArtInnerShadow`, `hoverButton`, `isHighlighted`, and the `Local*` config carriers. |
| [ui/Backdrop.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Backdrop.kt) | `BackdropController` + `BackdropLayer`: the blurred cover-art background driven by the hovered element. |
| [ui/Tooltip.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Tooltip.kt), [Overlays.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/overlay/Overlays.kt) | Hover tooltips; Quick Menu / Quick Settings / launch dialogs. |
| [ui/IndexedGrid.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/IndexedGrid.kt), [SharedTransition.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/SharedTransition.kt), [Markdown.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Markdown.kt) | Alphabet fast-scroll grid; cover-morph transition scopes; Markdown renderer (notes/overviews). |
| [ui/hints/](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/hints/) | Gamepad hint bar + footer-host registration. |
| [ui/widgets/](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/widgets/) | Home-screen widgets: `HomeWidget` framework + card/button frame, local files, server storage, latest achievement, random recommender. How to build one: [widgets.md](widgets.md). |

### Screens (`ui/screens/`)
Each maps to a `Screen` in `AppState`.

| Screen file | Destination |
|-------------|-------------|
| [FirstRunScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/FirstRunScreen.kt) | First-run wizard: storage → connect (three auth flows) → platforms → collections → emulator scan. |
| [HomeScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/HomeScreen.kt) | Home: continue-playing, recently-added, pinned collections, widgets. |
| [LibraryScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/LibraryScreen.kt) + [LibraryList.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/LibraryList.kt), [LibraryFilters.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/LibraryFilters.kt), [GameCard.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/GameCard.kt) | Library grid/list, filter side panel, game tile. |
| [GameDetailScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/GameDetailScreen.kt) + [NotesTab.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/NotesTab.kt) | Game detail with Overview/Achievements/Saves/Files/Media/Notes/Settings tabs, Play split-button. |
| [CollectionsScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/CollectionsScreen.kt) + [CollectionList.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/CollectionList.kt) | Collections browse + one collection's games. |
| [PlatformsScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/PlatformsScreen.kt) + [PlatformDetailScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/PlatformDetailScreen.kt) | Platform grid + platform detail (incl. Firmware tab). |
| [DownloadsScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/DownloadsScreen.kt) | Download queue + activity log. |
| [SaveSyncScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/SaveSyncScreen.kt) + [SyncSelectionPanel.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/SyncSelectionPanel.kt) | Save-sync status + conflict resolver. |
| [SettingsScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/SettingsScreen.kt) | All ~65 settings incl. emulator assignment and focus-chrome tuning. |

### util/ (desktop)
| File | Responsibility |
|------|----------------|
| [util/SingleInstance.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/util/SingleInstance.kt) | Loopback-socket single-instance guard (port 47599). |
| [util/QrCodes.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/util/QrCodes.kt) | ZXing QR generation for device auth. |
| [util/DirectoryPicker.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/util/DirectoryPicker.kt) | Native folder chooser for storage roots. |

## Tests — `core/src/test/kotlin/dev/rommcart/core/`
`RomMCapabilitiesTest`, `TextUtilsTest`, `DatabaseTest` (against `Database.openInMemory()`). Only `:core` has tests today; prefer adding coverage there. Run with `./gradlew :core:test`.