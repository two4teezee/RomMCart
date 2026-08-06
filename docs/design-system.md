# Design System

RomMCart's visual language is RomM v2's **"glass over dark artwork"**: a near-black base, translucent white surfaces, a purple primary and salmon accent, with blurred cover art as an ambient backdrop. This document is the contract for building any UI in the app.

**Golden rule:** never hardcode a color or a size. Colors come from `LocalRomMCartColors.current`; radii, spacing, and type come from `Tokens`. A UI that reads its values from these two sources is automatically theme-correct (light/dark), user-tunable (highlight color), and consistent with everything else.

## The two sources of truth

### `Tokens` — raw design values
[`theme/Tokens.kt`](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/Tokens.kt),hand-translated from RomM v2's `tokens/index.ts`. Fixed, theme-independent constants.

- **Brand:** `Primary`, `PrimaryHover`, `PrimaryPressed`, `Secondary`, `Accent`, `Favorite`.
- **Status:** `Success`, `Warning`, `Danger`, `Info`.
- **Ratings/trophies:** `RatingGold`, `TrophyAmber`, `ProgressionBlue`.
- **Cover-overlay tokens** (`OverlayScrim`, `OverlayEmphasis`, `OverlayEmphasisText`) — fixed white-on-art values that **never** theme-flip, for chrome that sits on top of artwork (e.g. the Play pill).
- **Radii:** `RadiusArt` (8) · `RadiusChip` (6) · `RadiusMd` (10) · `RadiusCard` (14) · `RadiusBar` (3) · `RadiusPill` (100) · `RadiusSm` (4). Prefer these over ad-hoc `.dp` literals — see [Radius scale](#radius-scale).
- **Spacing** on a 4px grid: `SpaceXs` (4) → `SpaceXxl` (36), plus `RowPad`, `NavHeight`, and `ScreenHeaderTop` (the shared top inset that keeps every top-level screen's title on the same line).
- **Type scale** (dense, 13px body): `FontXs` (10.5) → `Font4xl` (38).
- **Box art:** `BoxArtRatio` (2:3), `FocusScale` (1.08), `UnfocusedSaturation`, `GlowAlphaFocused`.

### `RomMCartColors` — semantic, theme-resolved palette
[`theme/Theme.kt`](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/Theme.kt). Read via `LocalRomMCartColors.current`. Each field resolves to the right value for the active theme (and folds in the user's highlight color). **Use these, not raw `Tokens.Dark.*` / `Tokens.Light.*`,** in composables.

| Field | Meaning |
|-------|---------|
| `base` | Window background (near-black / near-white). |
| `surface`, `surfaceStrong` | Low-alpha overlay tints; RGB flips per theme. Use as-is — don't amplify their alpha. |
| `panel`, `panelBorder` | Frosted-glass panel fill + hairline border. |
| `onBase`, `onMuted`, `onFaint` | Text/icon tiers: primary, secondary, disabled. |
| `outline` | **Resting hairline border for interactive controls and notification cards** — a muted 40%-alpha outline. Use this instead of re-deriving `onMuted.copy(alpha = 0.4f)`. |
| `scrim` | Modal/overlay dim. |
| `primary`, `primaryHover` | Accent (user-overridable); `primaryHover` is the lightened hover/focus shade. |
| `accent`, `favorite` | Salmon accent; favorite heart. |
| `dark` | Boolean — the active theme, for the rare either/or branch. |

`RomMCartTheme(themeMode, highlightColor)` resolves light/dark (respecting
`ThemeMode.SYSTEM`), builds the Material3 `ColorScheme` + `Typography` from these
tokens, and provides `LocalRomMCartColors`. It wraps the whole app in `Main.kt`.

## Radius scale

Corners follow intent, not just size — `RadiusArt < RadiusChip < RadiusMd < RadiusCard`:

| Token | Value | Used for |
|-------|-------|----------|
| `RadiusArt` | 8dp | box-art tiles / cover images |
| `RadiusChip` | 6dp | chips, tooltips, compact & segmented buttons |
| `RadiusMd` | 10dp | dropdown menus, inset sub-cards inside a panel |
| `RadiusCard` | 14dp | panels, dialogs, the floating dock, notification cards |
| `RadiusBar` | 3dp | progress-bar / thin track fills |
| `RadiusPill` | 100dp | fully-rounded pills (Play button, filter pills) |
| `RadiusSm` | 4dp | small insets |

Write `RoundedCornerShape(Tokens.RadiusMd)`, not `RoundedCornerShape(10.dp)`. When a genuinely new radius is needed, add a token rather than a literal.

## Typography

Type is defined once in `rommcartTypography()` and exposed through `MaterialTheme.typography`; sizes/weights come from the `Tokens.Font*` scale. Ad-hoc `fontSize = N.sp` is a smell — the only legitimate raw `.sp` in the app is sub/superscript in the Markdown renderer. For section labels use the [`Eyebrow`](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/Components.kt) composable (uppercase, tracked, muted).

## Shared components

Reach for these before hand-rolling a surface. All live in [`theme/Components.kt`](../desktop/src/main/kotlin/dev/rommcart/desktop/theme/Components.kt) unless noted.

| Component | Use for |
|-----------|---------|
| `GlassPanel` | Opaque frosted panel — modals, dialogs, anything where legibility beats depth. |
| `GlassCard` | The 30%-fill glass used by list rows / side panels, so the backdrop reads through. |
| `ArtBackdrop` | Dual-layer blurred cover-art background that cross-fades on focus change (RomM v2 `.r-v2-bg`). |
| `BoxArtTile` | 2:3 (or intrinsic-ratio) cover tile with focus scale/glow, border, and inner shadow. |
| `Eyebrow` | Uppercase tracked section label. |
| `ProgressDock`, `ToastFlash`/`SaveSyncFlash` ([ui/Nav.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Nav.kt)) | The **one** standardized bottom-right notification/progress surface. Route all transient feedback here — don't invent new toasts. |
| `OfflineBadge` ([ui/Nav.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Nav.kt)) | The connection-lost indicator. |
| `Tooltip` ([ui/Tooltip.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Tooltip.kt)) | Hover tooltip; passing a null/blank label renders content unwrapped. |
| `ConfirmDialog` ([ui/screens/SettingsScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/SettingsScreen.kt)) | Scrim + `GlassPanel` confirm/cancel modal for destructive or irreversible actions (removing an emulator, forcing a save upload over another device's copy). `internal`, shared across `ui.screens` — move it to `theme/Components.kt` if anything outside that package needs it. |

## Focus & input chrome

All in [`ui/Interaction.kt`](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Interaction.kt). This is what makes the app gamepad-first: the same focus visuals under keyboard, gamepad, and mouse, tuned so nothing lingers under a resting cursor during controller navigation.

- **`Modifier.focusItem(interactionSource, onConfirm, onContext, onSecondary)`** — makes an element focusable + clickable and registers its actions with `FocusActions` while focused, so gamepad/keyboard confirm works. The standard way to make anything interactive.
- **`MutableInteractionSource.isHighlighted()`** — use this instead of a bare `isFocused()` for any highlight border/tint. It respects the active modality and the user's highlight settings (so a programmatic focus doesn't light up under the mouse).
- **`Modifier.highlightBorder(highlighted, shape, idleColor, idleWidth)`** — draws the accent border when highlighted, else the resting border. Pass `colors.outline` as the idle color.
- **`Modifier.focusGlow(...)`** and **`Modifier.boxArtInnerShadow(...)`** — the optional outward glow and inward cover shadow. Both are user-configurable and gated by modality; the box-art shadow deliberately computes its state in the composable body (not a `composed {}` modifier) so the first hover isn't dropped.
- **`Modifier.hoverButton(onClick)` / `Modifier.hoverHighlight(hovered)`** — the standard subtle hover veil, so every plain button hovers identically. Prefer `hoverButton` over a bare `.clickable {}` for buttons that don't need focus chrome.
- **`Modifier.dragScroll(state, orientation)`** ([ui/DragScroll.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/DragScroll.kt)) — click-and-drag / flick scrolling with a release fling. Compose's own scroll gesture ignores mouse drags, so every browsing surface the user should be able to grab needs this on the scrollable: the Home rails horizontally, and the `IndexedGrid`, the list views, the justified grid, and the platforms grid vertically. Put it *after* the scrollbar-gutter padding so grabbing the scrollbar still drags the bar.

These behaviors are driven by three config carriers provided from settings at the root in `RootShell`: `LocalHighlightBorder`, `LocalFocusGlow`, `LocalBoxArtInnerShadow`. Read them; don't re-plumb settings into individual components.

### Toggles carry the same chrome as buttons

A toggle must show controller/keyboard attention just like a button. `SettingToggle` wraps its `Switch` in a focusable pill with `focusItem` + `highlightBorder(focused, shape, colors.outline)` + `focusGlow`, and the `Switch` is display-only (`onCheckedChange = null`) so the pill owns the click/confirm (no double-toggle). Any new toggle-style control should follow this — never drop a bare interactive `Switch`/`Checkbox` into a row with no focus chrome.

### Focus for overlays, drawers, and modals

Directional nav and confirm are dispatched globally (`RootShell`) against **whatever is focused**. So a transient overlay only works if focus actually lands inside it — otherwise the d-pad and A keep driving the screen behind it. Two established patterns:

- **Popup-hosted pickers** (e.g. GameDetail's status/rating menus) use `PopupControllerNav`: because `LocalFocusManager` inside a `Popup` resolves to the popup's own scope, `moveFocus` is naturally trapped. Register it at `PRIORITY_MODAL`, request `initialFocus` after a frame, swallow paging/triggers, and let CONFIRM fall through.
- **Inline overlays** (the `QuickMenu`, the Library **filter drawer**) are *not* in a Popup, so they must grab focus themselves. On open, `requestFocus()` onto the first control after `withFrameNanos {}`, register a `PRIORITY_MODAL` handler that owns nav/close, and wrap the content in `Modifier.focusGroup()` to keep traversal inside. The `QuickMenu` (a fixed list) goes further and drives its own index-based focus so selection is fully deterministic.

Whenever you add an overlay with its own actionable content, wire up initial focus + a modal handler — do not rely on global focus traversal reaching it. (Known gap: the filter drawer's multi-select facet `DropdownMenu`s are Material popups and aren't controller-navigable yet — they need the mouse.)

## Button border convention

**Every labeled pill button and chip carries a resting `colors.outline` hairline border** (a 1dp muted outline), and switches to the accent border on keyboard/gamepad focus. This is the standardized look — it's what makes a control read as pressable.

- The shared `FilterChip` (in [LibraryScreen.kt](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/screens/LibraryScreen.kt)) draws this border by default. Just call it; you get the right look. Pass `outlined = false` **only** for a chip nested inside an already-bordered container (a segmented control) so borders don't double up.
- Hand-rolled buttons apply it with `.highlightBorder(focused, shape, colors.outline)` (accent-on-focus + outline at rest) — see `BrowseButton` and `GhostButton`.

**Exceptions** (deliberately borderless — a different visual tier):

- **Primary-filled CTAs** — `PlayPill`, `PrimaryButton`: emphasis comes from the primary fill, not a border.
- **Nav-rail items** — selection is shown by a filled background.
- **Segmented-control children** — the `SegmentedPill` container owns the single border; its `Segment`s are borderless.
- **Icon toolbar clusters** — the Notes Markdown toolbar's grouped, divider-separated icon buttons.

Circle icon buttons (`WidgetIconButton`, `PlatformCircleButton`) follow the rule and carry the outline.

## Backdrop

[`ui/Backdrop.kt`](../desktop/src/main/kotlin/dev/rommcart/desktop/ui/Backdrop.kt) provides a `BackdropController` (via `LocalBackdrop`) that screens push cover art into as the user hovers/focuses tiles. One full-window `BackdropLayer` sits behind everything (including the translucent nav rail) and cross-fades. It resets per screen. To make a new screen contribute art, push to the controller from your tiles' focus/hover callbacks — mirror an existing screen (e.g. `LibraryList`).

## Conventions checklist

When adding or changing UI:

- [ ] Colors from `LocalRomMCartColors` (or `Tokens` brand/status constants for fixed hues). No `Color(0x…)` literals outside `theme/`.
- [ ] Radii, spacing, type from `Tokens`. No ad-hoc `.dp` corner literals; no raw `.sp` font sizes.
- [ ] Resting control/card borders use `colors.outline`.
- [ ] Interactive elements use `focusItem` + `isHighlighted()` (not bare focus).
- [ ] Transient feedback goes through the standardized notification card, not a new toast surface.
- [ ] Reuse `GlassPanel`/`GlassCard`/`BoxArtTile` before building a new surface.

## Standardization status & known cleanups

A standardization pass (2026-07) tokenized the two remaining sources of drift:

- Added the semantic **`outline`** color and replaced ~22 open-coded `onMuted.copy(alpha = 0.4f)` borders across 7 files.
- Added the **`RadiusChip` / `RadiusMd` / `RadiusBar`** tokens and replaced the value-identical `RoundedCornerShape(6|10|3|14.dp)` literals across 13 files.
- Standardized the **button border** (see [above](#button-border-convention)): flipped `FilterChip`'s default to `outlined = true` (bordering ~50 previously borderless action buttons across the Saves tab, Settings, and dialogs) and added the resting border to `GhostButton`.

Colors and type were already fully tokenized (no hardcoded hex outside `theme/`).

Remaining, lower-priority cleanups a future pass could take (documented, not yet done — deliberately deferred to avoid unverified churn):

- **Button proliferation.** Roughly a dozen bespoke button/pill/chip composables exist across screens (`PrimaryButton`, `GhostButton`, `BrowseButton`, `IconPillButton`, `ToolbarButton`, `BarButton`, `WidgetIconButton`, `PlatformCircleButton`, `NavArrowButton`, `FilterChip`, `NoteTagPill`, `ListPill`, `PreviewPill`, `SegmentedPill`, …). Several circular-icon-button and text-pill variants are near-duplicates that could collapse into a small set of shared `theme/Components.kt` primitives (e.g. `CircleIconButton`, `TagPill`, `IconPillButton`).
- **Dead `PlayPill` in `Components.kt`.** The public `PlayPill` there is unused;  `GameDetailScreen` defines its own richer split-button `PlayPill`. Safe to remove the dead one (kept for now to avoid churn).

Anyone doing that refactor should build (`./gradlew :desktop:compileKotlin`) and smoke-test focus/hover chrome under all three input modalities before landing it.