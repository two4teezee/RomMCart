# Data & API

How RomMCart persists state locally and talks to a RomM server. The two are deliberately decoupled: the **UI only ever reads the local database**, and the API layer only ever writes *into* that database (through the sync engines). See the [offline-first data flow](architecture.md#offline-first-data-flow).

## Local database

[`Database`](../core/src/main/kotlin/dev/rommcart/core/db/Database.kt) — SQLite via the `sqlite-jdbc` driver.

- **One shared `Connection`, guarded by a single lock.** `read {}` / `write {}` both `synchronized` on it; SQLite serializes writes anyway, and this keeps the DAO layer trivially thread-safe.
- **Pragmas on open:** `journal_mode=WAL`, `foreign_keys=ON`, `synchronous=NORMAL`.
- **Schema** is created and migrated in `migrate()` on open; `SCHEMA_VERSION` tracks it and the `schema_meta` table records the applied version. Migrations are a flat list of additive `ALTER TABLE`s run under `runCatching` on every open — `SCHEMA_VERSION` does **not** gate them, so adding a column means appending to `MIGRATIONS` and nothing else.
- **`openInMemory()`** gives tests a real SQLite DB with no filesystem — the entire persistence + sync layer is headlessly testable this way (see `DatabaseTest`).
- **`remapPathPrefix(table, column, old, new)`** rewrites stored absolute-path prefixes when the user relocates a storage root (used by `StorageManager`).

### Tables

`platforms`, `games`, `game_files`, `collections`, `collection_games`, `firmware`,
`downloads`, `achievements`, `emulators`, `emulator_configs`, `play_sessions`,
`save_sync`, and `schema_meta`.

`emulators` carries two separate provenance flags, easy to confuse: **`manuallyAdded`** marks an emulator
the user added by hand, while **`dirsUserEdited`** marks one whose directory columns the user corrected —
an auto-detected emulator can have hand-edited paths. Only the second gates whether auto-detection may
refresh `coresDir` / `savesDir` / `statesDir` / `systemDir`. See
[emulator-paths.md](emulator-paths.md#how-a-corrected-resolution-reaches-existing-installs).

### DAOs

[`db/Daos.kt`](../core/src/main/kotlin/dev/rommcart/core/db/Daos.kt) holds 11 DAOs, each constructed with the shared `Database` and registered in `coreModule`:

`PlatformDao`, `GameDao`, `GameFileDao`, `CollectionDao`, `FirmwareDao`,
`DownloadDao`, `AchievementDao`, `EmulatorDao`, `EmulatorConfigDao`,
`PlaySessionDao`, `SaveSyncDao`.

Upserts are written to be idempotent (re-sync doesn't duplicate); `GameDao`supports search and per-platform ROM-id tracking / deletion.

## Domain models vs. wire DTOs

Keep these two layers distinct:

- **Domain models** — [`model/Models.kt`](../core/src/main/kotlin/dev/rommcart/core/model/Models.kt). What the app and UI use: `Platform`, `Game`, `GameFile`, `Collection` (`CollectionType`: USER / VIRTUAL / SMART / FAVORITE), `Firmware`, `DownloadItem` (`DownloadKind`, `DownloadStatus`), `Achievement`, `Emulator` (`EmulatorKind`: RETROARCH / STANDALONE; `manuallyAdded` vs `dirsUserEdited`), `EmulatorConfig`, `PlaySession`, `SaveSyncRecord` (`SaveKind`: SAVE / STATE; `SaveSyncStatus`: UNKNOWN / SYNCED / LOCAL_NEWER / SERVER_NEWER / CONFLICT).
- **Wire DTOs** — [`api/RomMModels.kt`](../core/src/main/kotlin/dev/rommcart/core/api/RomMModels.kt). `@Serializable` types matching RomM's JSON exactly. The API/sync layer maps DTOs → domain models before anything reaches the DB or UI. Don't leak DTOs into the UI.

## RomM API client

[`RomMApi`](../core/src/main/kotlin/dev/rommcart/core/api/RomMApi.kt) — a Ktor client (OkHttp engine, kotlinx-serialization) exposing ~47 suspend endpoints across:

- **Auth:** `login`, `refreshToken`, `exchangePairingCode`, `deviceAuthInit` / `deviceAuthToken`, `heartbeat`, `currentUser`.
- **Library:** `getPlatforms`/`getPlatform`, `getRoms`/`getRom`, `updateRomStatus`, `updateRomProps`, ROM notes CRUD, `downloadRomContent` / `downloadRomFileContent`.
- **Stats:** `getStats` — server-wide `RomMStats` (platform/ROM/save/state/screenshot counts + total ROM bytes) across all platforms, independent of what's synced.
- **Collections:** get user/virtual/smart, create/update/delete, add/remove ROMs.
- **Saves & states:** `getSaves`/`getStates`, download/upload/update/delete, `confirmSaveDownloaded`.
- **Devices:** `registerDevice`, `updateDevice`.

Failures throw `RomMApiException(status, message)`. A **refresh-token interceptor** transparently rotates an expired access token using the [`TokenStore`](../core/src/main/kotlin/dev/rommcart/core/api/TokenStore.kt); when the refresh token itself is dead it signals the session owner so the UI can surface `SessionExpired`.

## Connection & session

[`RomMConnection`](../core/src/main/kotlin/dev/rommcart/core/api/RomMConnection.kt) is the session state machine surfaced to the UI as `AppState.connectionState`:

```
Disconnected → Connecting → Connected(user, capabilities)
                          ↘ Failed(reason)
Connected → SessionExpired   (dead refresh token)
```

`Connected` carries the negotiated [`RomMCapabilities`](#server-version-gating). The UI shows an `OfflineBadge` for `Disconnected`/`Failed` and continues to work off the local DB.

### Authentication flows

Three, offered in the First-Run wizard
([`FirstRunScreen`](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/FirstRunScreen.kt)):

1. **Username / password** — standard login.
2. **Pairing code** — a client token generated in RomM's user settings, exchanged for a session.
3. **QR / device auth (RFC 8628)** — RomM 5.0+ only; the app shows a QR (via [`QrCodes`](../desktop/src/main/kotlin/dev/rommcart/desktop/util/QrCodes.kt)) and polls `deviceAuthToken` until the user approves it on another device.

Tokens are persisted through the `TokenStore` backed by settings; the app also registers itself as a device (`registerDevice`) where supported.

## Server-version gating

[`RomMCapabilities`](../core/src/main/kotlin/dev/rommcart/core/api/RomMCapabilities.kt) turns a server version string into feature flags. `from(version)` parses semver including pre-release tags (`5.0.0-alpha.2`, `4.9.1-beta.1`).

| Flag | Min version | Gates |
|------|-------------|-------|
| `supportsDeviceApi` | 4.7 | device endpoints |
| `supportsDeviceSyncMode` | 4.8 | device-scoped sync |
| `supportsSyncNegotiate` | 4.9 | negotiate-based save sync |
| `supportsPlaySessionIngest` | 4.9 | batching play sessions to the server |
| `trustsServerHash` | 4.9 | trusting server-provided save hashes |
| `supportsDeviceAuth` | 5.0 | QR / RFC 8628 device auth |

**Rule:** any code path that hits a version-dependent endpoint must branch on the relevant `supports*` flag and provide a legacy fallback. The canonical example is `SaveSyncEngine`, which uses the negotiate API on ≥ 4.9 and content-hash reconciliation below it. Feature-gating logic is covered by `RomMCapabilitiesTest`.