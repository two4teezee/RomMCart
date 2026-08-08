# RomMCart — Developer Documentation

Reference docs for working on RomMCart, a Kotlin + Compose Multiplatform (JVM
desktop) client for a [RomM](https://github.com/rommapp/romm) game-library
server. Windows-first, with macOS/Linux behind adapter seams. Ported from the
Android [Argosy Launcher](https://github.com/rommapp/argosy-launcher).

Start here, then jump to whichever document matches what you're doing.

| Document | Read it when you need to… |
|----------|---------------------------|
| [architecture.md](architecture.md) | Understand the big picture: modules, DI, `AppState`, offline-first data flow, threading rules. |
| [codebase-map.md](codebase-map.md) | Find the file that owns a feature. A file-by-file "where does X live" index. |
| [design-system.md](design-system.md) | Build or restyle any UI. Tokens, semantic colors, radii, shared components, focus/input chrome, and the standardization conventions to follow. |
| [widgets.md](widgets.md) | Create a Home-screen widget: the `HomeWidget` interface, sizing, the shared card/button frame, and how a widget reads data. |
| [core-services.md](core-services.md) | Touch sync, downloads, save-sync, emulator launching, achievements, or the background scheduler. |
| [data-and-api.md](data-and-api.md) | Change the DB schema, a DAO/model, the RomM API client, auth flows, or server-version gating. |
| [emulator-paths.md](emulator-paths.md) | Touch how a save/state/BIOS directory is resolved, or the emu-atlas data vendored into `:core`'s resources. |

Build, test, and packaging commands live in [../BUILD.md](../BUILD.md); the
feature overview and cross-platform notes are in [../README.md](../README.md);
repo-wide guidance for AI agents is in [../CLAUDE.md](../CLAUDE.md).

## The 60-second model

- **Two Gradle modules.** `:core` is pure Kotlin/JVM (no Compose, headless-testable)
  and holds the RomM API client, SQLite persistence, and every engine.
  `:desktop` is the Compose UI and depends on `:core`.
- **Koin wires everything.** `coreModule` + `desktopModule` are started in
  `Main.kt`. A single app-lifetime `CoroutineScope` (`named("appScope")`) is
  shared so background work outlives any screen.
- **`AppState` is the one UI-facing coordinator.** It owns navigation, exposes
  `StateFlow`s the UI collects, and forwards actions into core engines. Feature
  pattern: *engine/DAO in `:core` → Koin → `AppState` → screen*.
- **Offline-first.** The UI always reads the local SQLite DB. Sync engines pull
  from RomM and write to the DB; the UI observes the DB, never the server.
- **Version-gated.** RomM features are gated by `RomMCapabilities`
  (4.7 / 4.8 / 4.9 / 5.0). Version-dependent code checks a `supports*` flag and
  provides a legacy fallback.
- **Unified input.** Mouse, keyboard, and gamepad collapse into abstract
  `InputEvent`s dispatched through a priority stack; a `ModalityTracker` drives
  focus-chrome visibility.

## Conventions worth internalizing

1. **Never bypass the design tokens.** Colors come from `LocalRomMCartColors`,
   sizes/radii/type from `Tokens`. See [design-system.md](design-system.md).
2. **Screens read state via flows, not by calling engines directly.** Route new
   actions through `AppState`.
3. **Gamepad input must reach Compose on the AWT EDT.** Polling is off-thread;
   dispatch is marshalled with `EventQueue.invokeLater` (`Main.kt`).
4. **The DB is the source of truth for the UI.** Server calls degrade gracefully
   behind an offline badge.
5. **Emulator directories are read from the emulator's own config, not guessed** —
   through one precedence ladder that falls back to the old per-OS default rather
   than emitting a path it isn't sure of. See [emulator-paths.md](emulator-paths.md).
