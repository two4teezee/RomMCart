package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.theme.ArtBackdrop
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.dragScroll
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.highlightBorderColor
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

@Composable
fun LibraryScreen(app: AppState, platformId: Long?) {
    // A platform gets the richer detail layout (header + stats + tabs); the all-library view keeps the
    // plain browser.
    if (platformId != null) {
        PlatformDetailScreen(app, platformId)
        return
    }
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Section",
        dev.rommcart.desktop.input.InputButton.Y to "Favorite",
        dev.rommcart.desktop.input.InputButton.X to "Filters",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Open",
    )
    val library by app.library.collectAsState()
    val visibleGames = remember(library) { library.allGames }
    LibraryBrowser(
        app = app,
        title = "Library",
        visibleGames = visibleGames,
        showPlatformFacet = true,
        hiddenGames = { app.hiddenGames(null) },
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * The shared Library experience: a toolbar (search, A–Z sort, grid/list, downloaded, filters), the
 * game grid/list with its alphabet index, and the docked full-height filter panel over an optional
 * blurred backdrop. Used by the platform/all-library screen and the collection detail view.
 *
 * [visibleGames] is the non-hidden pool; [hiddenGames] is folded in only when the Status filter opts
 * into "Hidden". Filter/sort/scroll/view state is remembered per host screen via rememberSaveable.
 */
@Composable
fun LibraryBrowser(
    app: AppState,
    title: String,
    visibleGames: List<Game>,
    showPlatformFacet: Boolean,
    modifier: Modifier = Modifier,
    showBackdrop: Boolean = true,
    showHeaderTitle: Boolean = true,
    hiddenGames: () -> List<Game> = { emptyList() },
) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()

    // rememberSaveable (+ the SaveableStateHolder in RootShell keyed per screen) preserves the
    // filter/sort/scroll state across navigation, so returning from a game restores this exact view.
    var filters by rememberSaveable(stateSaver = LibraryFilterStateSaver) { mutableStateOf(LibraryFilterState()) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    // X (context) opens/closes the Filters panel — cards no longer claim context (favorite moved to Y).
    dev.rommcart.desktop.input.ScreenInputHandler {
        if (it == dev.rommcart.desktop.input.InputEvent.CONTEXT_MENU) { showFilters = !showFilters; true } else false
    }
    var listView by rememberSaveable { mutableStateOf(false) }
    var listSort by rememberSaveable(stateSaver = ListSortStateSaver) { mutableStateOf(ListSortState()) }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val justifiedState = rememberLazyListState()
    // When on, covers render whole at a common height with natural widths, so the grid becomes a
    // justified, row-packed lazy layout instead of the uniform-cell IndexedGrid.
    val noCrop = LocalDoNotCropBoxArt.current

    // Hidden games are normally excluded; they're only pulled into the pool when the Status filter
    // opts in to "Hidden" (so it can then match them).
    val includeHidden = LibraryFilterOptions.HIDDEN in filters.statuses
    val baseGames = remember(visibleGames, includeHidden) {
        if (includeHidden) visibleGames + hiddenGames() else visibleGames
    }
    val options = remember(baseGames, showPlatformFacet) {
        LibraryFilterOptions(baseGames, showPlatform = showPlatformFacet) { id -> app.platformById(id)?.displayName ?: "Unknown" }
    }
    val savesIds = remember(library) { app.gamesWithSaves() }
    val stateIds = remember(library) { app.gamesWithSaveStates() }
    val games = remember(baseGames, filters, savesIds, stateIds) { baseGames.applyLibraryFilters(filters, savesIds, stateIds) }

    Box(modifier.fillMaxSize()) {
        // Backdrop (a random cover) is drawn by the window-level BackdropLayer; register it here — but
        // only when this browser owns the backdrop (the collection detail registers its own instead).
        if (showBackdrop) dev.rommcart.desktop.ui.RegisterBackdrop(rememberRandomBoxArt(games))
        // Header + body sit in a column beside the filter panel, so the panel spans the full window
        // height (top to bottom) rather than only the area below the header.
        Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxSize()) {
        // An 18dp gap sits between the toolbar and the first box-art row: 8dp here plus the grid's 10dp
        // top inset (headroom for the hover zoom). Under a header that already shows the name (the
        // platform view) the top pad also shrinks so the toolbar tucks up close under the tab bar.
        Row(Modifier.fillMaxWidth().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = if (showHeaderTitle) Tokens.ScreenHeaderTop else 14.dp, bottom = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            // fill = false keeps short titles compact (chips stay grouped next to them); long platform
            // names are capped to the leftover space and truncate instead of pushing the chips off-screen.
            // The title is suppressed when a host screen (e.g. the platform detail view) already shows the
            // name in its own header.
            if (showHeaderTitle) {
                Column(Modifier.weight(1f, fill = false).padding(end = 24.dp)) {
                    Text(
                        title,
                        color = colors.onBase,
                        fontSize = Tokens.Font3xl,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Text("${games.size} games", color = colors.onMuted, fontSize = Tokens.FontSm, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                }
            }
            LibrarySearchField(filters.searchTerm, onValueChange = { filters = filters.copy(searchTerm = it) }, modifier = Modifier.width(220.dp).padding(end = 16.dp))
            // A–Z sort as a two-sided pill: ascending (A→Z) / descending (Z→A), selecting alpha sort.
            // Disabled in list view, where sorting is driven by the clickable column headers instead.
            AlphaSortToggle(active = filters.sort == LibrarySort.ALPHA, ascending = filters.sortAscending, enabled = !listView) { asc ->
                filters = filters.copy(sort = LibrarySort.ALPHA, sortAscending = asc)
            }
            ViewModeToggle(listView) { listView = it }
            // Quick access to the Downloaded SHOW toggle; clicking flips between all and only.
            IconPillButton(Icons.Filled.Download, "Downloaded", active = filters.downloaded == TriToggle.ONLY, tooltip = "View Downloaded Only") {
                filters = filters.copy(downloaded = if (filters.downloaded == TriToggle.ONLY) TriToggle.ALL else TriToggle.ONLY)
            }
            IconPillButton(
                Icons.Filled.FilterList,
                "Filters",
                active = showFilters || filters.activeFacetCount > 0,
                badge = filters.activeFacetCount,
                tooltip = "Filter: ${filters.activeFacetCount} Active",
            ) { showFilters = !showFilters }
        }

        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (listView) {
                val sortedGames = remember(games, listSort) {
                    games.sortedForList(listSort) { id -> app.platformById(id)?.displayName ?: "" }
                }
                LibraryListView(
                    app = app,
                    games = sortedGames,
                    listState = listState,
                    onOpen = { app.openGame(it.id, sortedGames.map { g -> g.id }) },
                    onFavorite = { if (it.isHidden) app.toggleHidden(it) else app.toggleFavorite(it) },
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    // The A–Z index is meaningful whenever the list is ordered by title (it inverts to
                    // Z–A for descending).
                    showAlphabet = listSort.column == LibraryListColumn.TITLE,
                    sortColumn = listSort.column,
                    ascending = listSort.ascending,
                    onSort = { col ->
                        listSort = if (listSort.column == col) listSort.copy(ascending = !listSort.ascending)
                        else ListSortState(col, col.ascendingByDefault)
                    },
                )
            } else if (noCrop) {
                JustifiedGameGrid(
                    games = games,
                    listState = justifiedState,
                    showAlphabet = filters.sort == LibrarySort.ALPHA,
                    descending = !filters.sortAscending,
                    onOpen = { app.openGame(it.id, games.map { g -> g.id }) },
                    onSecondary = { if (it.isHidden) app.toggleHidden(it) else app.toggleFavorite(it) },
                    modifier = Modifier.weight(1f).fillMaxSize(),
                )
            } else {
                dev.rommcart.desktop.ui.IndexedGrid(
                    gridState = gridState,
                    sortKeys = games.map { it.sortTitle },
                    // Cell floor is exactly the card width — a GameCard's 6dp padding sits *inside* that
                    // width, so the card occupies cardWidth flat. This packs the grid at the same density
                    // as the home rails (which lay the same cards out edge-to-edge), keeping box art the
                    // same visual size in both. Adding padding here would spread the cards and read as a
                    // size mismatch.
                    columns = GridCells.Adaptive(minSize = LocalBoxArtWidth.current),
                    modifier = Modifier.weight(1f).fillMaxSize().padding(start = Tokens.RowPad - 6.dp),
                    showAlphabet = filters.sort == LibrarySort.ALPHA,
                    descending = !filters.sortAscending,
                ) {
                    items(games, key = { it.id }) { game ->
                        GameCard(
                            game,
                            morphSourceId = "grid-${game.id}",
                            onOpen = { app.openGame(game.id, games.map { it.id }) },
                            // Y (secondary): for a hidden game (shown via the Status=Hidden filter) the useful
                            // quick action is unhiding it; otherwise favorite/unfavorite. X (context) is left
                            // free so it opens the Filters panel at the screen level.
                            onSecondary = { if (game.isHidden) app.toggleHidden(game) else app.toggleFavorite(game) },
                        )
                    }
                }
            }
        }
        }
        if (showFilters) {
            LibraryFilterPanel(options, filters, onChange = { filters = it }, onClose = { showFilters = false })
        }
        }
    }
}

/**
 * The "Do not crop box art" grid: covers keep their natural width at a shared height. Uniform-cell lazy
 * grids can't express variable widths, so this packs games into rows (justified-gallery style) using each
 * cover's cached aspect ratio, then renders the rows in a [LazyColumn] — so it virtualizes (only visible
 * rows compose) and scales to large libraries. The A–Z fast-scroll index is preserved by mapping a
 * letter's first game to the row that holds it.
 */
@Composable
private fun JustifiedGameGrid(
    games: List<Game>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    showAlphabet: Boolean,
    descending: Boolean,
    onOpen: (Game) -> Unit,
    onSecondary: (Game) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val cardWidth = LocalBoxArtWidth.current
    // The shared art height every cover is normalised to (a 2:3 cover of this size would be this tall).
    val artHeightPx = with(density) { ((cardWidth - 12.dp) / Tokens.BoxArtRatio).toPx() }
    val cardPadPx = with(density) { 12.dp.toPx() }
    val startPadPx = with(density) { (Tokens.RowPad - 6.dp).toPx() }
    val endPadPx = with(density) { 14.dp.toPx() }

    // Read cover aspect ratios (cheap header reads, globally cached) so rows pack to real widths without
    // decoding every cover. Bumping the version after each chunk re-packs with the newly-known ratios.
    var aspectVersion by remember { mutableStateOf(0) }
    LaunchedEffect(games) {
        games.chunked(150).forEach { chunk ->
            chunk.forEach { g -> g.coverPath?.let { dev.rommcart.desktop.theme.CoverAspectCache.load(it) } }
            aspectVersion++
        }
    }
    fun aspectOf(game: Game): Float =
        dev.rommcart.desktop.theme.CoverAspectCache.cached(game.coverPath) ?: dev.rommcart.desktop.theme.DefaultCoverAspect

    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        // Width the packed rows get to fill: the box minus the start/scrollbar pads and the A–Z bar.
        val barPx = if (showAlphabet) with(density) { 36.dp.toPx() } else 0f
        val availPx = constraints.maxWidth - startPadPx - endPadPx - barPx
        // Greedily pack games into rows that fit [availPx] at the shared height. rowOfGame maps a game's
        // global index to its row, so an alphabet jump can scroll to the right row.
        val packed = remember(games, aspectVersion, availPx, artHeightPx) {
            val rows = ArrayList<List<Int>>()
            val rowOfGame = IntArray(games.size)
            var cur = ArrayList<Int>()
            var curW = 0f
            games.forEachIndexed { i, g ->
                val w = artHeightPx * aspectOf(g) + cardPadPx
                if (cur.isNotEmpty() && curW + w > availPx) { rows.add(cur); cur = ArrayList(); curW = 0f }
                rowOfGame[i] = rows.size
                cur.add(i); curW += w
            }
            if (cur.isNotEmpty()) rows.add(cur)
            rows to rowOfGame
        }
        val rows = packed.first
        val rowOfGame = packed.second

        androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(start = Tokens.RowPad - 6.dp, end = 14.dp)
                        .dragScroll(listState, Orientation.Vertical),
                    contentPadding = PaddingValues(bottom = 48.dp),
                ) {
                    // `item {}` per row (in a plain loop) registers virtualized intervals without pulling in
                    // the list `items(...)` overload, which would clash with the grid `items` import above.
                    rows.forEach { row ->
                        item(key = games[row.first()].id) {
                            androidx.compose.foundation.layout.Row {
                                row.forEach { gi ->
                                    val game = games[gi]
                                    GameCard(
                                        game,
                                        coverAspect = aspectOf(game),
                                        morphSourceId = "grid-${game.id}",
                                        onOpen = { onOpen(game) },
                                        onSecondary = { onSecondary(game) },
                                    )
                                }
                            }
                        }
                    }
                }
                androidx.compose.foundation.VerticalScrollbar(
                    adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }

            if (showAlphabet) {
                val sortKeys = remember(games) { games.map { it.sortTitle } }
                // The highlighted letter is the bucket of the first game in the top visible row.
                val current by remember(rows, sortKeys) {
                    derivedStateOf {
                        val top = listState.layoutInfo.visibleItemsInfo.firstOrNull() ?: return@derivedStateOf null
                        val gi = rows.getOrNull(top.index)?.firstOrNull() ?: return@derivedStateOf null
                        sortKeys.getOrNull(gi)?.let { dev.rommcart.desktop.ui.indexLetterOf(it) }
                    }
                }
                dev.rommcart.desktop.ui.AlphabetIndexBar(
                    sortKeys = sortKeys,
                    currentLetter = { current },
                    isScrolling = { listState.isScrollInProgress },
                    // The bar hands back a game index; scroll to the row that game sits in.
                    jumpTo = { gi -> listState.animateScrollToItem(rowOfGame.getOrElse(gi) { 0 }) },
                    reverseLetters = descending,
                )
            }
        }
    }
}

/**
 * Picks a random game's cover from [games] for a blurred backdrop, keeping the same pick as long as
 * that game stays in the (re-filtered) selection — so searching/sorting/filtering doesn't reshuffle
 * the backdrop, but a pick that drops out of view is replaced.
 */
@Composable
fun rememberRandomBoxArt(games: List<Game>): androidx.compose.ui.graphics.painter.Painter? {
    var pickedId by rememberSaveable { mutableStateOf(-1L) }
    val picked = remember(games, pickedId) {
        games.firstOrNull { it.id == pickedId && !it.coverPath.isNullOrBlank() }
            ?: games.filter { !it.coverPath.isNullOrBlank() }.randomOrNull()
    }
    LaunchedEffect(picked?.id) { picked?.let { pickedId = it.id } }
    return dev.rommcart.desktop.theme.rememberLocalPainter(picked?.coverPath)
}

/** Two-sided A–Z sort pill: ascending / descending, styled like the grid/list switcher. */
@Composable
fun AlphaSortToggle(active: Boolean, ascending: Boolean, enabled: Boolean = true, onSelect: (Boolean) -> Unit) {
    val colors = LocalRomMCartColors.current
    Row(
        Modifier.padding(end = 8.dp).clip(RoundedCornerShape(Tokens.RadiusPill))
            .border(1.dp, colors.onMuted.copy(alpha = if (enabled) 0.4f else 0.15f), RoundedCornerShape(Tokens.RadiusPill)),
    ) {
        SegmentIconButton(Icons.Filled.ArrowUpward, "Sort A to Z", active = active && ascending, enabled = enabled, tooltip = "Sort Ascending") { onSelect(true) }
        SegmentIconButton(Icons.Filled.ArrowDownward, "Sort Z to A", active = active && !ascending, enabled = enabled, tooltip = "Sort Descending") { onSelect(false) }
    }
}

/** Segmented grid/list view switcher for the Library. */
@Composable
fun ViewModeToggle(listView: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalRomMCartColors.current
    Row(
        Modifier.padding(end = 8.dp).clip(RoundedCornerShape(Tokens.RadiusPill))
            .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusPill)),
    ) {
        SegmentIconButton(Icons.Filled.GridView, "Grid view", active = !listView, tooltip = "Grid View") { onChange(false) }
        SegmentIconButton(Icons.AutoMirrored.Filled.ViewList, "List view", active = listView, tooltip = "Table View") { onChange(true) }
    }
}

/** A pill button containing only an [icon] (Downloaded / Filters), with an optional count [badge]. */
@Composable
fun IconPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    active: Boolean,
    badge: Int = 0,
    tooltip: String? = null,
    onClick: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val hovered = interaction.isHovered()
    Box(Modifier.padding(end = 8.dp)) {
        dev.rommcart.desktop.ui.Tooltip(tooltip) {
            Box(
                Modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
                    .background(if (active) colors.primary else colors.surface)
                    .hoverHighlight(hovered && !active)
                    .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusPill))
                    .hoverable(interaction)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(icon, contentDescription = desc, tint = if (active) Color.White else colors.onMuted, modifier = Modifier.size(20.dp))
            }
        }
        if (badge > 0) {
            // Contrasts on both the active (primary) and inactive (surface) button backgrounds.
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp)
                    .size(16.dp).clip(RoundedCornerShape(Tokens.RadiusPill)).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Text("$badge", color = colors.primary, fontSize = Tokens.FontXs, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** One icon segment inside a bordered pill (the pill owns the border; the active segment fills primary). */
@Composable
internal fun SegmentIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, active: Boolean, enabled: Boolean = true, tooltip: String? = null, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val hovered = enabled && interaction.isHovered()
    dev.rommcart.desktop.ui.Tooltip(tooltip) {
        Box(
            Modifier.background(if (active && enabled) colors.primary else androidx.compose.ui.graphics.Color.Transparent)
                .hoverHighlight(hovered && !(active && enabled))
                .hoverable(interaction, enabled = enabled)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                icon,
                contentDescription = desc,
                tint = if (!enabled) colors.onFaint else if (active) androidx.compose.ui.graphics.Color.White else colors.onMuted,
                modifier = Modifier.width(20.dp),
            )
        }
    }
}

/**
 * The app's standard pill button / filter chip. Carries the resting [colors.outline] hairline border by
 * default (the standardized button look) — pass [outlined] = false only for a chip nested in an already
 * bordered container (a segmented control), so it doesn't double up.
 */
@Composable
fun FilterChip(label: String, active: Boolean, enabled: Boolean = true, outlined: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    // Highlight on controller/keyboard focus, or on mouse hover when the user opted into hover
    // highlighting — same treatment as the Prev/Next game buttons.
    val focused = enabled && interaction.isHighlighted()
    val hovered = enabled && interaction.isHovered()
    Box(
        modifier.padding(end = 8.dp)
            .focusGlow(interaction, RoundedCornerShape(Tokens.RadiusPill))
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(if (active && enabled) colors.primary else if (focused) colors.surfaceStrong else colors.surface)
            .hoverHighlight(hovered && !(active && enabled) && !focused)
            .highlightBorder(
                focused,
                RoundedCornerShape(Tokens.RadiusPill),
                idleColor = if (outlined) colors.outline else Color.Transparent,
                idleWidth = if (outlined) 1.dp else 0.dp,
            )
            .focusItem(interaction, onConfirm = { if (enabled) onClick() })
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            color = if (!enabled) colors.onFaint else if (active) androidx.compose.ui.graphics.Color.White else colors.onMuted,
            fontSize = Tokens.FontSm,
        )
    }
}
