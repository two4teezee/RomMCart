# Building & Testing RomMCart

This guide covers prerequisites, building, running, automated tests, manual
testing (with and without a RomM server), and packaging.

## 1. Prerequisites

- **JDK 21** (Temurin/OpenJDK recommended). Verify with `java -version`.
- No separate Gradle install needed — the wrapper (`gradlew` / `gradlew.bat`)
  downloads Gradle 8.9 automatically.
- **Windows MSI packaging** additionally needs the WiX Toolset. The Compose
  Gradle plugin auto-downloads WiX 3.11 on first `packageMsi`, so you usually
  don't need to install it manually.

### JDK setup

The build must be able to find a JDK 21:

- **Recommended:** set `JAVA_HOME` to your JDK 21 install and add `%JAVA_HOME%\bin`
  to `PATH`.

  PowerShell (current session only):
  ```powershell
  $env:JAVA_HOME = "C:\path\to\jdk-21"
  $env:Path = "$env:JAVA_HOME\bin;$env:Path"
  ```

- `gradle.properties` currently pins a local dev JDK via
  `org.gradle.java.home`. On a different machine, either update that path or
  remove the line and rely on `JAVA_HOME`. CI should set `JAVA_HOME` and can
  override with `-Dorg.gradle.java.home=...` if needed.

> `gradlew.bat` itself needs a `java` on `PATH` (or `JAVA_HOME`) to launch —
> `org.gradle.java.home` only affects the build JVM, not the launcher. As a
> convenience, `gradlew.bat` falls back to a bundled JDK at `.tools\jdk\jdk-*`
> (gitignored) when `JAVA_HOME` is unset, so `.\gradlew.bat` works out of the box
> on a machine that has one there. Drop a JDK 21 in `.tools\jdk\` (or set
> `JAVA_HOME`) if you hit "JAVA_HOME is not set…". Note this fallback lives in the
> wrapper script, so re-running `gradle wrapper` would overwrite it.

## 2. Common commands

Run these from the repository root.

| Task | Command |
|------|---------|
| Compile everything | `./gradlew compileKotlin` |
| Compile core only | `./gradlew :core:compileKotlin` |
| Compile desktop only | `./gradlew :desktop:compileKotlin` |
| Run the app | `./gradlew :desktop:run` |
| Run unit tests | `./gradlew :core:test` |
| Full check (compile + tests) | `./gradlew check` |
| Clean | `./gradlew clean` |
| Refresh vendored emu-atlas data | `python3 scripts/sync_atlas_data.py` |

On Windows use `.\gradlew.bat` instead of `./gradlew`.

## 3. Automated tests

Unit tests live in `core/src/test/kotlin/` and use `kotlin.test` + JUnit.

```bash
./gradlew :core:test
```

Current coverage:

- `RomMCapabilitiesTest` — server version feature-gating (4.7 / 4.8 / 4.9 / 5.0,
  including pre-release tags like `5.0.0-alpha.2`).
- `TextUtilsTest` — search normalization, sort-title article stripping, year
  extraction.
- `DatabaseTest` — in-memory SQLite round-trips: platform/game upsert idempotency,
  search, per-platform ROM id tracking, and per-platform deletion.
- `RetroArchConfigTest` / `RetroArchCoreFoldersTest` — RetroArch's `config_file.c`
  grammar and the save-directory precedence ladder. See
  [docs/emulator-paths.md](docs/emulator-paths.md).
- `EmulatorDaoTest` — whether auto-detection may refresh a row's directory columns.
- `AtlasDataTest` / `FirmwareVerifierTest` — the vendored emu-atlas data and the
  four-state BIOS verdicts.

An HTML report is written to `core/build/reports/tests/test/index.html`.

The database layer is fully testable headlessly via `Database.openInMemory()`,
so you can add DAO/sync tests without touching the filesystem or a real server.

## 4. Running the app

```bash
./gradlew :desktop:run
```

The window opens at 1440x900. The app also installs a **system tray** icon;
closing the window keeps it running in the tray (so downloads/sync continue).
Use the tray's **Quit** to fully exit. A **single-instance guard** (loopback
socket on port 47599) prevents a second copy from launching.

### Where app data lives

| Data | Windows | macOS | Linux |
|------|---------|-------|-------|
| DB + settings | `%APPDATA%\RomMCart` | `~/Library/Application Support/RomMCart` | `~/.local/share/rommcart` |
| Image cache | `%LOCALAPPDATA%\RomMCart\cache` | `~/Library/Caches/RomMCart` | `~/.cache/rommcart` |
| ROMs (default) | `%USERPROFILE%\RomMCart\roms` | `~/RomMCart/roms` | `~/RomMCart/roms` |
| BIOS (default) | `%USERPROFILE%\RomMCart\bios` | `~/RomMCart/bios` | `~/RomMCart/bios` |

### Starting from a clean slate

Rebuilding the app does **not** clear your data — it lives in the user-profile
directories above, not in `build/`. To reset:

```bash
# Reset app state (DB + settings + image cache); keeps downloaded ROMs
./gradlew resetData

# Full wipe, including downloaded ROMs/BIOS
./gradlew resetData -Pall
```

Quit the app first (check the system tray). You can also just delete the DB +
settings directory manually. On Windows:

```powershell
Remove-Item -Recurse -Force "$env:APPDATA\RomMCart" -ErrorAction SilentlyContinue
```

## 5. Manual testing

### A. Offline / no server

The First-Run wizard requires a server connection to get through — there is no
offline skip — so reach the offline state by completing setup against a server
once (section B), then relaunching with the server stopped or unreachable.

1. `./gradlew :desktop:run` with the server down.
2. You should land on Home with an "Offline" badge. Navigation, Settings, theme
   switching, and Quick Menu (press **F**) / Quick Settings (press **G**) all
   work without a server.

Keyboard controls: arrow keys move focus, **Enter/Space** confirm,
**Esc/Backspace** back, **F** = Quick Menu, **G** = Quick Settings. Plug in an
Xbox/DualShock-style controller for gamepad navigation (D-pad/stick, A, B,
LB/RB to switch sections, L3/R3 for the overlays).

### B. Against a RomM server (full flow)

You need a reachable RomM instance. To spin one up locally, follow the RomM
docker instructions (see the cloned `../romm` repo or
<https://github.com/rommapp/romm>). Then:

1. Launch the app and, in the First-Run wizard, enter your **Server URL**
   (e.g. `http://localhost:8080`).
2. Authenticate using one of:
   - **Password** — RomM username + password.
   - **Pairing Code** — generate a client token in RomM (User Settings) and
     paste the code.
   - **QR / Device** — RomM 5.0+ only; scan the QR with your phone or open the
     shown URL and enter the code.
3. On success you'll see "Connected" and the wizard advances to the selection
   steps: pick **platforms**, then **collections** → **Sync selected &
   continue**, then let the **emulator scan** run and pick one of the finish
   options — **Open Emulator Settings**, **Open Platform Settings**, or
   **Close & Continue**.
4. Verify:
   - **Home / Library** populate with platforms and games; cover art downloads
     into the image cache and renders.
   - **Search** finds games by title.
   - **Downloads** — open a game → **Download**; watch progress, resume
     (re-launch mid-download), and extraction. Multi-disc titles assemble an
     `.m3u`.
   - **Launch** — with an emulator installed (see below), open a downloaded game
     → **Play**. A disc picker appears for multi-disc games lacking an `.m3u`.
   - **Save sync** — after playing, saves reconcile with the server; conflicts
     appear on the Save Sync screen with Keep Local / Keep Server actions.
   - **Achievements** — for RA-matched games, the Achievements tab lists
     definitions and earned state.

### C. Emulator launching

1. Install at least one supported emulator (RetroArch is the most broadly
   useful; also Dolphin, PCSX2, DuckStation, PPSSPP, etc.).
2. Settings → **Emulators** → **Rescan**. Detected emulators are listed with
   their paths; platform assignments show the chosen standalone emulator or
   RetroArch core.
3. Launch a downloaded game. On exit, a play session is recorded (and uploaded
   to RomM ≥ 4.9).

If no emulator is found for a platform, launching shows a "No emulator
configured" dialog linking to Settings.

**Save directories** are read from the emulator's own config, so they need
exercising against a real RetroArch — unit tests cannot reach this:

1. In RetroArch, set a custom **Saves** directory. Relaunch RomMCart (detection
   runs on boot) and check Settings → RetroArch shows your path.
2. Enable **Sort saves into folders by core** and **Sort saves by content**, then
   reopen the emulator's edit dialog — a note under the field states the layout.
   Save in-game and confirm the file lands at `<root>/<rom folder>/<corename>/`.
3. Enable **Save files in content directory** and confirm saves appear beside the
   ROM.
4. Type a path into the Saves field, save, and relaunch — a manual correction
   must survive detection.
5. On a stock install that has never had a directory setting touched, resolution
   must be unchanged from before. That is the majority case.
6. **Windows portable only:** confirm `savefile_directory = ":\saves"` resolves
   against the executable's folder rather than being treated as a literal path.

Game detail → **Save Data** → **Open Local Folder** reveals the resolved folder
for whichever of Saves/States is selected — the quickest way to see what the
ladder decided.

### D. Fresh-install reset

To retest onboarding (First-Run wizard, first sync) from a clean slate, wipe the
local instance with the helper script. **Quit the app first** (tray → Quit) — the
script refuses to run while it's open.

```powershell
# Preview what would be deleted (nothing is touched):
.\scripts\reset-instance.ps1 -WhatIf

# Reset app state (database, settings.json, image cache); keeps downloaded ROMs/BIOS:
.\scripts\reset-instance.ps1

# Full wipe including downloaded ROMs + BIOS, no prompt:
.\scripts\reset-instance.ps1 -IncludeLibrary -Force
```

It resolves the same locations as
[`AppPaths`](core/src/main/kotlin/dev/rommcart/core/util/AppPaths.kt) — the app
data dir (`%APPDATA%\RomMCart`), the cache (`%LOCALAPPDATA%\RomMCart\cache`), and
any custom ROM/BIOS/image paths recorded in `settings.json`. After it runs, the
next launch starts at the First-Run wizard. (Windows only.)

## 6. Packaging

```bash
# Self-contained app image (bundled JRE, no installer, no WiX needed)
./gradlew :desktop:createDistributable
# -> desktop/build/compose/binaries/main/app/RomMCart/

# Windows installer (auto-downloads WiX on first run)
./gradlew :desktop:packageMsi
# -> desktop/build/compose/binaries/main/msi/RomMCart-<version>.msi

# macOS / Linux (run on the respective OS)
./gradlew :desktop:packageDmg
./gradlew :desktop:packageDeb
```

### Release assets and in-app update

CI publishes each installer as `RomMCart-<version>-<os>-<arch>.<ext>` plus a `SHA256SUMS.txt`. That
naming is a **contract**: Settings → About matches release assets by the `-<os>-<arch>.<ext>` suffix
to offer an in-app update, and refuses to install anything whose hash isn't in the manifest. If you
change the naming in [release.yml](.github/workflows/release.yml), change `PlatformTarget` with it.

Two things that are easy to break:

- **`-PpackageVersion` must strictly increase between releases.** CI passes `1.0.<run_number>`; it is
  deliberately unrelated to the tag. Deriving it from the tag would map `0.1-beta.1` and `0.1-beta.2`
  to the same MSI ProductVersion, and Windows then refuses the major upgrade — silently breaking
  in-app updates for every Windows user. The version users see comes from `-PappVersion`.
- **Nothing is code-signed.** The checksum protects against corrupted or tampered downloads, not
  against a compromised release pipeline. macOS in-app update works unsigned only because the app
  downloads the DMG itself, so `com.apple.quarantine` is never attached and Gatekeeper doesn't gate
  it. For real signing (Apple Developer ID + notarization, Windows Authenticode) with delta updates
  across all three OSes, consider [Hydraulic Conveyor](https://conveyor.hydraulic.dev/).

To exercise the update flow without cutting real releases, set `ROMMCART_UPDATE_REPO=<owner>/<fork>`
and publish two test releases there.

## 7. Troubleshooting

| Symptom | Fix |
|---------|-----|
| `JAVA_HOME is not set and no 'java' command could be found` | Add a JDK 21 `bin` to `PATH` or set `JAVA_HOME` (see §1). |
| `packageMsi` fails needing WiX | Let the `downloadWix` task complete (needs internet), or install the WiX Toolset manually. |
| Second launch does nothing | A single instance is already running; check the system tray. |
| Cover art not showing | Ensure the server is reachable and a library sync completed; images cache lazily after sync. |
| Gamepad not detected | Confirm the controller works in the OS; Jamepad uses SDL under the hood. Restart the app after connecting. |
| Stuck Gradle daemon | `./gradlew --stop`. |
