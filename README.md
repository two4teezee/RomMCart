<div align="center">

<img src=".\desktop\packaging\RomMCart.png" alt="RomMCart" width="128" />

# RomMCart

![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)
![Compose Desktop](https://img.shields.io/badge/Compose%20Desktop-1.8-4285F4?logo=jetpackcompose&logoColor=white)
![JDK](https://img.shields.io/badge/JDK-21-orange?logo=openjdk&logoColor=white)
![Platforms](https://img.shields.io/badge/Windows%20·%20macOS%20·%20Linux-lightgrey)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)

**A desktop client for [RomM](https://github.com/rommapp/romm) — sync, download, and play your ROM library on Windows, macOS, and Linux.**

</div>

## Overview
RomMCart is a desktop client for your [RomM](https://github.com/rommapp/romm) server. It reuses and draws inspiration from [Argosy Launcher](https://github.com/rommapp/argosy-launcher)'s many features while replacing  Android-specific pieces with desktop equivalents, and is designed to be driven equally well by mouse, keyboard, or gamepad.

While RomMCart is intended to streamline all interactions with your RomM instance, the UI always reads a local SQLite database so browsing, launching, and settings work with no server in sight; server actions degrade gracefully behind an offline badge when required.

## Features

- RomM connectivity with version detection and refresh-token support:
    - Paginated library sync — platforms, ROMs, collections, firmware, and more.
    - Persistent and configurable download queue with resumable workers.
    - Archive extraction, zip-as-ROM passthrough, and automatic local assembly for multi-disc games.
    - Bidirectional save sync using RomM's API
    - Media viewer and RetroAchievements
- Emulator auto-detection (RetroArch, Dolphin, PCSX2, DuckStation, PPSSPP, RPCS3, Ryujinx, melonDS, mGBA, Flycast, Cemu, xemu, ares…), as well as per-platform/per-game assignment/configurations.
- Unified mouse/keyboard/gamepad input, modality-aware focus, spatial navigation.
- Runs in the system tray so downloads and sync continue with the window closed.
- Customizable look with theme (system/light/dark), custom highlight color, focus glow, and box-art inner shadow, and more.
- Collection of home screen and game widgets that can displayed or hidden according to user preference.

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

## Installation
To start using RomMCart, check out the Quick Start Guide in the docs. You can downloaded the latest release here.

## Supported Emulators


## Contributing
To contribute to RomMCart, please check CONTRIBUTING.md.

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

## License & attribution

**GPL-3.0.** As a derivative of the GPL-3.0-licensed Argosy Launcher, RomMCart is licensed under the GNU General Public License v3.0. See [LICENSE](LICENSE).

Built for [RomM](https://github.com/rommapp/romm); ported from [Argosy Launcher](https://github.com/rommapp/argosy-launcher).