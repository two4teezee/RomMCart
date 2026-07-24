<div align="center">

<img src=".github/resources/RomMCart_square.png" alt="RomMCart" width="128" />

# RomMCart

**A desktop client for [RomM](https://github.com/rommapp/romm) — sync, download, and play your ROM library on Windows, macOS, and Linux.**

Kotlin · Compose Multiplatform (JVM Desktop) · offline-first · "glass over dark artwork"

![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)
![Compose Desktop](https://img.shields.io/badge/Compose%20Desktop-1.8-4285F4?logo=jetpackcompose&logoColor=white)
![JDK](https://img.shields.io/badge/JDK-21-orange?logo=openjdk&logoColor=white)
![Platforms](https://img.shields.io/badge/Windows%20·%20macOS%20·%20Linux-lightgrey)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)

</div>

---

RomMCart brings the feature set of the Android [Argosy Launcher](https://github.com/rommapp/argosy-launcher) to the desktop, with a UI that borrows RomM v2's translucent "glass over dark artwork" look. It reuses Argosy's proven sync / download / save-sync logic while replacing every Android-specific piece — `Intent`, Room, DataStore, WorkManager, `FileObserver` — with a desktop equivalent, and is designed to be driven equally well by **mouse, keyboard, or gamepad**.

It is **offline-first**: the UI always reads a local SQLite database, so browsing,launching, and settings work with no server in sight, and server actions degrade gracefully behind an offline badge.

## Features

**Connect & sync**
- RomM connectivity with heartbeat/version detection and refresh-token support.
- Three auth flows: username/password, pairing code, and RFC 8628 QR **device
  auth** (RomM 5.0+).
- Paginated library sync — platforms, ROMs, collections (user / smart / virtual),
  favorites, firmware, and multi-disc consolidation.

**Download & play**
- Persistent download queue with N concurrent, **resumable** (Range/206) workers.
- Archive extraction (zip/7z/tar/xz/zstd), zip-as-ROM passthrough, and automatic
  local `.m3u` assembly for multi-disc games.
- **External emulator** auto-detection (RetroArch, Dolphin, PCSX2, DuckStation,
  PPSSPP, RPCS3, Ryujinx, melonDS, mGBA, Flycast, Cemu, xemu, ares…),
  per-platform/per-game assignment, RetroArch core selection, and a disc picker.

**Saves, sessions & achievements**
- Bidirectional **save sync** using RomM's negotiate API (≥ 4.9) with a hash-based
  legacy fallback, pre-launch/post-session sync, folder watching, and a conflict
  resolver.
- Play sessions tracked on process exit and batched to RomM (≥ 4.9).
- Display-only **RetroAchievements** — definitions and earned state from RomM, with
  cached badges.

**The experience**
- **Gamepad-first UI**: unified mouse/keyboard/gamepad input, modality-aware focus
  chrome, spatial navigation, and L3/R3 Quick Menu / Quick Settings overlays.
- Runs in the **system tray** so downloads and sync continue with the window closed.
- Tunable look: theme (system/light/dark), custom highlight color, focus glow, and
  box-art inner shadow.

## Tech stack

| Area | Choice |
|------|--------|
| Language / UI | Kotlin 2.1, Compose Multiplatform 1.8 (JVM Desktop), Material 3 |
| Async | Kotlinx Coroutines |
| DI | Koin |
| Networking | Ktor (OkHttp engine) + kotlinx-serialization |
| Persistence | SQLite (`sqlite-jdbc`), raw JDBC |
| Archives | commons-compress, xz, zstd-jni |
| Gamepad | Jamepad (SDL) · QR: ZXing |
| Packaging | Compose `jpackage` (MSI/DMG/DEB) |

## Quick start

Requires **JDK 21** ([BUILD.md](BUILD.md) has full prerequisites, including the
Windows JDK-path note in `gradle.properties`).

```bash
# Run the app (opens at 1440×900, installs a tray icon)
./gradlew :desktop:run

# Compile / test
./gradlew :desktop:compileKotlin
./gradlew :core:test

# Reset user data to test from a clean slate (keeps downloaded ROMs)
./gradlew resetData
```

On Windows use `.\gradlew.bat`. The wrapper downloads Gradle automatically; no
separate install is needed.

**Fastest smoke test:** run the app, choose **Skip (offline / local only)** in the
first-run wizard, and navigate with the arrow keys — **F** = Quick Menu, **G** =
Quick Settings. To connect to a real server, enter its URL in the wizard and pick an
auth method.

## Packaging

`jpackage` builds only for the host OS; CI ([.github/workflows/release.yml](.github/workflows/release.yml))
runs each on its own runner and publishes a GitHub Release on a `v*` tag.

```bash
./gradlew :desktop:createDistributable   # self-contained app image (bundled JRE, no installer)
./gradlew :desktop:packageMsi            # Windows  (auto-downloads WiX on first run)
./gradlew :desktop:packageDmg            # macOS
./gradlew :desktop:packageDeb            # Linux
```

For signed installers with delta auto-updates across all three OSes, consider
[Hydraulic Conveyor](https://conveyor.hydraulic.dev/).

## Project layout

```
core/      Pure Kotlin/JVM: RomM API client, SQLite DB + DAOs, sync engines,
           download manager, emulator launcher, save sync, achievements, prefs.
desktop/   Compose Desktop app: theme/tokens, screens, unified input model,
           tray, single-instance guard, packaging config.
docs/      Developer documentation (start at docs/README.md).
```

Windows is the primary target; macOS/Linux support is isolated behind adapter seams
(`EmulatorDetector`, `SaveHandlers`, `AppPaths`).

## Documentation

| For… | See |
|------|-----|
| Building, testing, packaging, troubleshooting | [BUILD.md](BUILD.md) |
| The big picture — modules, DI, `AppState`, data flow, threading | [docs/architecture.md](docs/architecture.md) |
| "Where does X live?" file-by-file index | [docs/codebase-map.md](docs/codebase-map.md) |
| Building/restyling UI — tokens, colors, components, focus chrome | [docs/design-system.md](docs/design-system.md) |
| Sync, downloads, save-sync, emulators, achievements | [docs/core-services.md](docs/core-services.md) |
| Database, models, RomM API, auth, version gating | [docs/data-and-api.md](docs/data-and-api.md) |
| Working with AI agents in this repo | [CLAUDE.md](CLAUDE.md) |

## Out of scope (v1)

Built-in libretro emulation, Steam depot downloading, social features, and
Android-hardware features (fan/LED/dual-screen) are deferred — see the project plan.

## License & attribution

**GPL-3.0.** As a derivative of the GPL-3.0-licensed Argosy Launcher, RomMCart is
licensed under the GNU General Public License v3.0. See [LICENSE](LICENSE).

Built for [RomM](https://github.com/rommapp/romm); ported from
[Argosy Launcher](https://github.com/rommapp/argosy-launcher).
