package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DoNotDisturb
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.Slider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.scale
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.rommcart.core.model.Achievement
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import dev.rommcart.desktop.input.LocalFocusActions
import dev.rommcart.desktop.theme.ArtBackdrop
import dev.rommcart.desktop.theme.BoxArtTile
import dev.rommcart.desktop.theme.GlassCard
import dev.rommcart.desktop.theme.GlassPanel
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.theme.rememberRemoteImage
import androidx.compose.ui.focus.focusRequester
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.gameCoverSharedElement
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.highlightBorderColor
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.hoverButton
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

private enum class DetailTab { OVERVIEW, FILES, MEDIA, ACHIEVEMENTS, SAVES, PERSONAL, SETTINGS }

// Visual left-to-right order of the tab bar (matches DetailTabBar's specs, which differs from the
// enum declaration order); trigger cycling walks this and clamps at the ends.
private val DetailTabOrder = listOf(
    DetailTab.OVERVIEW, DetailTab.FILES, DetailTab.MEDIA,
    DetailTab.PERSONAL, DetailTab.ACHIEVEMENTS, DetailTab.SAVES, DetailTab.SETTINGS,
)

private fun DetailTab.step(delta: Int): DetailTab {
    val i = DetailTabOrder.indexOf(this)
    return DetailTabOrder[(i + delta).coerceIn(0, DetailTabOrder.lastIndex)]
}

/** Maps the persisted preference onto this screen's own tab enum. */
private fun dev.rommcart.core.prefs.GameDetailTab.toDetailTab(): DetailTab = when (this) {
    dev.rommcart.core.prefs.GameDetailTab.OVERVIEW -> DetailTab.OVERVIEW
    dev.rommcart.core.prefs.GameDetailTab.FILES -> DetailTab.FILES
    dev.rommcart.core.prefs.GameDetailTab.MEDIA -> DetailTab.MEDIA
    dev.rommcart.core.prefs.GameDetailTab.NOTES -> DetailTab.PERSONAL
    dev.rommcart.core.prefs.GameDetailTab.ACHIEVEMENTS -> DetailTab.ACHIEVEMENTS
    dev.rommcart.core.prefs.GameDetailTab.SAVE_DATA -> DetailTab.SAVES
}

@Composable
fun GameDetailScreen(app: AppState, gameId: Long) {
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LT_RT to "Tabs",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Prev/Next Game",
        dev.rommcart.desktop.input.InputButton.X to "Play",
        dev.rommcart.desktop.input.InputButton.Y to "Favorite",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Select",
    )
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    // Bumped once the achievement fetch lands. That fetch writes the new counts straight to the games
    // table without emitting on the library flow, so without this the tab badge would keep rendering the
    // record we read before the fetch (0/0 on a first open) until you navigated away and back.
    var achievementsRefresh by remember(gameId) { mutableStateOf(0) }
    // Re-read the game so state updates (favorite/download) reflect.
    val game = remember(library, gameId, achievementsRefresh) { app.gameById(gameId) } ?: run {
        Text("Game not found", color = colors.onMuted, modifier = Modifier.padding(Tokens.RowPad)); return
    }
    // Opens on the tab chosen in Settings > Interface. Read once on entry so changing the preference
    // doesn't yank the user off the tab they're currently reading. With "Sticky Tab View" on, it instead
    // reopens on the tab last viewed (carried across the key(gameId) that recreates this screen on
    // Next/Previous) so game→game navigation stays on the same tab type.
    val settings by app.settingsFlow.collectAsState()
    var tab by remember {
        val sticky = settings.stickyGameDetailTab
        val remembered = if (sticky) app.lastGameDetailTabIndex?.let { DetailTab.entries.getOrNull(it) } else null
        mutableStateOf(remembered ?: settings.defaultGameDetailTab.toDetailTab())
    }
    // Track the current tab so a later game (a fresh screen instance) can restore it when sticky is on.
    androidx.compose.runtime.LaunchedEffect(tab) { app.lastGameDetailTabIndex = tab.ordinal }
    // After a trigger changes the tab, move focus onto that tab's title (so DOWN drops into content).
    val tabFocus = remember(gameId) { androidx.compose.ui.focus.FocusRequester() }
    var pendingTabFocus by remember { mutableStateOf(false) }
    // Bumpers step through sibling games (claims PAGE_* so it doesn't also cycle the nav sections);
    // triggers move between detail tabs (left/right in visual order); X launches; Y toggles favorite
    // regardless of what's focused.
    dev.rommcart.desktop.input.ScreenInputHandler {
        when (it) {
            dev.rommcart.desktop.input.InputEvent.PAGE_LEFT -> { app.browsePrevious(game.id); true }
            dev.rommcart.desktop.input.InputEvent.PAGE_RIGHT -> { app.browseNext(game.id); true }
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT -> { tab = tab.step(-1); pendingTabFocus = true; true }
            dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> { tab = tab.step(1); pendingTabFocus = true; true }
            dev.rommcart.desktop.input.InputEvent.CONTEXT_MENU -> { if (game.isDownloaded) app.launch(game); true }
            dev.rommcart.desktop.input.InputEvent.SECONDARY -> { app.toggleFavorite(game); true }
            else -> false
        }
    }
    // Request focus on the newly-selected tab title once it has (re)composed with the requester.
    LaunchedEffect(tab, pendingTabFocus) {
        if (pendingTabFocus) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { tabFocus.requestFocus() }
            pendingTabFocus = false
        }
    }
    var achievements by remember { mutableStateOf<List<Achievement>>(emptyList()) }
    var showCollections by remember { mutableStateOf(false) }
    // Hoisted so the full-screen media lightbox overlays the whole detail view. Carries the ordered set
    // of media sources plus which one is showing, so the lightbox can cycle prev/next.
    var lightbox by remember(gameId) { mutableStateOf<LightboxState?>(null) }
    // Detailed server rom (screenshots live only here, not on the list-synced Game) — used to give the
    // Media tab an accurate item count in its badge.
    var serverRom by remember(gameId) { mutableStateOf<dev.rommcart.core.api.RomMRom?>(null) }

    LaunchedEffect(gameId) {
        if (game.raId != null) {
            achievements = app.achievementService.fetchForGame(game)
            // Pick up the counts the fetch just persisted.
            achievementsRefresh++
        }
        if (game.rommId != null) {
            app.loadServerRom(game).onSuccess { serverRom = it }
        }
    }

    // Seeded from the ROM detail payload so the badge is right before the Notes tab is ever opened, then
    // kept live by the tab itself as notes are added or deleted.
    var loadedNoteCount by remember(gameId) { mutableStateOf<Int?>(null) }
    val noteCount = loadedNoteCount ?: serverRom?.allUserNotes?.size ?: 0

    val mediaCount = run {
        val shots = serverRom
            ?.let { (it.pathScreenshots + it.urlScreenshots + it.mergedScreenshots).filter { s -> s.isNotBlank() }.distinct().size }
            ?: (game.screenshotUrls?.split("|")?.count { it.isNotBlank() } ?: 0)
        val hasVideo = (serverRom?.youtubeVideoId ?: game.youtubeVideoId) != null
        val hasManual = game.manualUrl != null || serverRom?.hasManual == true
        shots + (if (hasVideo) 1 else 0) + (if (hasManual) 1 else 0)
    }

    // On open, land controller focus on the primary action — Play if the game is downloaded, else
    // Download — rather than defaulting to the nav rail. One frame's delay lets the action row lay out.
    val primaryActionFocus = remember(gameId) { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(gameId, game.isDownloaded) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { primaryActionFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize()) {
        dev.rommcart.desktop.ui.RegisterBackdrop(rememberLocalPainter(game.backgroundPath ?: game.coverPath))

        Row(Modifier.fillMaxSize().padding(Tokens.RowPad), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            // Cover column
            Column(Modifier.width(280.dp).fillMaxHeight()) {
                // Clicking the cover opens it in the shared lightbox, which scales to fit — so the art is
                // shown whole rather than cropped to the tile's aspect ratio.
                val coverSource = game.coverPath ?: game.urlCover
                dev.rommcart.desktop.ui.Tooltip(coverSource?.let { "View full size" }) {
                    BoxArtTile(
                        rememberLocalPainter(game.coverPath),
                        game.title,
                        focused = false,
                        // Honour the "don't crop" preference: fit the whole cover to the column width at
                        // its natural aspect instead of cropping it to a 2:3 tile.
                        crop = !dev.rommcart.desktop.ui.screens.LocalDoNotCropBoxArt.current,
                        // The morph target: pairs with the grid card's shared cover on open.
                        modifier = Modifier.gameCoverSharedElement(game.id)
                            .fillMaxWidth()
                            .then(if (coverSource != null) Modifier.clickable { lightbox = LightboxState(listOfNotNull(coverSource), 0) } else Modifier),
                    )
                }
                // Push the game widgets to the bottom of the cover column.
                Spacer(Modifier.weight(1f))
                dev.rommcart.desktop.ui.widgets.GameWidgetColumn(app, game)
            }

            // Detail column
            Column(Modifier.weight(1f)) {
                Text(game.title, color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                GameInfoRow(app, game)
                Spacer(Modifier.height(16.dp))
                ActionRow(app, game, primaryFocus = primaryActionFocus, onAddToCollection = { showCollections = true }, onShowFiles = { tab = DetailTab.FILES })
                Spacer(Modifier.height(20.dp))
                DetailTabBar(app, game, tab, mediaCount, noteCount, tabFocus) { tab = it }
                Spacer(Modifier.height(16.dp))
                when (tab) {
                    DetailTab.OVERVIEW -> OverviewTab(app, game)
                    DetailTab.FILES -> FilesTab(app, game)
                    DetailTab.MEDIA -> MediaTab(app, game, onOpenLightbox = { srcs, idx -> lightbox = LightboxState(srcs, idx) })
                    DetailTab.ACHIEVEMENTS -> AchievementsTab(achievements)
                    DetailTab.SAVES -> SavesTab(app, game)
                    DetailTab.PERSONAL -> NotesTab(app, game) { loadedNoteCount = it }
                    DetailTab.SETTINGS -> GameSettingsTab(app, game)
                }
            }
        }

        if (showCollections) {
            CollectionPickerPanel(app, game, onDismiss = { showCollections = false })
        }

        lightbox?.let { lb ->
            MediaLightbox(app, lb.sources, lb.index, onDismiss = { lightbox = null })
        }

    }
}

/**
 * Right-side panel (like Quick Settings) for editing the game's collection membership. Each checkbox
 * reflects desired membership; checking adds, unchecking removes. Add applies the diff, Cancel dismisses.
 */
@Composable
private fun CollectionPickerPanel(app: AppState, game: Game, onDismiss: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    val collections = remember(library.collections) {
        library.collections.filter { it.type == dev.rommcart.core.model.CollectionType.USER && !it.isHidden }
    }
    // Collections the game is currently in — the baseline the checkboxes start from.
    val initial = remember(collections, game.id) { collections.filter { game.id in it.gameIds }.map { it.id }.toSet() }
    var checked by remember(initial) { mutableStateOf(initial) }
    val dirty = checked != initial
    val blocker = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    // Controller: land focus in the panel, wrap d-pad up/down within it, and trap BACK to close —
    // rather than letting focus escape to the nav rail behind the modal.
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.A to "Toggle",
        dev.rommcart.desktop.input.InputButton.B to "Close",
    )
    // Ordered focus targets: one per collection row, then Add and Cancel. Up/Down cycles with wrap;
    // Left/Right swap between Add and Cancel. All navigation is handled here so focus stays contained.
    val addIdx = collections.size
    val cancelIdx = collections.size + 1
    val targetCount = collections.size + 2
    val requesters = remember(targetCount) { List(targetCount) { FocusRequester() } }
    var focusedIdx by remember { mutableStateOf(0) }
    fun focusTarget(i: Int) {
        val t = ((i % targetCount) + targetCount) % targetCount
        focusedIdx = t
        runCatching { requesters[t].requestFocus() }
    }
    dev.rommcart.desktop.input.ScreenInputHandler(dev.rommcart.desktop.input.InputDispatcher.PRIORITY_MODAL) { e ->
        when (e) {
            dev.rommcart.desktop.input.InputEvent.UP -> { focusTarget(focusedIdx - 1); true }
            dev.rommcart.desktop.input.InputEvent.DOWN -> { focusTarget(focusedIdx + 1); true }
            dev.rommcart.desktop.input.InputEvent.LEFT -> { if (focusedIdx == cancelIdx) focusTarget(addIdx); true }
            dev.rommcart.desktop.input.InputEvent.RIGHT -> { if (focusedIdx == addIdx) focusTarget(cancelIdx); true }
            dev.rommcart.desktop.input.InputEvent.BACK -> { onDismiss(); true }
            dev.rommcart.desktop.input.InputEvent.QUICK_MENU, dev.rommcart.desktop.input.InputEvent.START,
            dev.rommcart.desktop.input.InputEvent.PAGE_LEFT, dev.rommcart.desktop.input.InputEvent.PAGE_RIGHT,
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT, dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> true
            else -> false
        }
    }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { requesters.firstOrNull()?.requestFocus() }
    }

    Box(Modifier.fillMaxSize().background(colors.scrim).clickable(onClick = onDismiss)) {
        GlassPanel(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(360.dp)
                // Consume clicks so tapping the panel doesn't dismiss it.
                .clickable(interactionSource = blocker, indication = null) {},
            cornerRadius = 0.dp,
        ) {
            Column(Modifier.fillMaxHeight().padding(20.dp)) {
                Text("Collections", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                if (collections.isEmpty()) {
                    Text("No collections yet. Create one in the Collections tab first.", color = colors.onFaint, fontSize = Tokens.FontSm, modifier = Modifier.weight(1f))
                } else {
                    // Plain scrollable Column (not LazyColumn) so every row is composed and can hold its
                    // focus requester — the wrap navigation above addresses them all by index.
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        collections.forEachIndexed { index, col ->
                            val isChecked = col.id in checked
                            val rowInteraction = rememberInteraction()
                            val rowFocused = rowInteraction.isHighlighted()
                            Row(
                                Modifier.fillMaxWidth()
                                    .focusRequester(requesters[index])
                                    .onFocusChanged { if (it.isFocused) focusedIdx = index }
                                    .focusGlow(rowInteraction, RoundedCornerShape(Tokens.RadiusCard))
                                    .clip(RoundedCornerShape(Tokens.RadiusCard))
                                    .background(if (rowFocused) colors.surfaceStrong else Color.Transparent)
                                    .focusItem(rowInteraction, onConfirm = {
                                        checked = if (col.id in checked) checked - col.id else checked + col.id
                                    })
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.Checkbox(checked = isChecked, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Text(col.name, color = colors.onBase, fontSize = Tokens.FontMd, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        "Add", active = dirty, enabled = dirty,
                        modifier = Modifier.focusRequester(requesters[addIdx]).onFocusChanged { if (it.isFocused) focusedIdx = addIdx },
                    ) {
                        val byId = collections.associateBy { it.id }
                        val toAdd = (checked - initial).mapNotNull { byId[it] }
                        val toRemove = (initial - checked).mapNotNull { byId[it] }
                        app.updateGameCollections(game, toAdd, toRemove)
                        onDismiss()
                    }
                    Spacer(Modifier.weight(1f))
                    FilterChip(
                        "Cancel", false,
                        modifier = Modifier.focusRequester(requesters[cancelIdx]).onFocusChanged { if (it.isFocused) focusedIdx = cancelIdx },
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}

/** System icon + name · year · downloaded ✓/✗ · region badges. */
@Composable
private fun GameInfoRow(app: AppState, game: Game) {
    val colors = LocalRomMCartColors.current
    val platformName = remember(game.platformId) { app.platformById(game.platformId)?.displayName ?: game.platformSlug }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 10.dp),
    ) {
        // Generic system icon for now; per-platform icons can be swapped in later.
        Icon(Icons.Filled.SportsEsports, null, tint = colors.onMuted, modifier = Modifier.size(18.dp))
        Text(platformName, color = colors.onBase, fontSize = Tokens.FontMd)
        game.releaseYear?.let {
            Dot()
            Text(it.toString(), color = colors.onMuted, fontSize = Tokens.FontMd)
        }
        Dot()
        // Hasheous verification (ROM-level): filled green when matched to the known-good database.
        val verified = game.hasheousId != null
        Icon(
            if (verified) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
            if (verified) "Verified via Hasheous" else "Not verified",
            tint = if (verified) Tokens.Success else colors.onFaint,
            modifier = Modifier.size(18.dp),
        )
        Dot()
        game.regionList.take(3).forEach { PillBadge(it) }
    }
}

@Composable
private fun Dot() {
    Text("•", color = LocalRomMCartColors.current.onFaint, fontSize = Tokens.FontMd)
}

/**
 * Previous/Next Game arrow buttons — steps through the list the game was opened from. Always shown; each
 * arrow is inactive at the ends of the list (or when the game isn't part of a browsable set).
 */
@Composable
private fun BrowseGameButtons(app: AppState, game: Game) {
    val siblings by app.browseSiblings.collectAsState()
    val idx = remember(siblings, game.id) { siblings.indexOf(game.id) }
    CircleAction(Icons.Filled.ChevronLeft, "Previous game", enabled = idx > 0, tooltip = "Previous game") { app.browsePrevious(game.id) }
    CircleAction(Icons.Filled.ChevronRight, "Next game", enabled = idx in 0 until siblings.lastIndex, tooltip = "Next game") { app.browseNext(game.id) }
}

@Composable
private fun PillBadge(text: String) {
    val colors = LocalRomMCartColors.current
    Box(
        Modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.surface)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(text, color = colors.onMuted, fontSize = Tokens.FontXs)
    }
}

/** Play + Download(picker) + secondary circle actions, with rating/difficulty pickers pushed right. */
@Composable
private fun ActionRow(
    app: AppState,
    game: Game,
    primaryFocus: androidx.compose.ui.focus.FocusRequester,
    onAddToCollection: () -> Unit,
    onShowFiles: () -> Unit,
) {
    val downloadQueue by app.downloadQueue.collectAsState()
    // Playable files already on disk — when there's more than one, the Play pill gains a file picker.
    val localFiles = remember(game.id, game.localPath, downloadQueue) {
        app.gameFiles(game).filter { it.isPlayable && it.isDownloaded }
    }
    val downloaded = game.isDownloaded
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayPill(
            enabled = downloaded,
            files = localFiles,
            activePath = game.localPath,
            onPlay = { app.launch(game) },
            onPick = { app.launchFile(game, it) },
            focusRequester = if (downloaded) primaryFocus else null,
        )
        DownloadControl(app, game, onShowFiles, focusRequester = if (!downloaded) primaryFocus else null)
        // Opens the game's page in the RomM web UI (`/rom/{id}`); inactive when the server URL isn't
        // configured or the game was never matched to a server ROM.
        val settings by app.settingsFlow.collectAsState()
        val romUrl = settings.serverUrl?.trim()?.takeIf { it.isNotBlank() }
            ?.let { base -> game.rommId?.let { "${base.removeSuffix("/")}/rom/$it" } }
        CircleAction(
            Icons.Filled.Share, "Open in RomM", enabled = romUrl != null,
            tooltip = if (romUrl != null) "Open in RomM" else "Open in RomM (server not configured)",
        ) { romUrl?.let { app.openUrl(it) } }
        CircleAction(
            if (game.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            "Favorite", active = game.isFavorite, tooltip = "Favorite",
        ) { app.toggleFavorite(game) }
        CircleAction(Icons.Filled.BookmarkBorder, "Add to collection", tooltip = "Manage Collections") { onAddToCollection() }
        StatusPicker(app, game)
        BrowseGameButtons(app, game)
        Spacer(Modifier.weight(1f))
        CompletionPicker(game.completion) { app.setUserCompletion(game, it) }
        ValuePicker("Rating", Icons.Filled.Star, Icons.Filled.StarBorder, game.userRating, Tokens.RatingGold) { app.setUserRating(game, it) }
        ValuePicker("Difficulty", Icons.Filled.LocalFireDepartment, Icons.Outlined.LocalFireDepartment, game.userDifficulty, Tokens.Danger) { app.setUserDifficulty(game, it) }
    }
}

@Composable
private fun PlayPill(
    enabled: Boolean,
    files: List<dev.rommcart.core.model.GameFile>,
    activePath: String?,
    onPlay: () -> Unit,
    onPick: (dev.rommcart.core.model.GameFile) -> Unit,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val playHovered = interaction.isHovered()
    // The caret gets its own hover state so each half of a split button highlights independently.
    val caretInteraction = rememberInteraction()
    val caretHovered = caretInteraction.isHovered()
    val multi = enabled && files.size > 1
    var open by remember { mutableStateOf(false) }
    var anchorHeight by remember { mutableStateOf(0) }
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    val bg = when {
        !enabled -> colors.surface
        focused -> Tokens.OverlayEmphasis
        else -> colors.primary
    }
    // On hover, a half shifts to the subtler primaryHover shade (the 5% white veil used elsewhere is
    // invisible over primary). Applied per-half so hovering one side doesn't tint the whole pill.
    val hoverTint = colors.primaryHover
    val fg = if (!enabled) colors.onFaint else if (focused) Tokens.OverlayEmphasisText else Color.White
    Box(
        Modifier.onSizeChanged { anchorHeight = it.height }
            // Glow emanates from the whole pill when its Play half holds focus.
            .then(if (enabled) Modifier.focusGlow(interaction, RoundedCornerShape(Tokens.RadiusPill)) else Modifier),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
                .background(bg)
                .highlightBorder(focused, RoundedCornerShape(Tokens.RadiusPill), colors.outline),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: Play the current file.
            Row(
                Modifier
                    .then(if (enabled && focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .then(if (enabled) Modifier.focusItem(interaction, onConfirm = onPlay) else Modifier)
                    .background(if (enabled && playHovered) hoverTint else Color.Transparent)
                    .padding(start = 24.dp, end = if (multi) 14.dp else 24.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Play", color = fg, fontWeight = FontWeight.Bold)
            }
            // Right: divider + caret to pick which file to play.
            if (multi) {
                Box(Modifier.width(1.dp).height(22.dp).background(fg.copy(alpha = 0.5f)))
                Box(
                    Modifier.background(if (caretHovered) hoverTint else Color.Transparent)
                        .hoverable(caretInteraction)
                        .clickable(interactionSource = caretInteraction, indication = null) { open = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.ArrowDropDown, "Choose file to play", tint = fg, modifier = Modifier.size(22.dp))
                }
            }
        }
        if (open && multi) {
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, anchorHeight + gap),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)
                        .clip(RoundedCornerShape(Tokens.RadiusMd)).background(colors.panel)
                        .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusMd))
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        "Play with…",
                        color = colors.onMuted, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    files.forEach { file ->
                        val active = file.localPath != null && file.localPath == activePath
                        Row(
                            Modifier.fillMaxWidth().clickable { open = false; onPick(file) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(file.variantLabel, color = if (active) colors.primary else colors.onBase, fontSize = Tokens.FontMd, maxLines = 1)
                                Text(file.fileName, color = colors.onFaint, fontSize = Tokens.FontXs, maxLines = 1)
                            }
                            if (active) Icon(Icons.Filled.Check, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CircleAction(icon: ImageVector, desc: String, enabled: Boolean = true, active: Boolean = false, tooltip: String? = null, focusRequester: androidx.compose.ui.focus.FocusRequester? = null, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    dev.rommcart.desktop.ui.Tooltip(tooltip) {
        Box(
            Modifier.size(44.dp)
                .then(if (enabled && focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .then(if (enabled) Modifier.focusGlow(interaction, CircleShape) else Modifier)
                .clip(CircleShape)
                .background(if (focused) colors.surfaceStrong else colors.surface)
                .hoverHighlight(enabled && hovered && !focused)
                .highlightBorder(focused, CircleShape, colors.outline)
                .then(if (enabled) Modifier.focusItem(interaction, onConfirm = onClick) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, desc,
                tint = when {
                    !enabled -> colors.onFaint
                    active -> colors.primary
                    else -> colors.onMuted
                },
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** A RomM play status: server enum value, its menu label, and icon. */
private data class StatusOption(val value: String, val label: String, val icon: ImageVector)

private val STATUS_OPTIONS = listOf(
    StatusOption("incomplete", "Incomplete", Icons.Filled.HourglassEmpty),
    StatusOption("finished", "Finished", Icons.Filled.Flag),
    StatusOption("completed_100", "Completed 100%", Icons.Filled.EmojiEvents),
    StatusOption("retired", "Retired", Icons.Filled.DoNotDisturb),
    StatusOption("never_playing", "Never Playing", Icons.Filled.Block),
)

/**
 * Controller handling for an open anchored [Popup]: registers a modal input handler (so BACK closes it,
 * and paging/quick-menu/triggers are swallowed) and drives d-pad nav within the popup's OWN focus scope
 * — call this INSIDE the popup content, where LocalFocusManager resolves to the popup. [onLeft]/[onRight]
 * let a component (e.g. a slider) claim horizontal input before it falls back to focus movement. Also
 * moves focus to [initialFocus] once when the popup appears.
 */
@Composable
private fun PopupControllerNav(
    onClose: () -> Unit,
    initialFocus: FocusRequester? = null,
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
) {
    val fm = LocalFocusManager.current
    dev.rommcart.desktop.input.ScreenInputHandler(dev.rommcart.desktop.input.InputDispatcher.PRIORITY_MODAL) { e ->
        when (e) {
            dev.rommcart.desktop.input.InputEvent.UP -> { fm.moveFocus(FocusDirection.Up); true }
            dev.rommcart.desktop.input.InputEvent.DOWN -> { fm.moveFocus(FocusDirection.Down); true }
            dev.rommcart.desktop.input.InputEvent.LEFT -> { if (onLeft?.invoke() == true) true else { fm.moveFocus(FocusDirection.Left); true } }
            dev.rommcart.desktop.input.InputEvent.RIGHT -> { if (onRight?.invoke() == true) true else { fm.moveFocus(FocusDirection.Right); true } }
            dev.rommcart.desktop.input.InputEvent.BACK -> { onClose(); true }
            dev.rommcart.desktop.input.InputEvent.QUICK_MENU, dev.rommcart.desktop.input.InputEvent.START,
            dev.rommcart.desktop.input.InputEvent.PAGE_LEFT, dev.rommcart.desktop.input.InputEvent.PAGE_RIGHT,
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT, dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> true
            else -> false // CONFIRM/SECONDARY/CONTEXT fall through to the focused item's registered actions
        }
    }
    if (initialFocus != null) LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { initialFocus.requestFocus() }
    }
}

/**
 * Status circle button: shows the current status's icon (or a neutral one) and opens a menu to set the
 * play status (single-select enum), toggle Now Playing / Backlogged, and toggle Hidden. All synced.
 */
@Composable
private fun StatusPicker(app: AppState, game: Game) {
    val colors = LocalRomMCartColors.current
    var open by remember { mutableStateOf(false) }
    var anchorHeight by remember { mutableStateOf(0) }
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    val current = STATUS_OPTIONS.firstOrNull { it.value == game.status }
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    // Icons for every active state (status enum in the accent colour; the toggles muted). A pill grows
    // to fit them; with nothing set it's a single neutral icon (circle-like).
    val activeIcons = buildList {
        current?.let { add(it.icon to true) }
        if (game.nowPlaying) add(Icons.Filled.SportsEsports to false)
        if (game.backlogged) add(Icons.Filled.Schedule to false)
        if (game.isHidden) add(Icons.Filled.VisibilityOff to false)
    }
    Box(Modifier.onSizeChanged { anchorHeight = it.height }) {
        dev.rommcart.desktop.ui.Tooltip("Status: ${activeIcons.size} Active") {
            Row(
                Modifier.height(44.dp)
                    .focusGlow(interaction, RoundedCornerShape(Tokens.RadiusPill))
                    .clip(RoundedCornerShape(Tokens.RadiusPill))
                    .background(if (focused) colors.surfaceStrong else colors.surface)
                    .hoverHighlight(hovered && !focused)
                    .highlightBorder(focused, RoundedCornerShape(Tokens.RadiusPill), colors.outline)
                    .focusItem(interaction, onConfirm = { open = true })
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (activeIcons.isEmpty()) {
                    Icon(Icons.Filled.Adjust, "Status", tint = colors.onMuted, modifier = Modifier.size(20.dp))
                } else {
                    activeIcons.forEach { (ic, primary) ->
                        Icon(ic, null, tint = if (primary) colors.primary else colors.onMuted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        if (open) {
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, anchorHeight + gap),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                val firstFocus = remember { FocusRequester() }
                PopupControllerNav(onClose = { open = false }, initialFocus = firstFocus)
                Column(
                    Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)
                        .clip(RoundedCornerShape(Tokens.RadiusMd))
                        .background(colors.panel)
                        .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusMd))
                        .padding(vertical = 8.dp),
                ) {
                    STATUS_OPTIONS.forEachIndexed { i, opt ->
                        StatusRow(opt.icon, opt.label, active = game.status == opt.value, focusRequester = if (i == 0) firstFocus else null) {
                            // Re-selecting the current status clears it.
                            app.setUserStatus(game, if (game.status == opt.value) null else opt.value)
                            open = false
                        }
                    }
                    StatusDivider()
                    StatusRow(Icons.Filled.SportsEsports, "Now Playing", active = game.nowPlaying, check = true) { app.setNowPlaying(game, !game.nowPlaying); open = false }
                    StatusRow(Icons.Filled.Schedule, "Backlogged", active = game.backlogged, check = true) { app.setBacklogged(game, !game.backlogged); open = false }
                    StatusDivider()
                    StatusRow(Icons.Filled.VisibilityOff, "Hidden", active = game.isHidden, check = true) { app.setHidden(game, !game.isHidden); open = false }
                    StatusDivider()
                    // Clear every status, flag and hidden state in one go.
                    val anySet = game.status != null || game.nowPlaying || game.backlogged || game.isHidden
                    val clearInteraction = rememberInteraction()
                    val clearFocused = clearInteraction.isHighlighted()
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (clearFocused) colors.surfaceStrong else Color.Transparent)
                            .then(
                                if (anySet) Modifier.focusItem(clearInteraction, onConfirm = {
                                    if (game.status != null) app.setUserStatus(game, null)
                                    if (game.nowPlaying) app.setNowPlaying(game, false)
                                    if (game.backlogged) app.setBacklogged(game, false)
                                    if (game.isHidden) app.setHidden(game, false)
                                    open = false
                                }) else Modifier,
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val danger = if (anySet) Tokens.Danger else colors.onFaint
                        Icon(Icons.Filled.Cancel, null, tint = danger, modifier = Modifier.size(20.dp))
                        Text("Clear all", color = danger, fontSize = Tokens.FontMd)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(icon: ImageVector, label: String, active: Boolean, check: Boolean = false, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    Row(
        Modifier.fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .background(if (focused) colors.surfaceStrong else Color.Transparent)
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = if (active) colors.primary else colors.onMuted, modifier = Modifier.size(20.dp))
        Text(label, color = if (active) colors.primary else colors.onBase, fontSize = Tokens.FontMd, maxLines = 1, modifier = Modifier.weight(1f))
        // Toggle items show a check when on (matching the reference menu); enum rows don't.
        if (check && active) Icon(Icons.Filled.Check, null, tint = colors.primary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun StatusDivider() {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 12.dp)
            .height(1.dp).background(LocalRomMCartColors.current.onFaint.copy(alpha = 0.2f)),
    )
}

/** Download action: a circle button that downloads directly, or opens a file picker for multi-file games. */
@Composable
private fun DownloadControl(
    app: AppState,
    game: Game,
    onShowFiles: () -> Unit,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    // Single-file games download straight from the button; multi-file games send the user to the
    // Files tab to pick which file(s) to download.
    val fileCount = remember(game.id) { app.gameFiles(game).size }
    CircleAction(Icons.Filled.Download, "Download", tooltip = "Download", focusRequester = focusRequester) {
        if (fileCount > 1) onShowFiles() else app.download(game)
    }
}

/** Pill showing a completion percentage; tap to open a 0–100% slider (5% steps) or clear. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CompletionPicker(value: Int, onSet: (Int) -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val hovered = interaction.isHovered()
    val focused = interaction.isHighlighted()
    var open by remember { mutableStateOf(false) }
    var anchorHeight by remember { mutableStateOf(0) }
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    val pill = RoundedCornerShape(Tokens.RadiusPill)
    Box(Modifier.onSizeChanged { anchorHeight = it.height }) {
        Row(
            Modifier.height(44.dp).focusGlow(interaction, pill).clip(pill).background(colors.surface)
                .hoverHighlight(hovered && !focused)
                .highlightBorder(focused, pill, colors.outline)
                .focusItem(interaction, onConfirm = { open = true }).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Outlined.CheckCircle, "Completion", tint = if (value > 0) colors.primary else colors.onFaint, modifier = Modifier.size(18.dp))
            Text(if (value > 0) "$value%" else "—", color = if (value > 0) colors.primary else colors.onMuted, fontSize = Tokens.FontSm)
        }
        if (open) {
            var slider by remember { mutableStateOf(value.toFloat()) }
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, anchorHeight + gap),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                // Controller: focus the slider (steps 5% with LEFT/RIGHT, committing each step); DOWN drops
                // to Clear; BACK closes.
                val sliderFocus = remember { FocusRequester() }
                var sliderFocused by remember { mutableStateOf(false) }
                // PopupControllerNav focuses the slider on open so controller Left/Right can step it. That
                // programmatic focus must NOT light the highlight border under the mouse — gate it on a
                // non-mouse modality, so the border only shows for keyboard/gamepad users.
                val sliderModality by dev.rommcart.desktop.input.LocalModality.current.modality.collectAsState()
                fun step(delta: Int): Boolean {
                    if (!sliderFocused) return false
                    slider = (slider + delta).coerceIn(0f, 100f)
                    onSet(slider.roundToInt())
                    return true
                }
                PopupControllerNav(onClose = { open = false }, initialFocus = sliderFocus, onLeft = { step(-5) }, onRight = { step(5) })
                Column(
                    Modifier.width(260.dp)
                        .clip(RoundedCornerShape(Tokens.RadiusMd))
                        .background(colors.panel)
                        .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusMd))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Completion", color = colors.onBase, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("${slider.roundToInt()}%", color = colors.onMuted, fontSize = Tokens.FontMd)
                    }
                    Box(
                        Modifier.fillMaxWidth()
                            .focusRequester(sliderFocus)
                            .onFocusChanged { sliderFocused = it.isFocused }
                            .focusable()
                            .highlightBorder(sliderFocused && sliderModality != dev.rommcart.desktop.input.InputModality.MOUSE, RoundedCornerShape(Tokens.RadiusChip), Color.Transparent, 0.dp)
                            .padding(horizontal = 4.dp),
                    ) {
                        Slider(
                            value = slider,
                            onValueChange = { slider = it },
                            onValueChangeFinished = { onSet(slider.roundToInt()) },
                            valueRange = 0f..100f,
                            steps = 19,
                            thumb = { Box(Modifier.size(18.dp).clip(CircleShape).background(colors.primary)) },
                            // Continuous custom track: no tick dots, and no gap around the thumb (so there's
                            // no panel-colored fill showing behind the marker).
                            track = {
                                val fraction = (slider / 100f).coerceIn(0f, 1f)
                                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(colors.onFaint.copy(alpha = 0.35f))) {
                                    Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(RoundedCornerShape(2.dp)).background(colors.primary))
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    val clearInteraction = rememberInteraction()
                    val clearFocused = clearInteraction.isHighlighted()
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusChip))
                            .background(if (clearFocused) colors.surfaceStrong else Color.Transparent)
                            .then(if (value > 0) Modifier.focusItem(clearInteraction, onConfirm = { open = false; onSet(0) }) else Modifier)
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Close, null, tint = if (value > 0) colors.onBase else colors.onFaint, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear completion", color = if (value > 0) colors.onBase else colors.onFaint, fontSize = Tokens.FontSm)
                    }
                }
            }
        }
    }
}

/** Pill showing a 1–10 value (rating/difficulty); tap to open a hover-fill picker or clear. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ValuePicker(label: String, filledIcon: ImageVector, outlineIcon: ImageVector, value: Int, tint: Color, onSet: (Int) -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val hovered = interaction.isHovered()
    val focused = interaction.isHighlighted()
    var open by remember { mutableStateOf(false) }
    var anchorHeight by remember { mutableStateOf(0) }
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    val pill = RoundedCornerShape(Tokens.RadiusPill)
    Box(Modifier.onSizeChanged { anchorHeight = it.height }) {
        Row(
            Modifier.height(44.dp).focusGlow(interaction, pill).clip(pill).background(colors.surface)
                .hoverHighlight(hovered && !focused)
                .highlightBorder(focused, pill, colors.outline)
                .focusItem(interaction, onConfirm = { open = true }).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(filledIcon, label, tint = if (value > 0) tint else colors.onFaint, modifier = Modifier.size(18.dp))
            Text(if (value > 0) "$value" else "—", color = colors.onMuted, fontSize = Tokens.FontSm)
        }
        if (open) {
            // Custom Popup (not DropdownMenu) so the border sits flush at the panel edge.
            var hovered by remember { mutableStateOf(-1) }
            val threshold = if (hovered > 0) hovered else value
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, anchorHeight + gap),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                val valueFocus = remember { FocusRequester() }
                PopupControllerNav(onClose = { open = false }, initialFocus = valueFocus)
                Column(
                    // Size to content (the star row) so the popup fits its contents instead of the
                    // whole window; the fillMaxWidth children below then fill this, not the screen.
                    Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)
                        .clip(RoundedCornerShape(Tokens.RadiusMd))
                        .background(colors.panel)
                        .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusMd))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(filledIcon, null, tint = tint, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(label, color = colors.onBase, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(if (value > 0) "$value" else "—", color = colors.onMuted, fontSize = Tokens.FontMd)
                    }
                    // Focus lands on the current value (or 1); the fill preview follows focus, and each
                    // number is confirm-to-set.
                    val initialN = value.coerceIn(1, 10)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (1..10).forEach { n ->
                            val lit = n <= threshold
                            val itemInteraction = rememberInteraction()
                            Icon(
                                if (lit) filledIcon else outlineIcon,
                                "$n",
                                tint = if (lit) tint else colors.onFaint,
                                modifier = Modifier.size(26.dp)
                                    .focusGlow(itemInteraction, CircleShape)
                                    .then(if (n == initialN) Modifier.focusRequester(valueFocus) else Modifier)
                                    .onPointerEvent(PointerEventType.Enter) { hovered = n }
                                    .onPointerEvent(PointerEventType.Exit) { if (hovered == n) hovered = -1 }
                                    .onFocusChanged { if (it.isFocused) hovered = n }
                                    .focusItem(itemInteraction, onConfirm = { open = false; onSet(n) }),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val clearInteraction = rememberInteraction()
                    val clearFocused = clearInteraction.isHighlighted()
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(Tokens.RadiusChip))
                            .background(if (clearFocused) colors.surfaceStrong else Color.Transparent)
                            .then(if (value > 0) Modifier.focusItem(clearInteraction, onConfirm = { open = false; onSet(0) }) else Modifier)
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Close, null, tint = if (value > 0) colors.onBase else colors.onFaint, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear ${label.lowercase()}", color = if (value > 0) colors.onBase else colors.onFaint, fontSize = Tokens.FontSm)
                    }
                }
            }
        }
    }
}

/**
 * Split action button for multi-file games (base ROM + translation/hack/… variants). The down-arrow
 * only *selects* a file; the main button then acts on it — Download if the selection isn't on disk,
 * or Play if it is. Re-reads file state as the download queue changes.
 */
@Composable
fun PrimaryAction(label: String, icon: ImageVector, color: Color? = null, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    // Filled button: hover shifts to the subtler primaryHover shade (matching the Play button), since
    // the 5% white veil used on surface buttons is invisible over a filled colour.
    val base = color ?: colors.primary
    val shape = RoundedCornerShape(Tokens.RadiusPill)
    Row(
        Modifier.fillMaxWidth()
            .focusGlow(interaction, shape)
            .clip(shape)
            .background(if (focused) Tokens.OverlayEmphasis else if (hovered) colors.primaryHover else base)
            .highlightBorder(focused, shape, Color.Transparent)
            .focusItem(interaction, onConfirm = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (focused) Tokens.OverlayEmphasisText else Color.White)
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (focused) Tokens.OverlayEmphasisText else Color.White, fontWeight = FontWeight.Bold)
    }
}

/**
 * Neutral secondary button. Pass [selected] to render it filled in the theme colour (like the primary
 * button) when it represents an active/on state — e.g. a pinned collection.
 */
@Composable
fun androidx.compose.foundation.layout.RowScope.SecondaryAction(label: String, icon: ImageVector, selected: Boolean = false, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    val shape = RoundedCornerShape(Tokens.RadiusPill)
    val background = when {
        focused && selected -> colors.primaryHover
        selected -> colors.primary
        focused -> colors.surfaceStrong
        else -> colors.surface
    }
    val content = if (selected) Color.White else colors.onMuted
    Row(
        Modifier.weight(1f)
            .focusGlow(interaction, shape)
            .clip(shape)
            .background(background)
            .highlightBorder(focused, shape, Color.Transparent)
            .hoverHighlight(hovered && !focused && !selected)
            .focusItem(interaction, onConfirm = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.width(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = content, fontSize = Tokens.FontSm)
    }
}

/**
 * Per-game launch/save overrides. Everything defaults to (is inherited from) the platform's settings;
 * a link opens that platform's Settings so the defaults can be edited in one place.
 */
@Composable
private fun GameSettingsTab(app: AppState, game: Game) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    val emulators = library.emulators
    // A per-game emulator/core config isn't part of LibraryState, so changing it doesn't re-emit the
    // library flow (StateFlow dedups equal values) and the dropdowns would stay stale until you leave and
    // return. Bump this locally after an edit to force an immediate re-read.
    var configRefresh by remember(game.id) { mutableStateOf(0) }
    val gameConfig = remember(library, game.id, configRefresh) { app.gameConfig(game.id) }
    val platformConfig = library.platformConfigs[game.platformId]
    val platform = remember(library, game.platformId) { app.platformById(game.platformId) }

    val inheritedEmu = platformConfig?.let { pc -> emulators.firstOrNull { it.id == pc.emulatorId } }
    val inheritedEmuLabel = inheritedEmu?.name ?: "Auto-detect"
    val assignedEmu = gameConfig?.let { gc -> emulators.firstOrNull { it.id == gc.emulatorId } }
    // The emulator that actually runs this game: the game's own override, else the platform's default.
    val effectiveEmu = assignedEmu ?: inheritedEmu
    val emuOptions = remember(emulators, inheritedEmuLabel) {
        listOf("" to "Inherit from platform ($inheritedEmuLabel)") + emulators.map { it.id to it.name }
    }

    // Locally re-read the game so a save-path change reflects immediately (like the emulator/core edits),
    // keeping the Reset button and the (inherited) tag in sync without waiting on the async library reload.
    val g = remember(library, game.id, configRefresh) { app.gameById(game.id) ?: game }
    val savesInherited = g.customSavesPath.isNullOrBlank()
    val effectiveSaveDir = g.customSavesPath?.takeIf { it.isNotBlank() }
        ?: platform?.customSavesPath?.takeIf { it.isNotBlank() }
        ?: effectiveEmu?.savesDir

    // Any per-game override — emulator/core or save dir — enables Reset.
    val hasOverride = gameConfig != null || !g.customSavesPath.isNullOrBlank()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = Tokens.RowPad, end = Tokens.RowPad, top = 14.dp, bottom = Tokens.RowPad),
        verticalArrangement = Arrangement.spacedBy(Tokens.SpaceLg),
    ) {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Emulator", color = colors.onBase, fontSize = Tokens.FontMd)
                        Text("Which emulator runs this game", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 3.dp))
                    }
                    SettingsDropdown(gameConfig?.emulatorId ?: "", emuOptions) { id ->
                        if (id.isBlank()) {
                            app.clearGameEmulator(game.id)
                        } else {
                            val emu = emulators.firstOrNull { it.id == id } ?: return@SettingsDropdown
                            val core = if (emu.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH) {
                                dev.rommcart.core.emulator.EmulatorRegistry.defaultCore(game.platformSlug)
                            } else {
                                null
                            }
                            app.setGameEmulator(game.id, game.platformId, id, core)
                        }
                        configRefresh++
                    }
                }
                // The core is selectable whenever the *effective* emulator is RetroArch — even when the
                // emulator is inherited from the platform. Picking a core here materialises a per-game
                // override pinned to that emulator.
                if (effectiveEmu != null && effectiveEmu.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH) {
                    dev.rommcart.desktop.ui.screens.FieldDivider()
                    val installed = remember(effectiveEmu.id) { app.installedCores(effectiveEmu.id) }
                    val suggested = dev.rommcart.core.emulator.EmulatorRegistry.defaultCore(game.platformSlug)
                    val coreOptions = (listOfNotNull(suggested) + installed).distinct()
                    val currentCore = gameConfig?.coreId ?: platformConfig?.coreId ?: suggested ?: coreOptions.firstOrNull() ?: ""
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("RetroArch core", color = colors.onBase, fontSize = Tokens.FontMd)
                            Text(
                                if (gameConfig?.coreId != null) "The libretro core for this game" else "Inherited from platform — pick to override",
                                color = colors.onFaint,
                                fontSize = Tokens.FontXs,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                        if (coreOptions.isEmpty()) {
                            Text("No cores found", color = colors.onFaint, fontSize = Tokens.FontSm)
                        } else {
                            SettingsDropdown(currentCore, coreOptions.map { it to it }) { core ->
                                app.setGameEmulator(game.id, game.platformId, effectiveEmu.id, core)
                                configRefresh++
                            }
                        }
                    }
                }
                // Save directory — under the core (or the emulator when there's no core), above Reset.
                dev.rommcart.desktop.ui.screens.FieldDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Save directory", color = colors.onBase, fontSize = Tokens.FontMd)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                            Text(
                                effectiveSaveDir ?: "The emulator's default save folder",
                                color = colors.onFaint,
                                fontSize = Tokens.FontXs,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (savesInherited) {
                                Text("(inherited)", color = colors.accent, fontSize = Tokens.FontXs, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                    FilterChip("Choose folder", false, outlined = true) {
                        dev.rommcart.desktop.util.DirectoryPicker.pick("Select save folder", g.customSavesPath)?.let {
                            app.setGameSavesPath(game.id, it)
                            configRefresh++
                        }
                    }
                }
                // Reset lives at the bottom of this panel — clears every per-game override at once.
                dev.rommcart.desktop.ui.screens.FieldDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Reset to platform defaults", color = colors.onBase, fontSize = Tokens.FontMd)
                        Text("Clear this game's emulator, core and save overrides", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 3.dp))
                    }
                    FilterChip("Reset to Platform Defaults", false, enabled = hasOverride) {
                        app.resetGameToPlatformDefaults(game.id)
                        configRefresh++
                    }
                }
            }
        }

        // A full-width panel that navigates to this game's platform Settings (the defaults it inherits).
        GlassCard(Modifier.fillMaxWidth().clickable { app.openPlatformSettings(game.platformId) }) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Open Platform Settings", color = colors.onBase, fontSize = Tokens.FontMd)
                    Text("Edit the defaults this game inherits", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 3.dp))
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.onMuted)
            }
        }
    }
}

private data class TabSpec(val label: String, val tab: DetailTab?, val badge: String? = null)

/**
 * RomM-style tab bar: grey titles, the selected one stark white with a colored underline spanning its
 * text, over a hairline that runs the full width of the view.
 */
@Composable
private fun DetailTabBar(
    app: AppState,
    game: Game,
    selected: DetailTab,
    mediaCount: Int,
    noteCount: Int,
    selectedFocus: androidx.compose.ui.focus.FocusRequester,
    onSelect: (DetailTab) -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val fileCount = remember(game.id) { app.gameFiles(game).size }
    val saveCount = remember(game.id, game.localPath) { app.saveDataCount(game) }
    val specs = listOf(
        TabSpec("Overview", DetailTab.OVERVIEW),
        TabSpec("Files", DetailTab.FILES, if (fileCount > 0) "$fileCount" else null),
        TabSpec("Media", DetailTab.MEDIA, if (mediaCount > 0) "$mediaCount" else null),
        TabSpec("Notes", DetailTab.PERSONAL, if (noteCount > 0) "$noteCount" else null),
        TabSpec("Achievements", DetailTab.ACHIEVEMENTS, "${game.earnedAchievementCount}/${game.achievementCount}"),
        TabSpec("Save Data", DetailTab.SAVES, if (saveCount > 0) "$saveCount" else null),
        TabSpec("Settings", DetailTab.SETTINGS),
    )
    // Each tab reports its left/width (relative to this Box) so the single underline can slide + resize
    // to the selected tab, instead of the highlight vanishing and reappearing in place.
    val tabBounds = remember { mutableStateMapOf<DetailTab, Pair<Dp, Dp>>() }
    var barCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    Box(Modifier.fillMaxWidth().onGloballyPositioned { barCoords = it }) {
        // Full-width hairline sitting under all the tab titles.
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(colors.onFaint.copy(alpha = 0.25f)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            specs.forEach { spec ->
                val isSelected = spec.tab != null && spec.tab == selected
                TabItem(
                    spec,
                    selected = isSelected,
                    enabled = spec.tab != null,
                    barCoords = barCoords,
                    // Only the selected tab carries the requester, so trigger-switching lands focus on it.
                    focusRequester = if (isSelected) selectedFocus else null,
                    onBounds = { left, width -> spec.tab?.let { tabBounds[it] = left to width } },
                ) { spec.tab?.let(onSelect) }
            }
        }
        // The one animated underline, translating between tabs.
        val target = tabBounds[selected]
        if (target != null) {
            val animLeft by animateDpAsState(target.first, label = "tabUnderlineX")
            val animWidth by animateDpAsState(target.second, label = "tabUnderlineW")
            Box(
                Modifier.align(Alignment.BottomStart).offset(x = animLeft).width(animWidth).height(2.5.dp)
                    .drawBehind {
                        // Bleed 10px past each end of the title (draw-time, so it doesn't affect layout).
                        val bleed = 10.dp.toPx()
                        drawRoundRect(
                            color = colors.primary,
                            topLeft = androidx.compose.ui.geometry.Offset(-bleed, 0f),
                            size = androidx.compose.ui.geometry.Size(size.width + bleed * 2f, size.height),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                        )
                    },
            )
        }
    }
}

@Composable
private fun TabItem(
    spec: TabSpec,
    selected: Boolean,
    enabled: Boolean,
    barCoords: androidx.compose.ui.layout.LayoutCoordinates?,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    onBounds: (Dp, Dp) -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val density = LocalDensity.current
    val interaction = rememberInteraction()
    val hovered = enabled && interaction.isHovered()
    val focused = enabled && interaction.isHighlighted()
    // Hovering/focusing previews the active look (stark white title) without the underline, which only
    // the actually-selected tab gets.
    val active = selected || hovered || focused
    val textColor = when {
        active -> Color.White
        enabled -> colors.onMuted
        else -> colors.onFaint
    }
    Column(
        (if (enabled)
            Modifier
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .focusItem(interaction, onConfirm = onClick)
        else Modifier)
            // Size to the title so the reported width spans just this tab, not the whole row.
            .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
            .onGloballyPositioned { coords ->
                val bar = barCoords ?: return@onGloballyPositioned
                val left = bar.localPositionOf(coords, androidx.compose.ui.geometry.Offset.Zero).x
                onBounds(with(density) { left.toDp() }, with(density) { coords.size.width.toDp() })
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
        ) {
            // Reserve the bold width with an invisible SemiBold copy, so toggling the visible weight on
            // hover/selection never reflows the tabs (and thus never drifts the underline).
            Box(contentAlignment = Alignment.Center) {
                Text(spec.label, color = Color.Transparent, fontSize = Tokens.FontMd, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(spec.label, color = textColor, fontSize = Tokens.FontMd, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
            }
            spec.badge?.let { CountBadge(it, active) }
        }
        // The colored underline itself is drawn once by the parent (so it can animate between tabs);
        // this spacer just reserves its 2.5dp of height so the hairline sits in the same place.
        Spacer(Modifier.height(2.5.dp))
    }
}

@Composable
private fun CountBadge(text: String, selected: Boolean) {
    val colors = LocalRomMCartColors.current
    Box(Modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.surface).padding(horizontal = 7.dp, vertical = 1.dp)) {
        Text(text, color = if (selected) colors.onBase else colors.onFaint, fontSize = Tokens.FontXs)
    }
}

@Composable
private fun OverviewTab(app: AppState, game: Game) {
    val colors = LocalRomMCartColors.current
    // The user's own collections this game belongs to. Restricted to the same set the Collections view
    // opens on (its "My Collections" category, hidden ones excluded, pinned first then by name): the
    // derived genre / game-mode / series collections every game falls into automatically are already
    // listed as their own rows in the info grid, so tiling them here would only repeat them.
    // Collected rather than snapshotted, so editing membership from the picker panel updates this list.
    val library by app.library.collectAsState()
    val memberCollections = remember(library.collections, game.id) {
        library.collections
            .filter { game.id in it.gameIds && !it.isHidden && CollectionCategory.MINE.matches(it) }
            .sortedWith(compareByDescending<dev.rommcart.core.model.Collection> { it.isPinned }.thenBy { it.name.lowercase() })
    }
    LazyColumn {
        item {
            Text(game.summary ?: "No description available.", color = colors.onMuted, fontSize = Tokens.FontMd)
            Spacer(Modifier.height(16.dp))
            InfoGrid(app, game, memberCollections)
        }
    }
}

@Composable
private fun InfoGrid(app: AppState, game: Game, memberCollections: List<dev.rommcart.core.model.Collection>) {
    val platform = game.platformSlug
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InfoRow("Platform", platform.ifBlank { "-" })
        InfoRowList("Genres", game.genreList)
        InfoRowList("Franchises", game.franchiseList)
        InfoRowList("Companies", game.companyList)
        // IGDB calls these collections, but they are series groupings — named apart from the user's own
        // collections below, which the row at the foot of the grid covers.
        InfoRowList("Series", game.collectionList)
        game.players?.let { InfoRow("Players", it) }
        InfoRowList("Game modes", game.gameModeList)
        InfoRowList("Regions", game.regionList)
        InfoRowList("Languages", game.languageList)
        game.releaseYear?.let { InfoRow("Release year", it.toString()) }
        game.rating?.let { InfoRow("Rating", "%.1f".format(it)) }
        if (game.playTimeMinutes > 0) InfoRow("Play time", formatPlayTime(game.playTimeMinutes))
        if (game.achievementCount > 0) InfoRow("Achievements", "${game.earnedAchievementCount} / ${game.achievementCount}")
        CollectionsInfoRow(app, memberCollections)
    }
}

/**
 * Last row of the info grid: the collections this game is in, as the same cards the Collections view
 * lays out — cover mosaic, name, count and type — so they carry the identical focus chrome and confirm/
 * pin behaviour. Renders nothing when the game is in no collection.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun CollectionsInfoRow(app: AppState, collections: List<dev.rommcart.core.model.Collection>) {
    if (collections.isEmpty()) return
    val colors = LocalRomMCartColors.current
    Row {
        // Clear the card's own 6dp padding so the label sits level with the top of the artwork.
        Text(
            "Collections",
            color = colors.onFaint,
            fontSize = Tokens.FontSm,
            modifier = Modifier.width(130.dp).padding(top = 6.dp),
        )
        FlowRow(Modifier.weight(1f)) {
            collections.forEach { col ->
                CollectionCard(
                    col,
                    // Distinct from the Collections grid's id for the same collection, so whichever card
                    // the cursor is actually on owns the morph — see [CollectionCard].
                    morphSourceId = "game-detail-coll-${col.id}",
                    onOpen = { app.openCollection(col.id) },
                    onPin = { app.pinCollection(col, !col.isPinned) },
                )
            }
        }
    }
}

private fun formatPlayTime(minutes: Int): String {
    if (minutes < 60) return "$minutes min"
    val h = minutes / 60
    val m = minutes % 60
    return if (m == 0) "${h}h" else "${h}h ${m}m"
}

@Composable
private fun InfoRowList(label: String, values: List<String>) {
    if (values.isEmpty()) return
    InfoRow(label, values.joinToString(", "))
}

@Composable
private fun InfoRow(label: String, value: String) {
    val colors = LocalRomMCartColors.current
    Row {
        Text(label, color = colors.onFaint, fontSize = Tokens.FontSm, modifier = Modifier.width(130.dp))
        Text(value, color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.weight(1f))
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun AchievementsTab(achievements: List<Achievement>) {
    val colors = LocalRomMCartColors.current
    if (achievements.isEmpty()) {
        Text("No achievements found.", color = colors.onMuted)
        return
    }
    var typeFilter by remember { mutableStateOf(AchievementType.ALL) }
    var statusFilter by remember { mutableStateOf(AchievementStatus.ANY) }

    val earned = achievements.count { it.earned }
    val totalPoints = achievements.sumOf { it.points }
    val progression = achievements.count { it.type == AchievementType.PROGRESSION.value }

    val shown = remember(achievements, typeFilter, statusFilter) {
        achievements.filter { a ->
            (typeFilter.value == null || a.type == typeFilter.value) && when (statusFilter) {
                AchievementStatus.ANY -> true
                AchievementStatus.EARNED -> a.earned
                AchievementStatus.LOCKED -> !a.earned
            }
        }
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Column(Modifier.fillMaxSize()) {
        // Summary: unlocked count, points on offer, and how many are progression achievements. Inset by
        // the same 14dp the list reserves for its scrollbar so the cards line up.
        GlassCard(Modifier.fillMaxWidth().padding(end = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                AchievementStat("$earned / ${achievements.size}", "ACHIEVEMENTS", Modifier.weight(1f))
                AchievementStatDivider()
                AchievementStat("$totalPoints", "TOTAL POINTS", Modifier.weight(1f))
                AchievementStatDivider()
                AchievementStat("$progression", "PROGRESSION", Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(14.dp))
        // Type filters (single choice), a hairline separator, then the earned/locked toggles — clicking
        // the active status chip clears it back to "any".
        FlowRow(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AchievementType.entries.forEach { t ->
                FilterChip(t.label, active = typeFilter == t, outlined = true) { typeFilter = t }
            }
            Box(Modifier.padding(end = 8.dp).width(1.dp).height(30.dp).background(colors.onFaint.copy(alpha = 0.3f)))
            FilterChip("✓  Earned", active = statusFilter == AchievementStatus.EARNED, outlined = true) {
                statusFilter = if (statusFilter == AchievementStatus.EARNED) AchievementStatus.ANY else AchievementStatus.EARNED
            }
            FilterChip("⊘  Locked", active = statusFilter == AchievementStatus.LOCKED, outlined = true) {
                statusFilter = if (statusFilter == AchievementStatus.LOCKED) AchievementStatus.ANY else AchievementStatus.LOCKED
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (shown.isEmpty()) {
                Text("No achievements match these filters.", color = colors.onFaint, fontSize = Tokens.FontSm)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(end = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.id }) { a -> AchievementRow(a) }
                }
                androidx.compose.foundation.VerticalScrollbar(
                    adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
        }
    }
}

/** Type filter for the achievements list; [value] matches RA's `type` field (null = every type). */
private enum class AchievementType(val label: String, val value: String?) {
    ALL("All", null),
    PROGRESSION("Progression", "progression"),
    MISSABLE("Missable", "missable"),
    WIN_CONDITION("Win Condition", "win_condition"),
}

/** Earned/locked filter; ANY leaves the list unfiltered. */
private enum class AchievementStatus { ANY, EARNED, LOCKED }

/** One cell of the achievements summary card: a large value over a small uppercase caption. */
@Composable
private fun AchievementStat(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = LocalRomMCartColors.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = colors.onBase, fontSize = Tokens.Font2xl, fontWeight = FontWeight.Bold)
        Text(label, color = colors.onMuted, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun AchievementStatDivider() {
    val colors = LocalRomMCartColors.current
    Box(Modifier.width(1.dp).height(44.dp).background(colors.onFaint.copy(alpha = 0.25f)))
}

/** One achievement: badge art, title over description, and its point value. Locked ones read dimmer. */
@Composable
private fun AchievementRow(a: Achievement) {
    val colors = LocalRomMCartColors.current
    val badge = rememberLocalPainter(a.badgePath)
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(56.dp).aspectRatio(1f).clip(RoundedCornerShape(Tokens.RadiusMd)).background(colors.surfaceStrong)) {
                if (badge != null) {
                    androidx.compose.foundation.Image(
                        badge,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (a.earned) 1f else 0.45f },
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    a.title,
                    color = if (a.earned) colors.onBase else colors.onMuted,
                    fontSize = Tokens.FontLg,
                    fontWeight = FontWeight.Bold,
                )
                a.description?.let {
                    Text(it, color = colors.onFaint, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 2.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${a.points} pts",
                    color = if (a.earned) colors.onBase else colors.onMuted,
                    fontSize = Tokens.FontMd,
                    fontWeight = FontWeight.Bold,
                )
                a.type?.let { AchievementTypeBadge(it) }
            }
        }
    }
}

/** Colored pill marking an achievement's RA category; standard achievements render nothing. */
@Composable
private fun AchievementTypeBadge(type: String) {
    val (label, tint) = when (type) {
        AchievementType.PROGRESSION.value -> "PROGRESSION" to Tokens.ProgressionBlue
        AchievementType.MISSABLE.value -> "MISSABLE" to Tokens.TrophyAmber
        AchievementType.WIN_CONDITION.value -> "WIN CONDITION" to Tokens.Success
        else -> return
    }
    Box(
        Modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(tint.copy(alpha = 0.18f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(label, color = tint, fontSize = Tokens.FontXs, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
    }
}

@Composable
private fun SavesTab(app: AppState, game: Game) {
    val colors = LocalRomMCartColors.current
    var snapshot by remember(game.id) { mutableStateOf<dev.rommcart.core.savesync.SaveSyncEngine.SavesSnapshot?>(null) }
    var refresh by remember(game.id) { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var kind by remember(game.id) { mutableStateOf(dev.rommcart.core.model.SaveKind.SAVE) }
    // Set when a manual upload would bury another device's diverged save — the user confirms first.
    var pendingForce by remember(game.id) { mutableStateOf<dev.rommcart.core.savesync.SaveSyncEngine.ConflictDetail?>(null) }
    val connectionState by app.connectionState.collectAsState()
    val sessionExpired = connectionState is dev.rommcart.core.api.ConnectionState.SessionExpired

    LaunchedEffect(game.id, refresh) {
        snapshot = app.saveSyncEngine.snapshot(game)
    }

    val snap = snapshot

    Column(Modifier.fillMaxSize()) {
        if (snap == null) {
            Text("Loading saves...", color = colors.onMuted)
            return
        }

        if (!snap.hasEmulator) {
            Text(
                "Assign an emulator to ${game.platformSlug} (Settings > Emulators) so RomMCart knows where this game's local saves live.",
                color = Tokens.Warning,
                fontSize = Tokens.FontSm,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        } else if (!snap.emulatorAssigned) {
            Text(
                "No emulator assigned to ${game.platformSlug} — using ${snap.emulatorName} (auto-selected) for local saves/states. " +
                    "Assign one explicitly in Settings > Emulators if that's not the one you actually play this on.",
                color = Tokens.Warning,
                fontSize = Tokens.FontSm,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip("Saves", kind == dev.rommcart.core.model.SaveKind.SAVE, outlined = true) { kind = dev.rommcart.core.model.SaveKind.SAVE }
            FilterChip("States", kind == dev.rommcart.core.model.SaveKind.STATE, outlined = true) { kind = dev.rommcart.core.model.SaveKind.STATE }
            Spacer(Modifier.weight(1f))
            // snapshot() rescans local saves+states and re-fetches both from the server, so a plain
            // re-trigger covers "refresh everything" — works offline too (local rescan only).
            FilterChip(if (refreshing) "Refreshing..." else "Refresh", false, outlined = true) {
                if (!refreshing) {
                    refreshing = true
                    app.scope.launch {
                        snapshot = app.saveSyncEngine.snapshot(game)
                        refreshing = false
                    }
                }
            }
            // Follows the Saves/States toggle: the two live in different directories, and for RetroArch
            // each resolves through its own config keys and sort settings.
            if (snap.hasEmulator) {
                FilterChip("Open Local Folder", false, outlined = true) {
                    // Resolving the folder touches the filesystem (it reads retroarch.cfg and creates the
                    // directory), so keep it off the EDT rather than doing it in the click handler.
                    app.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val folder = app.saveSyncEngine.saveFolderFor(game, kind)
                        if (folder != null) app.openFolder(folder) else app.showToast("Couldn't locate that folder")
                    }
                }
            }
            if (snap.connected && game.rommId != null) {
                FilterChip(if (busy) "Working..." else "Sync now", false, outlined = true) {
                    if (!busy) {
                        busy = true
                        app.scope.launch {
                            val outcome = app.saveSyncEngine.syncGame(game)
                            refresh++; busy = false
                            app.showToast(
                                outcome.getOrNull()?.summary()
                                    ?: "Sync failed: ${outcome.exceptionOrNull()?.message ?: "unknown error"}",
                            )
                        }
                    }
                }
            }
        }

        // Text(
        //    if (kind == dev.rommcart.core.model.SaveKind.SAVE) {
        //        "\"Sync now\" reconciles saves both ways: it uploads local changes and downloads anything newer on the server."
        //    } else {
        //        "\"Sync now\" only reconciles saves. Save-states are managed per item — use Download / Upload on each state below."
        //    },
        //    color = colors.onFaint,
        //    fontSize = Tokens.FontXs,
        //    modifier = Modifier.padding(bottom = 10.dp),
        // )

        val localRecords = if (kind == dev.rommcart.core.model.SaveKind.SAVE) snap.local else snap.localStates
        val label = if (kind == dev.rommcart.core.model.SaveKind.SAVE) "saves" else "states"
        // Newest first — the server returns these in arbitrary order; updatedAt is ISO-8601 so a
        // descending string sort is chronological, putting the latest save/state at the top.
        val sortedSaves = remember(snap.server) { snap.server.sortedByDescending { it.updatedAt ?: "" } }
        val sortedStates = remember(snap.serverStates) { snap.serverStates.sortedByDescending { it.updatedAt ?: "" } }

        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Server column
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text("Server", color = colors.onMuted, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                val serverListState = androidx.compose.foundation.lazy.rememberLazyListState()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val serverError = if (kind == dev.rommcart.core.model.SaveKind.SAVE) snap.serverError else snap.serverStatesError
                    LazyColumn(state = serverListState, modifier = Modifier.fillMaxSize().padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        when {
                            snap.localOnly ->
                                item { Text("This game isn't linked to the server, so there are no server $label to sync.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                            sessionExpired ->
                                item { Text("Your session expired. Re-enter your credentials in Settings > Server to load server $label.", color = Tokens.Warning, fontSize = Tokens.FontSm) }
                            serverError != null ->
                                item { Text("Couldn't load server $label. Tap Refresh to retry.\n$serverError", color = Tokens.Warning, fontSize = Tokens.FontSm) }
                            !snap.connected ->
                                item { Text("Offline — connect to view and download server $label.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                            kind == dev.rommcart.core.model.SaveKind.SAVE && sortedSaves.isEmpty() ->
                                item { Text("No saves on the server for this game.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                            kind == dev.rommcart.core.model.SaveKind.STATE && sortedStates.isEmpty() ->
                                item { Text("No states on the server for this game.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                            kind == dev.rommcart.core.model.SaveKind.SAVE ->
                                items(sortedSaves, key = { "s-${it.id}" }) { save ->
                                    // Match by the server's own identifiers (id, then the datetime-tagged server
                                    // filename); the local untagged name is too loose to pair versions reliably.
                                    val local = localRecords.firstOrNull { it.serverSaveId == save.id || it.serverFileName == save.fileName }
                                    ServerAssetRow(
                                        fileName = save.fileName,
                                        emulator = save.emulator,
                                        slot = save.slot,
                                        fileSizeBytes = save.fileSizeBytes,
                                        updatedAt = save.updatedAt,
                                        badge = syncBadgeFor(local, save.contentHash),
                                        enabled = snap.hasEmulator && !busy,
                                    ) {
                                        busy = true
                                        app.scope.launch {
                                            app.saveSyncEngine.downloadServerSave(game, save.id)
                                                .onSuccess { app.showToast("Downloaded ${save.fileName}") }
                                                .onFailure { app.showToast("Download failed: ${it.message}") }
                                            refresh++; busy = false
                                        }
                                    }
                                }
                            else ->
                                items(sortedStates, key = { "st-${it.id}" }) { state ->
                                    // States share one filename across versions and accumulate on the server, so
                                    // match strictly by server id — a filename fallback would falsely badge every
                                    // superseded state as synced with the current local copy.
                                    val local = localRecords.firstOrNull { it.serverSaveId == state.id }
                                    ServerAssetRow(
                                        fileName = state.fileName,
                                        emulator = state.emulator,
                                        slot = null,
                                        fileSizeBytes = state.fileSizeBytes,
                                        updatedAt = state.updatedAt,
                                        // States carry no server content_hash, so this leans on the local
                                        // baseline: local hash != last-synced hash => you saved over it locally.
                                        badge = syncBadgeFor(local, state.contentHash, isState = true),
                                        enabled = snap.hasEmulator && !busy,
                                    ) {
                                        busy = true
                                        app.scope.launch {
                                            app.saveSyncEngine.downloadServerState(game, state.id)
                                                .onSuccess { app.showToast("Downloaded ${state.fileName}") }
                                                .onFailure { app.showToast("Download failed: ${it.message}") }
                                            refresh++; busy = false
                                        }
                                    }
                                }
                        }
                    }
                    androidx.compose.foundation.VerticalScrollbar(
                        adapter = androidx.compose.foundation.rememberScrollbarAdapter(serverListState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }

            // Local column
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text("Local", color = colors.onMuted, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                val localListState = androidx.compose.foundation.lazy.rememberLazyListState()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(state = localListState, modifier = Modifier.fillMaxSize().padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (localRecords.isEmpty()) {
                            item { Text(if (snap.hasEmulator) "No local $label found yet." else "No emulator assigned.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                        } else {
                            items(localRecords, key = { "l-${it.id}" }) { record ->
                                LocalSaveRow(record, canUpload = snap.connected && game.rommId != null && !busy) {
                                    busy = true
                                    app.scope.launch {
                                        if (kind == dev.rommcart.core.model.SaveKind.SAVE) {
                                            app.saveSyncEngine.uploadLocalSave(game, record)
                                                .onSuccess { result ->
                                                    if (result is dev.rommcart.core.savesync.SaveSyncEngine.ManualUploadResult.NeedsConfirmation) {
                                                        pendingForce = result.detail
                                                    } else {
                                                        app.showToast("Uploaded ${record.fileName}")
                                                    }
                                                }
                                                .onFailure { app.showToast("Upload failed: ${it.message}") }
                                        } else {
                                            app.saveSyncEngine.uploadLocalState(game, record)
                                                .onSuccess { app.showToast("Uploaded ${record.fileName}") }
                                                .onFailure { app.showToast("Upload failed: ${it.message}") }
                                        }
                                        refresh++; busy = false
                                    }
                                }
                            }
                        }
                    }
                    androidx.compose.foundation.VerticalScrollbar(
                        adapter = androidx.compose.foundation.rememberScrollbarAdapter(localListState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }
        }
    }

    pendingForce?.let { detail ->
        val from = detail.serverDeviceName?.let { "\"$it\"" } ?: "another device"
        val serverWhen = detail.serverUpdatedAt?.let { " (${shortDate(it)})" } ?: ""
        ConfirmDialog(
            title = "Replace the server's save?",
            message = "The copy of ${detail.record.fileName} on the server came from $from and has changed since this " +
                "device last synced$serverWhen — ${formatSaveBytes(detail.serverSizeBytes ?: 0).ifBlank { "unknown size" }} " +
                "there against ${formatSaveBytes(detail.localSizeBytes ?: 0).ifBlank { "unknown size" }} here. " +
                "Uploading makes your local copy the current save for every device.",
            confirmLabel = "Upload anyway",
            onConfirm = {
                val record = detail.record
                pendingForce = null
                busy = true
                app.scope.launch {
                    app.saveSyncEngine.uploadLocalSave(game, record, force = true)
                        .onSuccess { app.showToast("Uploaded ${record.fileName}") }
                        .onFailure { app.showToast("Upload failed: ${it.message}") }
                    refresh++; busy = false
                }
            },
            onCancel = { pendingForce = null },
        )
    }
}

@Composable
private fun FilesTab(app: AppState, game: Game) {
    val colors = LocalRomMCartColors.current
    if (game.rommId == null) {
        Text("This game isn't linked to a RomM server, so there are no server files to list.", color = colors.onMuted)
        return
    }

    var rom by remember(game.id) { mutableStateOf<dev.rommcart.core.api.RomMRom?>(null) }
    var error by remember(game.id) { mutableStateOf<String?>(null) }
    var loading by remember(game.id) { mutableStateOf(true) }
    var reloadKey by remember(game.id) { mutableStateOf(0) }
    // Persisted files carry the DB-tracked local download state.
    val persisted = remember(game.id, reloadKey) { app.gameFiles(game) }

    LaunchedEffect(game.id, reloadKey) {
        loading = true; error = null
        app.loadServerRom(game)
            .onSuccess { rom = it }
            .onFailure { error = it.message ?: "Failed to load files" }
        loading = false
    }

    // Server file names actually present in the game's roms folder on disk — computed here (a
    // @Composable scope) since it can't be called from within the LazyColumn's item builder.
    val onDisk = remember(rom, reloadKey) {
        rom?.files?.takeIf { it.isNotEmpty() }?.let { app.downloadedServerFiles(game, it.map { f -> f.fileName }) }.orEmpty()
    }

    Column(Modifier.fillMaxSize()) {
        // Row(
        //     Modifier.fillMaxWidth().padding(bottom = 10.dp),
        //     verticalAlignment = Alignment.CenterVertically,
        //     horizontalArrangement = Arrangement.spacedBy(8.dp),
        // ) {
        //     Text(
        //         "Files stored on the server for this game.",
        //         color = colors.onFaint,
        //         fontSize = Tokens.FontSm,
        //         modifier = Modifier.weight(1f),
        //     )
        //     FilterChip(if (loading) "Loading..." else "Refresh", false, outlined = true) { if (!loading) reloadKey++ }
        // }

        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val files = rom?.files
                when {
                    loading && rom == null -> item { Text("Loading files…", color = colors.onFaint, fontSize = Tokens.FontSm) }
                    error != null && rom == null -> item { Text("Couldn't load files. Tap Refresh to retry.\n$error", color = Tokens.Warning, fontSize = Tokens.FontSm) }
                    files.isNullOrEmpty() -> item { Text("No files reported by the server for this game.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                    else -> {
                        // On-disk presence (covers prior-session downloads the DB never recorded),
                        // unioned with any DB-tracked downloads.
                        items(files, key = { it.id }) { file ->
                            val downloaded = file.fileName in onDisk ||
                                persisted.firstOrNull { it.rommFileId == file.id }?.isDownloaded == true
                            ServerFileRow(
                                file = file,
                                downloaded = downloaded,
                                enabled = rom != null,
                                onDownload = { app.downloadServerFile(game, file.id, file.fileName, file.fileSizeBytes) },
                            )
                        }
                    }
                }
            }
            androidx.compose.foundation.VerticalScrollbar(
                adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
        }
    }
}

/** One server file: name, size/category, hash, and a Download button. */
@Composable
private fun ServerFileRow(
    file: dev.rommcart.core.api.RomMFile,
    downloaded: Boolean,
    enabled: Boolean,
    onDownload: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val highlighted = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .hoverable(interaction)
                .hoverHighlight(hovered)
                .highlightBorder(highlighted, RoundedCornerShape(Tokens.RadiusCard), Color.Transparent, 0.dp)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(file.fileName, color = colors.onBase, fontSize = Tokens.FontMd)
                val meta = buildList {
                    file.category?.takeIf { it.isNotBlank() }?.let { add(it) }
                    if (file.fileSizeBytes > 0) add(formatSaveBytes(file.fileSizeBytes))
                }.joinToString("  •  ")
                if (meta.isNotBlank()) Text(meta, color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 2.dp))
                val hashLabel = when {
                    file.md5Hash != null -> "MD5"
                    file.sha1Hash != null -> "SHA1"
                    file.crcHash != null -> "CRC"
                    else -> null
                }
                val hash = file.md5Hash ?: file.sha1Hash ?: file.crcHash
                if (hashLabel != null && hash != null) {
                    Text("$hashLabel  $hash", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 1.dp))
                }
            }
            if (downloaded) {
                Text("File on device", color = Tokens.Success, fontSize = Tokens.FontXs, modifier = Modifier.padding(end = 10.dp))
            }
            FilterChip("Download", false, enabled = enabled, outlined = true) { if (enabled) onDownload() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
/** A screenshot to display: a server [url] and/or a locally-saved file path, plus its library name. */
private data class ShotItem(val url: String?, val savedPath: String?, val fileName: String) {
    /** What the lightbox opens — the local copy if we have it, else the remote URL. */
    val source: String get() = savedPath ?: url.orEmpty()
}

@Composable
private fun MediaTab(app: AppState, game: Game, onOpenLightbox: (sources: List<String>, index: Int) -> Unit) {
    val colors = LocalRomMCartColors.current
    if (game.rommId == null) {
        Text("This game isn't linked to a RomM server, so there's no server media to show.", color = colors.onMuted)
        return
    }

    var rom by remember(game.id) { mutableStateOf<dev.rommcart.core.api.RomMRom?>(null) }
    var loading by remember(game.id) { mutableStateOf(true) }
    var reloadKey by remember(game.id) { mutableStateOf(0) }

    LaunchedEffect(game.id, reloadKey) {
        loading = true
        app.loadServerRom(game).onSuccess { rom = it }
        loading = false
    }

    val savedFiles = remember(game.id, reloadKey) { app.savedMediaFiles(game) }
    // Online: the server's screenshot list (each shown from its saved copy when present, else streamed).
    // Server unavailable (offline / fetch failed): whatever's been downloaded locally, so downloaded
    // games still show their media without a connection.
    val shots = remember(rom, savedFiles) {
        val serverUrls = rom?.let { (it.pathScreenshots + it.urlScreenshots + it.mergedScreenshots).filter { s -> s.isNotBlank() }.distinct() }.orEmpty()
        if (serverUrls.isNotEmpty()) {
            serverUrls.map { url ->
                val name = url.substringBefore('?').substringAfterLast('/').ifBlank { "screenshot.jpg" }
                ShotItem(url = url, savedPath = app.savedMediaPath(game, name), fileName = name)
            }
        } else {
            savedFiles.map { path -> ShotItem(url = null, savedPath = path, fileName = java.io.File(path).name) }
        }
    }
    // "Artwork" media from RomM (box art, marquee, logo, bezel, …), beyond screenshots. Each is a server
    // resource path shown from its saved copy when present, else streamed with a Download chip.
    val artwork = remember(rom, savedFiles) {
        rom?.artworkUrls.orEmpty().map { url ->
            val name = url.substringBefore('?').substringAfterLast('/').ifBlank { "artwork" }
            ShotItem(url = url, savedPath = app.savedMediaPath(game, name), fileName = name)
        }
    }
    // Everything the lightbox can page through, in display order (screenshots then artwork).
    val lightboxSources = remember(shots, artwork) { shots.map { it.source } + artwork.map { it.source } }
    val videoId = rom?.youtubeVideoId ?: game.youtubeVideoId
    val hasManual = game.manualUrl != null || rom?.hasManual == true || app.manualOnDisk(game)
    val serverUnavailable = rom == null

    Column(Modifier.fillMaxSize()) {
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when {
                    loading && rom == null && shots.isEmpty() -> item { Text("Loading media…", color = colors.onFaint, fontSize = Tokens.FontSm) }
                    videoId == null && shots.isEmpty() && artwork.isEmpty() && !hasManual ->
                        item {
                            Text(
                                if (serverUnavailable) "No media has been downloaded for this game, and the server is unavailable."
                                else "No media reported by the server for this game.",
                                color = colors.onFaint,
                                fontSize = Tokens.FontSm,
                            )
                        }
                    else -> {
                        if (videoId != null) {
                            item { MediaSectionLabel("Video") }
                            item { VideoCard(app, videoId) }
                        }
                        if (shots.isNotEmpty()) {
                            item { MediaSectionLabel("Screenshots") }
                            item {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    shots.forEachIndexed { i, shot ->
                                        ScreenshotTile(app = app, game = game, shot = shot, onOpen = { onOpenLightbox(lightboxSources, i) })
                                    }
                                }
                            }
                        }
                        if (artwork.isNotEmpty()) {
                            item { MediaSectionLabel("Artwork") }
                            item {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    artwork.forEachIndexed { j, art ->
                                        // Fit (not crop): artwork aspect ratios vary widely (tall box art, wide marquees).
                                        // Its lightbox index sits after all the screenshots.
                                        ScreenshotTile(app = app, game = game, shot = art, contentScale = ContentScale.Fit, onOpen = { onOpenLightbox(lightboxSources, shots.size + j) })
                                    }
                                }
                            }
                        }
                        if (hasManual) {
                            item { MediaSectionLabel("Manual") }
                            item { ManualRow(app, game) }
                        }
                    }
                }
            }
            androidx.compose.foundation.VerticalScrollbar(
                adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun MediaSectionLabel(text: String) {
    Text(text, color = LocalRomMCartColors.current.onMuted, fontSize = Tokens.FontXs, fontWeight = FontWeight.SemiBold)
}

/** Manual row: opens externally (downloading into the Manuals folder first), and tracks on-device state. */
@Composable
private fun ManualRow(app: AppState, game: Game) {
    val colors = LocalRomMCartColors.current
    var onDevice by remember(game.id) { mutableStateOf(app.manualOnDisk(game)) }
    var busy by remember(game.id) { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Game manual", color = colors.onBase, fontSize = Tokens.FontMd)
                Text("Opens externally in your PDF viewer.", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 2.dp))
            }
            if (onDevice) {
                Text("On device", color = Tokens.Success, fontSize = Tokens.FontXs, modifier = Modifier.padding(end = 10.dp))
            }
            FilterChip(if (busy) "Opening..." else "Open manual", false, outlined = true) {
                if (!busy) {
                    busy = true
                    app.scope.launch {
                        onDevice = app.openManualAwait(game)
                        busy = false
                    }
                }
            }
        }
    }
}

/** A YouTube video: thumbnail with a play overlay; clicking opens the watch page in the browser. */
@Composable
private fun VideoCard(app: AppState, videoId: String) {
    val colors = LocalRomMCartColors.current
    val painter = rememberRemoteImage("https://img.youtube.com/vi/$videoId/hqdefault.jpg", app::fetchMediaTemp)
    GlassCard(
        Modifier.width(420.dp).aspectRatio(16f / 9f)
            .clickable { app.openUrl("https://www.youtube.com/watch?v=$videoId") },
    ) {
        if (painter != null) {
            Image(painter, contentDescription = "Video thumbnail", modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(Tokens.RadiusCard)), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize().background(colors.surfaceStrong))
        }
        Box(
            Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.PlayArrow, "Play on YouTube", tint = Color.White, modifier = Modifier.size(32.dp))
        }
    }
}

/** A screenshot thumbnail: click to enlarge. Shows from the saved local copy when present (so it works
 *  offline); otherwise streams from the server with a Download chip until it's saved to the library. */
@Composable
private fun ScreenshotTile(app: AppState, game: Game, shot: ShotItem, contentScale: ContentScale = ContentScale.Crop, onOpen: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val painter = if (shot.savedPath != null) rememberLocalPainter(shot.savedPath) else rememberRemoteImage(shot.url, app::fetchMediaTemp)
    var saved by remember(shot.source) { mutableStateOf(shot.savedPath != null || app.mediaSaved(game, shot.fileName)) }
    var busy by remember(shot.source) { mutableStateOf(false) }
    val downloadUrl = shot.url
    // Zoom/grow on hover (or keyboard focus), matching box-art tiles.
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    val scale by animateFloatAsState(
        targetValue = if (focused || hovered) Tokens.FocusScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "screenshotScale",
    )
    GlassCard(
        Modifier.width(220.dp).aspectRatio(16f / 9f)
            // A zoomed tile draws above its neighbours so the enlarged image isn't overlapped.
            .zIndex(if (scale > 1f) 1f else 0f)
            .scale(scale)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null) { onOpen() },
    ) {
        if (painter != null) {
            Image(painter, contentDescription = "Screenshot", modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(Tokens.RadiusCard)), contentScale = contentScale)
        } else {
            Box(Modifier.fillMaxSize().background(colors.surfaceStrong))
        }
        // Offer Download only when there's a server URL to fetch and it isn't already saved.
        if (!saved && downloadUrl != null) {
            Box(Modifier.align(Alignment.BottomEnd).padding(6.dp)) {
                FilterChip(if (busy) "Saving..." else "Download", false, outlined = true) {
                    if (!busy) {
                        busy = true
                        app.scope.launch { saved = app.saveMediaAsset(game, downloadUrl, shot.fileName); busy = false }
                    }
                }
            }
        }
    }
}

/** Full-screen overlay showing a media asset at full size; click anywhere to dismiss. [source] is a
 *  local file path (shown offline) or a remote URL. */
@Composable
private fun MediaLightbox(app: AppState, sources: List<String>, initialIndex: Int, onDismiss: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val count = sources.size
    var index by remember(sources, initialIndex) { mutableStateOf(initialIndex.coerceIn(0, (count - 1).coerceAtLeast(0))) }
    val source = sources.getOrNull(index) ?: ""
    val isLocal = remember(source) { source.isNotBlank() && java.io.File(source).exists() }
    val painter = if (isLocal) rememberLocalPainter(source) else rememberRemoteImage(source, app::fetchMediaTemp)
    val multiple = count > 1
    // Wraps around at both ends.
    fun go(delta: Int) { if (multiple) index = (index + delta).mod(count) }

    // The lightbox OWNS input while open: Left/Right (and paging/triggers) cycle, BACK closes, and
    // everything else is swallowed so the detail view beneath never reacts.
    dev.rommcart.desktop.input.ScreenInputHandler(dev.rommcart.desktop.input.InputDispatcher.PRIORITY_MODAL) { e ->
        when (e) {
            dev.rommcart.desktop.input.InputEvent.LEFT,
            dev.rommcart.desktop.input.InputEvent.PAGE_LEFT,
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT -> { go(-1); true }
            dev.rommcart.desktop.input.InputEvent.RIGHT,
            dev.rommcart.desktop.input.InputEvent.PAGE_RIGHT,
            dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> { go(1); true }
            dev.rommcart.desktop.input.InputEvent.BACK -> { onDismiss(); true }
            else -> true // swallow the rest (confirm, up/down, quick-menu, start) while the overlay is up
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.9f)).clickable(onClick = onDismiss).padding(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (painter != null) {
            Image(painter, contentDescription = "Media preview", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Text("Loading…", color = colors.onBase, fontSize = Tokens.FontMd)
        }
        if (multiple) {
            // Prev / Next affordances + a position counter. Each arrow consumes its own click, so tapping
            // one cycles rather than dismissing (only the backdrop dismisses).
            LightboxArrow(Icons.Filled.ChevronLeft, "Previous", Modifier.align(Alignment.CenterStart)) { go(-1) }
            LightboxArrow(Icons.Filled.ChevronRight, "Next", Modifier.align(Alignment.CenterEnd)) { go(1) }
            Text(
                "${index + 1} / $count",
                color = Color.White,
                fontSize = Tokens.FontSm,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            )
        }
    }
}

/** A circular translucent prev/next control for the [MediaLightbox]. */
@Composable
private fun LightboxArrow(icon: ImageVector, desc: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.padding(8.dp).size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
            .hoverButton(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = desc, tint = Color.White, modifier = Modifier.size(30.dp))
    }
}

/** State for the full-screen media lightbox: the ordered sources to page through + which one is showing. */
private data class LightboxState(val sources: List<String>, val index: Int)

/**
 * Sync state of a server asset relative to the local copy. Determined by comparing the local
 * record's current content hash against the server's hash (saves) and against the last-synced
 * baseline hash we recorded at upload/download time (works for states too, which have no server
 * hash) — not just "a file with this name exists".
 */
private enum class SyncBadge(val label: String) {
    NONE(""),
    ON_DEVICE("On device"),
    IN_SYNC("In sync"),
    LOCAL_NEWER("Local changed"),
    SERVER_NEWER("Server newer"),
}

private fun syncBadgeFor(local: dev.rommcart.core.model.SaveSyncRecord?, serverHash: String?, isState: Boolean = false): SyncBadge {
    if (local?.localPath == null) return SyncBadge.NONE
    val localHash = local.localHash
    val baseline = local.lastUploadedHash
    return when {
        serverHash != null && localHash != null && localHash == serverHash -> SyncBadge.IN_SYNC
        // Local hasn't changed since our last sync, but the server's copy has (another device).
        serverHash != null && baseline != null && localHash == baseline && serverHash != baseline -> SyncBadge.SERVER_NEWER
        // Local content differs from what we last uploaded/downloaded -> you've saved over it locally.
        localHash != null && baseline != null && localHash != baseline -> SyncBadge.LOCAL_NEWER
        // States have no server content hash, so we can't claim a verified two-way "In sync" — only that
        // this exact server copy is the one held locally, unchanged since. Saves keep the real "In sync".
        localHash != null && baseline != null && localHash == baseline -> if (isState) SyncBadge.ON_DEVICE else SyncBadge.IN_SYNC
        else -> SyncBadge.ON_DEVICE
    }
}

/** Server-side row for either a save or a state — same shape once the type-specific fields are extracted. */
@Composable
private fun ServerAssetRow(
    fileName: String,
    emulator: String?,
    slot: String?,
    fileSizeBytes: Long,
    updatedAt: String?,
    badge: SyncBadge,
    enabled: Boolean,
    onDownload: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val highlighted = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .hoverable(interaction)
                .hoverHighlight(hovered)
                .highlightBorder(highlighted, RoundedCornerShape(Tokens.RadiusCard), Color.Transparent, 0.dp)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(fileName, color = colors.onBase, fontSize = Tokens.FontMd)
                val meta = buildList {
                    slot?.takeIf { it.isNotBlank() }?.let { add(it) }
                    emulator?.let { add(it) }
                    if (fileSizeBytes > 0) add(formatSaveBytes(fileSizeBytes))
                    updatedAt?.let { add(shortDate(it)) }
                }.joinToString("  •  ")
                if (meta.isNotBlank()) Text(meta, color = colors.onFaint, fontSize = Tokens.FontXs)
            }
            val badgeColor = when (badge) {
                SyncBadge.IN_SYNC, SyncBadge.ON_DEVICE -> Tokens.Success
                SyncBadge.LOCAL_NEWER, SyncBadge.SERVER_NEWER -> Tokens.Warning
                SyncBadge.NONE -> Tokens.Success
            }
            if (badge != SyncBadge.NONE) {
                Text(badge.label, color = badgeColor, fontSize = Tokens.FontXs, modifier = Modifier.padding(end = 8.dp))
            }
            FilterChip(if (badge == SyncBadge.NONE) "Download" else "Re-download", false) { if (enabled) onDownload() }
        }
    }
}

@Composable
private fun LocalSaveRow(
    record: dev.rommcart.core.model.SaveSyncRecord,
    canUpload: Boolean,
    onUpload: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val highlighted = interaction.isHighlighted()
    val hovered = interaction.isHovered()
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .hoverable(interaction)
                .hoverHighlight(hovered)
                .highlightBorder(highlighted, RoundedCornerShape(Tokens.RadiusCard), Color.Transparent, 0.dp)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(record.fileName, color = colors.onBase, fontSize = Tokens.FontMd)
                val meta = buildList {
                    record.slot?.takeIf { it.isNotBlank() }?.let { add(it) }
                    record.emulator?.let { add(it) }
                    if (record.localModified > 0) add(shortDate(java.time.Instant.ofEpochMilli(record.localModified).toString()))
                }.joinToString("  •  ")
                if (meta.isNotBlank()) Text(meta, color = colors.onFaint, fontSize = Tokens.FontXs)
            }
            if (canUpload) FilterChip("Upload", false, onClick = onUpload)
        }
    }
}

internal fun formatSaveBytes(bytes: Long): String {
    if (bytes <= 0) return ""
    val units = listOf("B", "KB", "MB")
    var v = bytes.toDouble(); var u = 0
    while (v >= 1024 && u < units.size - 1) { v /= 1024; u++ }
    return "%.0f %s".format(v, units[u])
}

internal fun shortDate(iso: String): String =
    iso.substringBefore('T').ifBlank { iso }.take(10)
