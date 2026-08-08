# Emulator Paths & Vendored Data

Where RomMCart decides a game's saves, states and BIOS actually live, and where the world knowledge behind
that comes from. Read this before touching anything that resolves an emulator directory.

Two halves, deliberately separate:

1. **Resolution** — reading the user's real `retroarch.cfg` and doing RetroArch's own directory math.
   Ours, OS-agnostic in the parsing and per-OS only in the defaults.
2. **Vendored data** — firmware byte identities and per-core save rule cards, taken from
   [emu-atlas](https://github.com/danielcopper/emu-atlas) (MIT) and checked into
   `core/src/main/resources/atlas/`.

## Why we do not depend on emu-atlas

A contributor suggested emu-atlas as a source of third-party emulator folder mapping. It cannot serve
that role here, for reasons worth recording so the question doesn't get re-opened from scratch:

- **It contains no Windows or macOS path knowledge.** `atlas/installations.py` (159 KB) has 11 hardcoded
  paths, all Linux — `/var/config/retroarch/config`, `/var/lib/flatpak/app/…`, `.config`, `.local`. Its
  four installation handles are RetroDECK, EmuDeck, Flatpak RetroArch and native XDG. RomMCart is
  Windows-first.
- **It is deliberately not a path table.** Its stated design principle is *"Static lists are the trap…
  Placements are templates, not paths."* There is no per-OS folder mapping in it to import.
- It is a Python library, not on PyPI, and standalone-emulator support is roadmap item #4 ("22 runners,
  0 audited") — our [`StandaloneSaveConventions`](../core/src/main/kotlin/dev/rommcart/core/savesync/StandaloneSaveConventions.kt)
  currently covers more.

What *is* worth taking is the OS-independent part, in two forms — a **ported algorithm** and **vendored
data files**. Neither is a runtime dependency.

---

## Part 1 — Resolving a RetroArch directory

### The parser

[`RetroArchConfig`](../core/src/main/kotlin/dev/rommcart/core/emulator/RetroArchConfig.kt) implements
RetroArch's own `config_file.c` grammar rather than splitting on the first `=`. The edges that matter,
each one a way a naive reader produces a path the emulator never writes to:

| Case | What RetroArch does |
|------|---------------------|
| `savefile_directory="/x"` (tight against `=`) | **Drops the line.** `=` is a graph character, so the key run swallows it and no `=` follows. |
| A key repeated twice | **First wins**, not last. |
| `savefile_directory = /mnt/my saves` (unquoted) | Value ends at the first non-graph char → `/mnt/my`. |
| `system_directory = "/mnt/c#sharp"` | The `#` is inside a literal; not a comment. |
| A NUL byte mid-file | Everything after it is invisible to the parser. |
| `sort_savefiles_by_content_enable` vs `sort_savefiles_enable` | Distinct keys. The old prefix match read the wrong one. |
| `"TRUE"` / `"yes"` | **Not booleans.** The setting keeps its previous value; this is not `false`. |

Directory values have three spellings of "unset" — absent, blank, and the literal `default`
(case-sensitive) — all of which mean *the platform default*, never the ROM's folder.

**The `:` prefix is ours to expand.** A value starting with `:` is relative to the running RetroArch
executable's directory, and it is the stock spelling in Windows-portable installs. emu-atlas detects it
and deliberately declines to expand it, returning `app-relative-path-unexpanded`, because a library handed
only a filesystem cannot know which binary will run. We can: `EmulatorDetector` resolved it and
`Emulator.executablePath` persists it. Without an executable we return null and fall back rather than
treat `:\saves` as a literal relative path.

`~` expands for the `~` and `~/` spellings only. Upstream's `in_path += 2` runs unconditionally and turns
`~foo` into `<home>/oo`; that is a bug, not a directory, so we leave such values alone.

### The precedence ladder

[`RetroArchCoreFolders.saveRoot`](../core/src/main/kotlin/dev/rommcart/core/emulator/RetroArchCoreFolders.kt)
then `applySorting`. First hit wins; **never skip a tier by guessing**:

1. The user's manual Settings override.
2. `savefiles_in_content_dir` → the ROM's own directory, overriding every path key.
3. `savefile_directory` from the cfg, if it resolves to a usable absolute path.
4. The per-OS platform default (`platformDefaultRoot`).

Then both sorting stages run **regardless of how the root was selected**, in RetroArch's order
(`runloop.c:8822-8841`):

5. Append the content-directory *name* if `sort_savefiles_by_content_enable`.
6. Append the core's `corename` if `sort_savefiles_enable`.

States take the same ladder through `savestate_directory` / `sort_savestates_enable`; `system_directory`
takes tiers 1–4.

**Step 6 is not the core id.** RetroArch writes to the core's `corename` — `pcsx_rearmed` saves into
`PCSX-ReARMed` — read from `<coreId>_libretro.info`. A stage whose input is unknown (a core whose `.info`
was never downloaded) is **skipped, not filled with a placeholder**.

### What is still per-OS

Reading the config is OS-agnostic; three things are not, and the first is the common case:

- **Tier 4.** A stock install sets none of these keys, so the answer is RetroArch's per-OS default. emu-atlas
  has values only for Linux (`platform_unix.c:2133-2134`); Windows and macOS are ours.
- **Anchoring.** Finding the cfg runs off executable/cores-dir discovery — on macOS the cores live outside
  the `.app` bundle entirely (see [`MacAppBundle`](../core/src/main/kotlin/dev/rommcart/core/emulator/MacAppBundle.kt)).
- **`:` expansion**, which needs the executable's directory.

### Rules that hold across the subsystem

**Fail toward the old behaviour, not toward a guess.** The failure modes are asymmetric: looking in the
wrong folder is visible and harmless (the user sees an empty list); writing a save to a confidently wrong
absolute path is neither. So a missing, unreadable, or unresolvable config drops to tier 4 rather than
emitting a computed path.

**The layout cache is keyed on the config's mtime and size.** These values drive *writes*, so serving a
stale root after the user flips a setting mid-session would land every later save in the wrong folder
until restart. The `corename` / `.info` caches are keyed on path alone — those really are static.

**A single stored column cannot hold a per-game answer.** Tiers 2 and 5 make the directory a function of
*which ROM is running*. `Emulator.savesDir` therefore stores the **root** (tiers 1–4) and
[`RetroArchSaveHandler`](../core/src/main/kotlin/dev/rommcart/core/savesync/SaveHandlers.kt) computes the
per-game leaf (tiers 5–6) at call time. emu-atlas answers this with templates carrying `<content_dir>`
holes; we are better placed, because we control ROM layout (`{roms}/{platform}/{title}/`) and can fill
them. Where the root genuinely is per-game, the Settings row **says so** instead of showing a path saves
do not go to.

**Writes go to one directory; reads scan every candidate.** A user who enabled a sort setting last week
still has last month's saves lying flat, so `findLocal` walks both sorting stages, each partial, and the
bare root.

### How a corrected resolution reaches existing installs

`Emulator.dirsUserEdited` decides whether auto-detection may refresh the directory columns:

- [`EmulatorDao.upsert`](../core/src/main/kotlin/dev/rommcart/core/db/Daos.kt) (the Settings edit dialog,
  its only caller) sets the flag **in SQL, not from the model** — reaching that method *is* the user
  editing paths, so a later caller cannot forget to mark the row.
- `upsertDetected` (boot scan + Rescan) refreshes directories where the flag is unset and skips them where
  it is set, using `COALESCE(excluded.X, X)` so a scan that resolves nothing does not blank stored paths.

Both directions are load-bearing. Detection that never refreshes cannot deliver a fix to anyone who
already ran an older build; detection that always refreshes wipes the manual correction that is a user's
only recourse when our resolution is wrong. `EmulatorDaoTest` covers both.

The migration column defaults to `0` on pre-existing rows, deliberately: those hold directories from an
older detection that never read `retroarch.cfg`, so the next scan corrects them. A user who hand-edited an
auto-detected emulator *before* the column existed loses that edit once — the old schema kept no record
distinguishing it from detection's own output.

---

## Part 2 — Vendored atlas data

Lives in `core/src/main/resources/atlas/`, loaded off the classpath by
[`AtlasData`](../core/src/main/kotlin/dev/rommcart/core/emulator/atlas/AtlasData.kt):

| File | What it is |
|------|-----------|
| `firmware_hashes.json` | 388 firmware identities (md5 / sha1 / size), generated upstream from libretro-database's `System.dat`. |
| `core_oddities.json` | Rule cards for cores whose save behaviour deviates from the standard rule (flycast, opera, pcsx2). |
| `PROVENANCE.json` | Upstream commit, declared schema versions, entry counts, sync date. |
| `LICENSE-emu-atlas.txt` | MIT notice, vendored verbatim. This repo is GPL-3.0; MIT is compatible inbound only while the notice travels with the copy. |

**Never hand-edit these files.** Refresh them with the script below.

Loading is **fail-closed on schema**: an upstream version `AtlasData` has not been taught to read throws
rather than degrading, because a firmware table that silently stops verifying looks exactly like one that
verifies everything.

### Rule cards state the key, never the value

A card says *which live config option governs* a core and what its values mean; the current value is
always read off the machine. That boundary is the whole point — a card carrying the value would be a
static list going stale. Cards also carry hole tokens: we fill `<rom_stem>` from the ROM and can never
fill `<save_id>` (a serial the emulator reads out of the ROM itself), so a file set still carrying a hole
is reported as **unknown rather than guessed** — a guessed save filename is a save silently not synced.

### Refreshing

```bash
python3 scripts/sync_atlas_data.py                 # the pinned ref
python3 scripts/sync_atlas_data.py --ref <sha|tag> # something else
```

The script downloads the pinned tarball, validates the declared schema versions, re-serializes the JSON
(so a formatting-only upstream change is not a diff), and rewrites `PROVENANCE.json`.

[`.github/workflows/atlas-sync.yml`](../.github/workflows/atlas-sync.yml) runs it weekly plus on demand,
then runs `:core:test` **before** opening a PR — `AtlasDataTest` is the gate that stops a breaking
upstream change from landing as a routine data bump. Release builds read only checked-in files, so
`release.yml` gains no network dependency.

**The pin is a commit, not a tag, on purpose.** emu-atlas's only release (v0.1.0) predates its firmware
rework and ships the older `bios_registry.json`, which upstream's own roadmap records as wrong in both
directions. The corrected table exists only on `main`. A commit sha is as immutable as a tag, so move to a
tag once upstream cuts one containing the data.

### Firmware verification and placement

[`FirmwareVerifier`](../core/src/main/kotlin/dev/rommcart/core/download/FirmwareVerifier.kt) returns
**four verdicts, not a boolean** — emu-atlas removed exactly such a boolean from its own API after it
collapsed "unknown" into "not required" into a green light:

| Verdict | Meaning |
|---------|---------|
| `VERIFIED` | Bytes match a published identity. |
| `MISMATCH` | Bytes are comparable to a published identity and do not match. |
| `UNCHECKED` | No verdict reached — the file isn't there, or hashing wasn't asked for. |
| `UNKNOWN` | No verdict possible — nothing published for this name, or its identity isn't comparable. |

Container formats (`.zip`, `.pk3`, `.7z`) are **non-comparable**: a MAME romset's whole-file hash changes
with romset version and merge mode while the file stays correct. `neogeo.zip` is the case that matters —
it is mandatory, and calling a good copy "corrupt" sends users chasing a file they cannot fix. Upstream's
real fix is a per-entry identity-kind field it has not shipped; a hand-maintained file list here would
drift against every core release, so we read the extension.

RomM already verifies what it knows about (`Firmware.isVerified`); this covers side-loaded files and files
the server has no hash for. `checkAgainst(file, identity)` is split out from `check(file, name)` so
RomM-supplied hashes get the same four-state verdict.

[`FirmwareInstaller`](../core/src/main/kotlin/dev/rommcart/core/download/FirmwareInstaller.kt) then puts
files where an emulator will actually read them. The app's BIOS folder is a **store, not a location any
emulator looks at** — until this existed, `Emulator.systemDir` was detected, stored and editable in
Settings but read by nothing, so a user could download every BIOS a platform needed and still have no game
boot. Files are **copied, never moved**, so several installs can each hold a copy and the store survives an
emulator being uninstalled. It runs after each firmware download and is idempotent.

---

## Testing

| Test | Covers |
|------|--------|
| `RetroArchConfigTest` | The `config_file.c` grammar, `:`/`~` expansion, the unset spellings. |
| `RetroArchCoreFoldersTest` | Config discovery across install layouts, the ladder, both sort stages, cache invalidation, `corename`. |
| `EmulatorDaoTest` | The `dirsUserEdited` refresh rule, both directions. |
| `AtlasDataTest` | Vendored files load at the expected schema; the gate the sync workflow relies on. |
| `FirmwareVerifierTest` | All four verdicts, including non-comparable containers. |

```bash
./gradlew :core:test --tests "dev.rommcart.core.emulator.*"
```

**What unit tests cannot cover**, and needs a real RetroArch install:

- A custom `savefile_directory` reaching the Settings field after a rescan.
- Both sort settings on: a save landing at `<root>/<rom folder>/<corename>/`.
- `savefiles_in_content_dir`: a save landing beside the ROM.
- **Windows portable only** — `savefile_directory = ":\saves"` resolving against the executable's
  directory. This is the case emu-atlas declines to answer and the one most Windows users are in.
- **The regression that matters most** — on a stock install that has never had a directory setting
  touched, resolution must be identical to before this subsystem existed. The whole ladder collapses to
  tier 4 there, which is the majority case and the one most easily broken by the tiers above it.
