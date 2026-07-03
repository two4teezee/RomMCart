# Argosy Desktop

A compiled, cross-platform (Windows-first) desktop client for [RomM](https://github.com/rommapp/romm),
bringing the feature set of [Argosy Launcher](https://github.com/rommapp/argosy-launcher)
to Windows, macOS, and Linux with a UI that borrows RomM v2's "glass over dark
artwork" design language.

Built with **Kotlin + Compose Multiplatform (JVM desktop)**, reusing Argosy
Launcher's proven sync/download/save-sync logic while replacing Android-specific
pieces (Intents, Room, DataStore, WorkManager, `FileObserver`) with desktop
equivalents.

## Features

- **RomM connectivity** — heartbeat/version detection, three auth flows
  (username/password, pairing code, and RFC 8628 QR device auth), refresh-token
  support, and device registration.
- **Library sync** — paginated ROM sync, platforms, collections (user/smart),
  favorites, locally-derived virtual collections, firmware discovery, and
  multi-disc consolidation.
- **Offline-first** — the UI always reads the local SQLite database; server
  actions degrade gracefully with an offline badge.
- **Downloads** — persistent queue, N concurrent workers, resumable
  (Range/206) transfers, archive extraction (zip/7z/tar/xz/zstd), zip-as-ROM
  passthrough, and local `.m3u` assembly for multi-disc games.
- **External emulators** — auto-detection (RetroArch, Dolphin, PCSX2,
  DuckStation, PPSSPP, RPCS3, Ryujinx, melonDS, mGBA, Flycast, Cemu, xemu,
  ares...), per-platform/per-game assignment, RetroArch core selection, disc
  picker, and `ProcessBuilder` launching.
- **Save sync** — bidirectional sync using RomM's negotiate API (>= 4.9) with a
  hash-based legacy fallback, pluggable desktop save-path handlers,
  `WatchService` folder watching, pre-launch/post-session sync, and a conflict
  resolver UI.
- **RetroAchievements** — display-only achievement definitions and earned state
  from RomM, with cached badges.
- **Play sessions** — tracked on process exit and batched to RomM (>= 4.9).
- **Gamepad-first UI** — unified mouse/keyboard/gamepad input, modality-aware
  focus chrome, spatial navigation, and L3/R3 Quick Menu / Quick Settings
  overlays.

## Project layout

```
core/     Pure Kotlin/JVM: RomM API client, SQLite DB + DAOs, sync engines,
          download manager, emulator launcher, save sync, achievements, prefs.
desktop/  Compose Desktop app: RomM v2 theme, screens, input model, tray,
          single-instance guard, packaging config.
```

## Building & running

Requires **JDK 21**.

```bash
# Run the app
./gradlew :desktop:run

# Compile only
./gradlew :desktop:compileKotlin

# Create a self-contained distributable (bundled JRE, no WiX required)
./gradlew :desktop:createDistributable

# Native installers (Windows MSI needs the WiX Toolset installed)
./gradlew :desktop:packageMsi   # Windows
./gradlew :desktop:packageDmg   # macOS
./gradlew :desktop:packageDeb   # Linux
```

> On Windows, MSI packaging via `jpackage` requires the
> [WiX Toolset](https://wixtoolset.org/) to be installed. For distribution with
> delta auto-updates across all three OSes, [Hydraulic Conveyor](https://conveyor.hydraulic.dev/)
> is recommended.

## Cross-platform notes

Windows is the primary target. macOS/Linux support is isolated behind adapter
seams:

- Emulator detection paths (`EmulatorDetector`)
- Save-path handlers (`SaveHandlers`)
- App data directories (`AppPaths`)

## Deferred (out of v1 scope)

Built-in libretro emulation, Steam depot downloading, social features, and
Android-hardware features (fan/LED/dual-screen) — see the project plan.

## License

GPL-3.0. As a derivative of Argosy Launcher (GPL-3.0), Argosy Desktop is
licensed under the GNU General Public License v3.0. See [LICENSE](LICENSE).
