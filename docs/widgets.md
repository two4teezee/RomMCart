# Home Widgets

Home widgets are the compact, self-contained cards in the strip at the top of the
[Home screen](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/HomeScreen.kt)
(random game pick, local/server storage, latest achievement, …). Each is opt-in:
the user turns it on under **Settings › Widgets**. This document is the contract
for building one.

Everything widget-related lives in
[`ui/widgets/`](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/widgets/). The
framework — the `HomeWidget` interface, sizing, the shared frame, the strip
renderer — is in
[`HomeWidget.kt`](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/widgets/HomeWidget.kt);
each widget is its own file next to it.

## The 60-second model

- A widget is an `object` implementing [`HomeWidget`](#the-homewidget-interface).
- You add it to the `AllWidgets` list. That's the entire registration — it then
  appears as a Settings toggle and, when enabled, on Home.
- Its `Content` renders into a fixed slot: `size.units` box-arts wide × one
  half-cover tall. Build on [`WidgetCard`](#the-widget-frame) so it matches the
  rest of the strip.
- It reads data the same way every screen does: **through `AppState`** (a
  `StateFlow` to observe, a function to call) — never by reaching into `:core`
  engines or DAOs directly. See [architecture.md](architecture.md#the-feature-pattern).
- It obeys the [design system](design-system.md): colors from
  `LocalRomMCartColors`, sizes/type from `Tokens`.

## The `HomeWidget` interface

```kotlin
interface HomeWidget {
    val id: String            // stable persistence key (stored in AppSettings.enabledWidgetIds)
    val title: String         // shown in Settings › Widgets
    val description: String   // shown in Settings › Widgets
    val size: WidgetSize
    @Composable fun Content(app: AppState, modifier: Modifier)
}
```

- **`id`** is written into `AppSettings.enabledWidgetIds` to remember that the user
  enabled the widget. **Never change it after release** — doing so silently
  disables the widget for everyone who had it on. Use a short kebab-case string
  (`"local-files"`, `"server-storage"`).
- **`title` / `description`** are the label and helper text in the Settings toggle.
- **`Content`** must render inside the `modifier` it's handed (it carries the fixed
  size — apply it to your root, typically as `WidgetCard(modifier = modifier)`).

## Registration

Add the object to `AllWidgets` in
[`HomeWidget.kt`](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/widgets/HomeWidget.kt):

```kotlin
val AllWidgets: List<HomeWidget> = listOf(
    RandomRecommenderWidget, LocalFilesWidget, ServerStorageWidget, LatestAchievementWidget,
)
```

That is all the wiring there is. `WidgetRow` renders every enabled widget, and the
Settings › Widgets section iterates `AllWidgets` to render a toggle per widget. The
list order is the on-screen order.

New widgets are **off by default** — `AppSettings.enabledWidgetIds`
([`Settings.kt`](../core/src/main/kotlin/dev/rommcart/core/prefs/Settings.kt))
seeds only a small default set. To ship a widget enabled by default, add its `id`
to that default list.

## Sizing

Widgets line up with the box-art rows below them. The unit of width is one
box-art slot:

| Constant | Value | Meaning |
|----------|-------|---------|
| `WidgetUnit` | 150dp | one box-art slot pitch (138dp art + 12dp gap), matches `GameCard` |
| `WidgetGap` | 12dp | inter-widget gap |
| `WidgetHeight` | 112.5dp | half a cover — all widgets are one row tall |

`WidgetSize` is the footprint in slots: `U1` (1), `U2` (2), `U3` (3). A widget's
width is `WidgetUnit * units - WidgetGap` (N box-arts plus the N-1 gaps between
them), computed by `widgetWidth(size)`. Pick the smallest size that fits your
content — `U1` for a couple of stat lines, `U2` when you need box art plus text
(see `RandomRecommenderWidget`).

## The widget frame

Reach for these before hand-rolling a surface; both are in `HomeWidget.kt`.

### `WidgetCard`

The standard translucent glass card. Mirrors
[`GlassPanel`](design-system.md#shared-components) but layers the subtle hover veil
inside the rounded corners, and — when you pass `onClick` — makes the whole card
gamepad/keyboard-focusable with the shared border+glow chrome.

```kotlin
WidgetCard(
    modifier = modifier,                              // the fixed slot size, passed straight through
    onClick = game?.let { { app.openGame(it.id) } },  // optional: makes the card a focusable button
    backdrop = BackdropSource(coverPath = …),         // optional: feed the window backdrop on hover
    containerColor = colors.panel.copy(alpha = 0.4f), // optional fill override
    suppressHighlight = insetButtonHovered,           // see below
) { /* BoxScope content */ }
```

**`suppressHighlight`** solves the nested-button problem: when a widget has its own
inset button (a reroll, refresh, or open-server button), hovering that button
should highlight *it*, not the whole card. Hoist the inset button's
`MutableInteractionSource`, observe its `isHovered()`, and pass that in — the card
then yields its highlight to the button. `RandomRecommenderWidget` is the worked
example.

### `WidgetIconButton`

The small circular icon button for widget insets (reroll, refresh, open-folder,
open-server). Controller/keyboard-focusable with the shared highlight, plus a
subtle mouse-hover veil — the same treatment as every other button. Pass an
`interactionSource` when you need to observe its hover (to drive
`suppressHighlight` above).

```kotlin
WidgetIconButton(Icons.Filled.OpenInBrowser, tooltip = "Open server", size = 26.dp, iconSize = 15.dp) {
    app.openUrl(serverUrl)
}
```

### Shared helpers

`HomeWidget.kt` also exposes small reusable pieces for the storage-style widgets:

- **`StatLine(label, bytes)`** — a label with a right-aligned byte size. A `null`
  size renders as `…` while a value is still being computed.
- **`formatBytes(bytes)`** — human-readable `B / KB / MB / GB / TB`.

Prefer these over re-implementing a stat row. Both `LocalFilesWidget` and
`ServerStorageWidget` use them.

## Reading data

Widgets follow the app's [feature pattern](architecture.md#the-feature-pattern):
they **read state via `AppState` flows and act by calling `AppState` methods.**
Do not inject or call `:core` engines/DAOs from a widget.

- **Reactive data** — collect a flow so the widget updates live (e.g. after a
  sync): `val library by app.library.collectAsState()`,
  `val settings by app.settingsFlow.collectAsState()`.
- **On-demand data** — call an `AppState` function. If it hits the database or the
  filesystem, do it **off the UI thread** inside a `LaunchedEffect` +
  `withContext(Dispatchers.IO)`, and render `null` as a placeholder while it
  computes. Key the effect on whatever should trigger a recompute.
- **Server data** — the app is [offline-first](architecture.md#offline-first-data-flow),
  so prefer the local DB. Only reach the server for something it genuinely doesn't
  hold, via a suspend `AppState` accessor that returns null when offline (e.g.
  `app.fetchServerStats()`). Cache the last good value in widget state, key the
  fetch on `connectionState` so it retries when the connection returns, and keep
  the widget useful offline. `ServerStorageWidget` does this for all-platform size.

```kotlin
val library by app.library.collectAsState()
// Cheap, in-memory: derive straight from the collected state.
val gamesSize = remember(library.allGames) { library.allGames.sumOf { it.fileSizeBytes ?: 0L } }

// A DB read: walk it off-thread, recompute when the library changes.
var biosSize by remember { mutableStateOf<Long?>(null) }
LaunchedEffect(library.allGames) {
    biosSize = null
    withContext(Dispatchers.IO) { biosSize = app.allFirmware().sumOf { it.fileSizeBytes } }
}
```

If a widget needs something `AppState` doesn't yet expose, add the accessor there
(delegating to the relevant engine/DAO) rather than wiring the dependency into the
widget — mirror `AppState.allFirmware()`, which just forwards to `FirmwareDao`.

## Design-system compliance

Widgets are UI, so the [design system](design-system.md) rules apply in full:

- Colors from `LocalRomMCartColors.current`; brand/status hues from `Tokens`. No
  `Color(0x…)` literals.
- Radii, spacing, and type from `Tokens` (`Tokens.FontXs`, `Tokens.RadiusCard`, …).
  No ad-hoc `.dp` corner literals or raw `.sp` font sizes.
- Section labels use the [`Eyebrow`](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/Components.kt)
  composable.
- Interactive elements get focus chrome for free via `WidgetCard(onClick = …)` and
  `WidgetIconButton`; if you hand-roll one, use `focusItem` + `isHighlighted()`
  (not bare focus). See [Focus & input chrome](design-system.md#focus--input-chrome).

## Worked example: the storage widgets

[`LocalFilesWidget`](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/widgets/LocalFilesWidget.kt)
and
[`ServerStorageWidget`](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/widgets/ServerStorageWidget.kt)
are the two smallest, most representative widgets — both `U1` cards with a couple
of `StatLine`s and inset buttons.

- **Local Files** walks the on-disk ROM/BIOS/media folders (off-thread) and shows
  what you've actually downloaded, with per-folder open buttons and a refresh.
- **Server Storage** shows the *server-side* library instead. Its figures **cycle
  every ten seconds** (a `LaunchedEffect` loop flipping a `page` index inside a
  `Crossfade`) between library counts and storage sizes, and a lower-left toggle
  switches the whole widget between only-synced and all-platform scope (its tooltip
  reflects the current scope). A lower-right button opens the configured
  `settings.serverUrl` (rendered only when a server is set). It's the example of a
  widget that reaches past the DB: "all platforms" byte size isn't synced locally,
  so it's fetched from the server via `app.fetchServerStats()` (see
  [Reading data](#reading-data)) and cached in widget state.

Read those two side by side to see the whole pattern: the interface, `WidgetCard`,
`WidgetIconButton`, the shared `StatLine`/`formatBytes` helpers, reactive /
off-thread / network reads, cycling + toggle state, and registration in
`AllWidgets`.

## Checklist

When adding a widget:

- [ ] `object MyWidget : HomeWidget` with a stable, never-reused `id`.
- [ ] Registered in `AllWidgets` (order = on-screen order).
- [ ] Content built on `WidgetCard`, applying the passed-in `modifier` to the root.
- [ ] Smallest `WidgetSize` that fits.
- [ ] Data read through `AppState` flows/methods; any DB/FS work off the UI thread.
- [ ] Colors/sizes/type from `LocalRomMCartColors` + `Tokens`; interactive parts
      carry focus chrome.
- [ ] Built (`./gradlew :desktop:compileKotlin`) and smoke-tested under mouse,
      keyboard, and gamepad.
