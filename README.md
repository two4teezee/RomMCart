<div align="center">

<img src="desktop/packaging/RomMCart.png" alt="RomMCart" width="128" />

# RomMCart

![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)
![Compose Desktop](https://img.shields.io/badge/Compose%20Desktop-1.8-4285F4?logo=jetpackcompose&logoColor=white)
![JDK](https://img.shields.io/badge/JDK-21-orange?logo=openjdk&logoColor=white)
![Platforms](https://img.shields.io/badge/Windows%20·%20macOS%20·%20Linux-lightgrey)
![License](https://img.shields.io/badge/License-GPL--3.0-blue)

**A desktop client for [RomM](https://github.com/rommapp/romm) — sync, download, and play your ROM library on Windows, macOS, and Linux.**

</div>

## Overview
RomMCart is a desktop client for your [RomM](https://github.com/rommapp/romm) server. Similar to other existing projects, it reuses and draws inspiration from [Argosy Launcher](https://github.com/rommapp/argosy-launcher)'s many features while replacing  Android-specific pieces with desktop equivalents. RomMCart is designed to be driven equally well by mouse & keyboard or gamepad, and is deployable to Windows, macOS and Linux.

While RomMCart is intended to streamline all interactions with your RomM instance, the UI always reads a local SQLite database so browsing, launching, and settings work with no server in sight; server actions degrade gracefully behind an offline badge when required.

## Preview

<div align="center">

<img src="https://github.com/user-attachments/assets/dba6a970-8439-4cc7-a80e-f365b255c72e" alt="RomMCart" />

</div>

## Features
- RomM connectivity with version detection and refresh-token support:
    - Paginated library sync — platforms, ROMs, collections, firmware, and more.
    - Persistent and configurable download queue with resumable workers.
    - Archive extraction, zip-as-ROM passthrough, and automatic local assembly for multi-disc games.
    - Bidirectional save sync using RomM's API, with multi-device conflict
      detection — another device's newer save is never silently replaced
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
To start using RomMCart, simply download the right release for your OS, install it and follow the setup prompts. That's it!

## Supported Emulators

RomMCart auto-detects these on startup (and on **Settings → Emulators → Rescan**) by probing the usual install locations for your OS plus your `PATH` — Program Files / LocalAppData / common portable roots on Windows, `/Applications` and Homebrew on macOS, and `/usr/bin`, `~/.local/bin`, and Flatpak exports on Linux. Anything not found automatically can be pointed at manually in Settings. For instance, if you used a portable installation for any given emulator, you'll have to add it manually.

| Emulator | Systems |
|----------|---------|
| [RetroArch](https://www.retroarch.com/) | Universal — any system with a libretro core (see the default cores below) |
| [Dolphin](https://dolphin-emu.org/) | GameCube · Wii |
| [PCSX2](https://pcsx2.net/) | PlayStation 2 |
| [DuckStation](https://www.duckstation.org/) | PlayStation |
| [PPSSPP](https://www.ppsspp.org/) | PSP |
| [RPCS3](https://rpcs3.net/) | PlayStation 3 |
| [Ryujinx](https://ryujinx.app/) | Nintendo Switch |
| [melonDS](https://melonds.kuribo64.net/) | Nintendo DS |
| [mGBA](https://mgba.io/) | Game Boy · Game Boy Color · Game Boy Advance |
| [Flycast](https://github.com/flyinghead/flycast) | Dreamcast · NAOMI · Atomiswave |
| [Cemu](https://cemu.info/) | Wii U |
| [xemu](https://xemu.app/) | Xbox |
| [ares](https://ares-emu.net/) | NES · SNES · Nintendo 64 · Genesis/Mega Drive · Master System · Game Gear |

When a platform has no explicit assignment, RomMCart prefers an installed standalone emulator that handles it, then falls back to RetroArch. Assignments and per-game overrides are configurable in Settings.

<details>
<summary><b>Default RetroArch cores per platform</b></summary>

These are the suggested cores when RetroArch is the chosen emulator; each is overridable per platform and per game.

| Platform | Core | Platform | Core |
|----------|------|----------|------|
| NES | `nestopia` | Dreamcast | `flycast` |
| SNES | `snes9x` | PC Engine / TurboGrafx-16 | `mednafen_pce` |
| Nintendo 64 | `mupen64plus_next` | Neo Geo | `fbneo` |
| Game Boy / Color | `gambatte` | Arcade | `fbneo` |
| Game Boy Advance | `mgba` | MAME | `mame` |
| Nintendo DS | `melonds` | Atari 2600 | `stella` |
| Genesis / Mega Drive | `genesis_plus_gx` | Atari 7800 | `prosystem` |
| Master System | `genesis_plus_gx` | Atari Lynx | `handy` |
| Game Gear | `genesis_plus_gx` | WonderSwan | `mednafen_wswan` |
| Saturn | `mednafen_saturn` | Neo Geo Pocket | `mednafen_ngp` |
| PlayStation | `swanstation` | 3DO | `opera` |
| PSP | `ppsspp` | ColecoVision / MSX | `bluemsx` |
| | | Commodore 64 | `vice_x64` |
| | | Amiga | `puae` |

</details>

## Contributing
Contributions are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md) for setup, conventions, and the PR process.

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