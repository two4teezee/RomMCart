# Contributing to RomMCart

Thanks for your interest in RomMCart. This document covers how to get set up,
what to read before you write code, and what a good pull request looks like.

RomMCart is a Kotlin + Compose Multiplatform (JVM desktop) client for a
[RomM](https://github.com/rommapp/romm) server, ported from the Android
[Argosy Launcher](https://github.com/rommapp/argosy-launcher). It is Windows-first
with macOS/Linux support behind adapter seams.

## Ways to contribute

- **Bug reports** — open an issue with your OS, RomMCart version, RomM server
  version, and repro steps. Logs and a screenshot help a lot.
- **Feature requests** — open an issue describing the problem you're hitting
  before the solution you have in mind.
- **Code** — bug fixes, emulator support, UI work, tests, docs. For anything
  substantial, open an issue first so we can agree on the approach before you
  spend time on it.
- **Docs** — the [docs/](docs/) tree is as valuable as the code. Fixes and
  clarifications there are always welcome.

## Getting set up

You need **JDK 21**. Gradle is supplied by the wrapper — no separate install.

```bash
git clone https://github.com/two4teezee/RomMCart.git
cd RomMCart
./gradlew :desktop:run          # .\gradlew.bat on Windows
```

If the build can't find a JDK, see [BUILD.md §1](BUILD.md#1-prerequisites).
Note that `gradle.properties` pins `org.gradle.java.home` to a local Windows dev
path — on any other machine, remove that line and rely on `JAVA_HOME`.

[BUILD.md](BUILD.md) is the full reference for building, testing, running,
manual test flows (with and without a server), packaging, and troubleshooting.

Common commands:

| Task | Command |
|------|---------|
| Run the app | `./gradlew :desktop:run` |
| Unit tests | `./gradlew :core:test` |
| Compile + tests | `./gradlew check` |
| Reset local app state | `./gradlew resetData` (add `-Pall` to wipe ROMs too) |
| Kill a stuck daemon | `./gradlew --stop` |

## Read this before writing code

Skimming the docs first will save you a review round-trip. Start at
[docs/README.md](docs/README.md), then read what's relevant:

| Doing… | Read |
|--------|------|
| Anything non-trivial | [docs/architecture.md](docs/architecture.md) — modules, Koin DI, `AppState`, data flow, threading |
| Looking for the file that owns a feature | [docs/codebase-map.md](docs/codebase-map.md) |
| **Any UI work** | [docs/design-system.md](docs/design-system.md) — tokens, colors, components, focus chrome |
| A Home-screen widget | [docs/widgets.md](docs/widgets.md) |
| Sync, downloads, save-sync, emulators, achievements | [docs/core-services.md](docs/core-services.md) |
| DB schema, models, RomM API, auth | [docs/data-and-api.md](docs/data-and-api.md) |

### Conventions that reviews will hold you to

1. **Never bypass the design tokens.** Colors come from `LocalRomMCartColors`;
   sizes, radii, and type come from `Tokens`. No hardcoded hex or dp literals in
   screens.
2. **Screens read state via flows, not by calling engines directly.** The feature
   pattern is *engine/DAO in `:core` → registered in a Koin module → surfaced
   through `AppState` → consumed by a screen*.
3. **The local SQLite DB is the source of truth for the UI.** The UI never reads
   the server directly. Sync engines pull from RomM and write to the DB; server
   actions must degrade gracefully behind the offline badge.
4. **Gamepad input must reach Compose on the AWT EDT.** Polling runs off-thread;
   dispatch is marshalled with `EventQueue.invokeLater`. Driving Compose focus or
   state off-thread corrupts composition.
5. **Gate anything version-dependent.** RomM features are gated through
   `RomMCapabilities` (device API 4.7, device sync 4.8, sync-negotiate /
   play-session / server-hash 4.9, device+QR auth 5.0). Check the relevant
   `supports*` flag and provide a legacy fallback.
6. **Keep OS-specific logic in the seams.** `EmulatorDetector` /
   `EmulatorRegistry`, `SaveHandlers` / `StandaloneSaveConventions`, and
   `AppPaths` are where per-OS differences belong — don't scatter `os.name`
   checks through feature code. When `:core` needs a platform capability it can't
   implement, define an interface in `:core` and supply it from `:desktop` (see
   the Skia-based `ImageReencoder`).

### Vendored data

`core/src/main/resources/atlas/` holds world knowledge vendored from
[emu-atlas](https://github.com/danielcopper/emu-atlas) (MIT): firmware byte identities and per-core save
rule cards. **Never hand-edit those files** — run `python3 scripts/sync_atlas_data.py`, which validates the
declared schema versions and rewrites `PROVENANCE.json`. A weekly workflow does the same and opens a PR.
Background and the reasoning behind the pin: [docs/emulator-paths.md](docs/emulator-paths.md).

### Code style

There's no automated formatter in the build, so match the surrounding code:
official Kotlin style, 4-space indent, explicit types on public API, KDoc on
non-obvious classes and functions. Source files carry no license header — don't
add one.

Where new code belongs:

- **`:core`** — pure Kotlin/JVM, no Compose. Must stay headless-testable.
- **`:desktop`** — Compose UI, theme, input model, tray.

The `argosy-launcher/` and `romm/` directories are cloned upstream repos kept for
reference only. They're gitignored and are not part of the build — consult them
when porting logic, but never edit them or import from them.

## Testing

Tests use `kotlin.test` + JUnit and live in `core/src/test/kotlin/`. Only `:core`
has tests today, and that's where new coverage should go —
`Database.openInMemory()` makes the whole persistence and sync layer testable
with no filesystem and no server.

```bash
./gradlew :core:test
./gradlew :core:test --tests "dev.rommcart.core.api.RomMCapabilitiesTest"
```

The HTML report lands at `core/build/reports/tests/test/index.html`.

Please add tests for logic changes in `:core`. For UI and integration work, run
through the relevant manual flow in
[BUILD.md §5](BUILD.md#5-manual-testing) — at minimum the offline smoke test —
and say in your PR what you exercised.

## Pull requests

1. Branch off `dev` (not `main`). Use a short descriptive branch name.
2. Keep the PR focused on one thing. Unrelated cleanups make review harder;
   split them out.
3. Make sure `./gradlew check` passes before you open it.
4. Describe **what** changed, **why**, and **how you tested it** — including the
   OS you tested on and, if relevant, your RomM server version.
5. Include before/after screenshots or a short clip for any visible UI change.
6. Update the docs in the same PR when you change behavior the docs describe.
7. PRs merge into `dev`; `dev` is merged into `main` for releases.

Releases are cut by pushing a `v*` tag, which triggers
[.github/workflows/release.yml](.github/workflows/release.yml) to build the MSI,
DMG, and DEB installers on separate runners and publish a GitHub Release.

## Reporting security issues

Please don't open a public issue for a security vulnerability. Contact the
maintainer privately so it can be fixed before disclosure.

## License

RomMCart is **GPL-3.0**, as a derivative of the GPL-3.0-licensed Argosy Launcher.
By contributing, you agree that your contributions are licensed under GPL-3.0.
Keep any new files and dependencies compatible with it. See [LICENSE](LICENSE).
