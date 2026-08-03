package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Collection
import dev.rommcart.core.model.CollectionType
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.theme.ArtBackdrop
import dev.rommcart.desktop.theme.BoxArtTile
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.hoverBackdrop
import dev.rommcart.desktop.ui.collectionCoverSharedElement
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

@Composable
fun CollectionsScreen(app: AppState, collectionId: Long? = null) {
    val library by app.library.collectAsState()

    if (collectionId != null) {
        dev.rommcart.desktop.ui.hints.ScreenHints(
            dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
            dev.rommcart.desktop.input.InputButton.Y to "Favorite",
            dev.rommcart.desktop.input.InputButton.B to "Back",
            dev.rommcart.desktop.input.InputButton.A to "Open",
        )
        // Keyed on `library` so pin/hide toggles (which call reloadLibrary) re-read the fresh row and
        // the detail actions reflect the new state immediately.
        val col = remember(library) { app.collectionById(collectionId) }
        if (col != null) CollectionDetailScreen(app, col)
        return
    }

    var tab by remember { mutableStateOf(CollectionsTab.COLLECTIONS) }
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LT_RT to "Tabs",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Section",
        dev.rommcart.desktop.input.InputButton.Y to "Pin",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Open",
    )
    // Triggers step between the two tabs, matching the platform detail view.
    dev.rommcart.desktop.input.ScreenInputHandler {
        when (it) {
            dev.rommcart.desktop.input.InputEvent.TRIGGER_LEFT -> { tab = CollectionsTab.COLLECTIONS; true }
            dev.rommcart.desktop.input.InputEvent.TRIGGER_RIGHT -> { tab = CollectionsTab.SYNC; true }
            else -> false
        }
    }
    val colors = LocalRomMCartColors.current
    // rememberSaveable (+ RootShell's SaveableStateHolder) keeps search/sort/view/scroll across navigation.
    var searchTerm by rememberSaveable { mutableStateOf("") }
    var sortAscending by rememberSaveable { mutableStateOf(true) }
    var showHiddenOnly by rememberSaveable { mutableStateOf(false) }
    var selectedCategories by rememberSaveable(stateSaver = CollectionCategoriesSaver) { mutableStateOf(setOf(CollectionCategory.MINE)) }
    var listView by rememberSaveable { mutableStateOf(false) }
    var listSort by rememberSaveable(stateSaver = CollectionListSortSaver) { mutableStateOf(CollectionListSort()) }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    val filtered = remember(library.collections, searchTerm, showHiddenOnly, selectedCategories) {
        var list = library.collections.filter { c -> c.isHidden == showHiddenOnly && selectedCategories.any { it.matches(c) } }
        if (searchTerm.isNotBlank()) list = list.filter { it.name.contains(searchTerm, ignoreCase = true) }
        list
    }
    // Pinned collections always lead; the rest follow the name sort pill. The list view sorts by columns
    // (also pinned-first, in sortedForList).
    val gridCollections = remember(filtered, sortAscending) {
        val byName = compareBy<Collection> { it.name.lowercase() }
        val directional = if (sortAscending) byName else byName.reversed()
        filtered.sortedWith(compareByDescending<Collection> { it.isPinned }.then(directional))
    }
    val listCollections = remember(filtered, listSort) { filtered.sortedForList(listSort) }

    // A random blurred box-art backdrop drawn from the games across the displayed collections. Filter
    // the already-loaded library in memory — never fetch per game id on the composition thread.
    val backdropGames = remember(filtered, library.allGames) {
        val ids = filtered.flatMapTo(HashSet()) { it.gameIds }
        library.allGames.filter { it.id in ids }
    }
    Box(Modifier.fillMaxSize()) {
        dev.rommcart.desktop.ui.RegisterBackdrop(rememberRandomBoxArt(backdropGames))
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = Tokens.ScreenHeaderTop)) {
                Text("Collections", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                Text("${filtered.size} collections", color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(12.dp))
                dev.rommcart.desktop.ui.UnderlineTabBar(
                    tabs = listOf(CollectionsTab.COLLECTIONS to "Collections", CollectionsTab.SYNC to "Sync Settings"),
                    selected = tab,
                    onSelect = { tab = it },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    CollectionsTab.COLLECTIONS -> Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            LibrarySearchField(
                                searchTerm,
                                onValueChange = { searchTerm = it },
                                modifier = Modifier.width(220.dp).padding(end = 16.dp),
                                placeholder = "Search collections...",
                            )
                            // Disabled in list view, where sorting is driven by the clickable column headers instead.
                            AlphaSortToggle(active = true, ascending = sortAscending, enabled = !listView) { asc -> sortAscending = asc }
                            ViewModeToggle(listView) { listView = it }
                            // Grouping filter: which kinds of collections to show. A multi-select segmented
                            // pill (like the view toggle) between the view toggle and the hidden toggle.
                            CollectionCategoryToggle(selectedCategories) { cat ->
                                selectedCategories = selectedCategories.toMutableSet().apply { if (!add(cat)) remove(cat) }
                            }
                            IconPillButton(
                                if (showHiddenOnly) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                "Hidden collections",
                                active = showHiddenOnly,
                            ) { showHiddenOnly = !showHiddenOnly }
                        }
                        if (listView) {
                            CollectionListView(
                                collections = listCollections,
                                listState = listState,
                                onOpen = { app.openCollection(it.id) },
                                onPin = { app.pinCollection(it, !it.isPinned) },
                                sortColumn = listSort.column,
                                ascending = listSort.ascending,
                                onSort = { col ->
                                    listSort = if (listSort.column == col) listSort.copy(ascending = !listSort.ascending)
                                    else CollectionListSort(col, col.ascendingByDefault)
                                },
                                showAlphabet = listSort.column == CollectionListColumn.NAME,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            dev.rommcart.desktop.ui.IndexedGrid(
                                gridState = gridState,
                                sortKeys = gridCollections.map { it.name },
                                // Same cell floor as the library grid: a card's 6dp padding sits inside the
                                // box-art width, so collections pack at the density games do and the two
                                // views' artwork reads at one size.
                                columns = GridCells.Adaptive(minSize = LocalBoxArtWidth.current),
                                modifier = Modifier.fillMaxSize().padding(start = Tokens.RowPad - 6.dp),
                                showAlphabet = true,
                                descending = !sortAscending,
                            ) {
                                items(gridCollections, key = { "${it.type}-${it.id}" }) { col ->
                                    CollectionCard(
                                        col,
                                        morphSourceId = "coll-grid-${col.id}",
                                        onOpen = { app.openCollection(col.id) },
                                        onPin = { app.pinCollection(col, !col.isPinned) },
                                    )
                                }
                            }
                        }
                    }
                    CollectionsTab.SYNC -> CollectionSyncSettings(
                        app,
                        Modifier.fillMaxSize().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = 14.dp, bottom = Tokens.RowPad),
                    )
                }
            }
        }
    }
}

private enum class CollectionsTab { COLLECTIONS, SYNC }

@Composable
private fun CollectionDetailScreen(app: AppState, col: Collection) {
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()
    // Re-read the collection's games so state updates (download/hide) reflect without navigating away.
    // One batched query (incl. hidden games) rather than a DB round-trip per id.
    val allGames = remember(library, col.id, col.gameIds) { app.gamesByIds(col.gameIds) }
    val visibleGames = remember(allGames) { allGames.filter { !it.isHidden } }

    Box(Modifier.fillMaxSize()) {
        // A random game's art from the collection, falling back to the collection's own cover.
        val gameArt = rememberRandomBoxArt(visibleGames)
        val fallback = rememberLocalPainter(col.coverPath)
        dev.rommcart.desktop.ui.RegisterBackdrop(gameArt ?: fallback)

        Row(Modifier.fillMaxSize()) {
            // Cover + actions column.
            Column(
                Modifier.width(300.dp).fillMaxHeight().padding(Tokens.RowPad).verticalScroll(rememberScrollState()),
            ) {
                // The morph target: pairs with the grid tile's thumbnail on expand.
                BoxArtTile(rememberLocalPainter(col.coverPath), col.name, focused = false, modifier = Modifier.collectionCoverSharedElement(col.id).fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                PrimaryAction("Download All", Icons.Filled.Download) { app.downloadCollection(col) }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryAction(
                        if (col.isPinned) "Unpin" else "Pin",
                        Icons.Filled.PushPin,
                        selected = col.isPinned,
                    ) { app.pinCollection(col, !col.isPinned) }
                    SecondaryAction(
                        if (col.isHidden) "Unhide" else "Hide",
                        if (col.isHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    ) { app.toggleCollectionHidden(col) }
                }
                col.description?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(16.dp))
                    Text(it, color = colors.onMuted, fontSize = Tokens.FontSm)
                }
            }

            // The full Library toolbar + grid/list + filter panel, scoped to this collection's games.
            LibraryBrowser(
                app = app,
                title = col.name,
                visibleGames = visibleGames,
                showPlatformFacet = true,
                showBackdrop = false,
                hiddenGames = { allGames.filter { it.isHidden } },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

/**
 * A collection as a box-art card, laid out exactly like a [GameCard] in the library: the composed mosaic
 * cover (already rendered 2:3 by `CollectionCoverComposer`) at the current box-art size, its name
 * underneath, and the same focus zoom, glow, highlight border and hover backdrop. The one rendering of a
 * collection as a card — the Collections grid and the game detail view's membership row both use it, so
 * they stay identical (open on confirm, pin on secondary).
 *
 * [morphSourceId] is a unique per-instance id (e.g. "coll-grid-7") that enables the cover morph into the
 * expanded collection view, exactly as [GameCard] does for a ROM cover. Only the last hovered/focused
 * card paints the shared key, which is what keeps it unique: the same collection can be on screen twice
 * at once — the Collections grid and a game's overview row — and a card for the collection a game was
 * opened *from* would otherwise collide with the collection view's own cover mid-transition. Null (the
 * default) = no morph.
 */
@Composable
internal fun CollectionCard(col: Collection, morphSourceId: String? = null, onOpen: () -> Unit, onPin: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val cardWidth = LocalBoxArtWidth.current
    val noCrop = LocalDoNotCropBoxArt.current
    // The mosaic is composed at a true 2:3, so "no crop" changes nothing about its shape — it only moves
    // the card to sizing by height, which is what keeps it in step with the game cards beside it.
    val artHeight = (cardWidth - 12.dp) / Tokens.BoxArtRatio
    val badgeScale = (cardWidth / 150.dp).coerceIn(0.8f, 1.4f)
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    val highlighted = interaction.isHighlighted()
    val scale by animateFloatAsState(
        targetValue = if (focused || hovered) Tokens.FocusScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "collectionScale",
    )
    val cover = rememberLocalPainter(col.coverPath)

    // Pre-tag the hovered/focused card as the morph source — a frame or more before the click — so the
    // cover is already a shared element on the transition's first frame and the morph plays in full.
    val cursorHere = focused || hovered
    androidx.compose.runtime.LaunchedEffect(cursorHere, morphSourceId) {
        if (cursorHere && morphSourceId != null) dev.rommcart.desktop.ui.clickedMorphSource.value = morphSourceId
    }
    val morphEnabled = morphSourceId != null && morphSourceId == dev.rommcart.desktop.ui.clickedMorphSource.value

    Column(
        Modifier.width(cardWidth)
            // A zoomed card draws above its neighbours, so the enlarged art is never clipped by the cards
            // composed after it.
            .zIndex(if (scale > 1f) 1f else 0f)
            .padding(6.dp)
            .hoverBackdrop(col.coverPath?.let { BackdropSource(coverPath = it) })
            // Claim the morph on activation too, so a confirm that never passed through hover (controller
            // focus arriving with the click) still morphs.
            .focusItem(
                interaction,
                onConfirm = { morphSourceId?.let { dev.rommcart.desktop.ui.clickedMorphSource.value = it }; onOpen() },
                onSecondary = onPin,
            ),
    ) {
        // Glow traces the art only (not the name below it), on its own layer scaled in lockstep with the
        // tile — otherwise the focus zoom grows the art over the glow and hides it.
        Box {
            Box(
                Modifier.matchParentSize()
                    .scale(scale)
                    .focusGlow(interaction, RoundedCornerShape(Tokens.RadiusArt)),
            )
            BoxArtTile(
                painter = cover,
                title = col.name,
                focused = highlighted,
                hovered = hovered,
                crop = !noCrop,
                aspectOverride = Tokens.BoxArtRatio,
                scaleOverride = scale,
                highlightColor = dev.rommcart.desktop.ui.highlightBorderColor(),
                highlightWidth = dev.rommcart.desktop.ui.highlightBorderWidth(),
                interactionSource = interaction,
                modifier = (if (noCrop) Modifier.height(artHeight) else Modifier.fillMaxWidth())
                    .then(Modifier.collectionCoverSharedElement(if (morphEnabled) col.id else null)),
            )
            // Pinned marker, in the corner a game card gives its platform badge, and scaled the same way
            // so it stays proportional across Small/Normal/Large.
            if (col.isPinned) {
                Box(
                    Modifier.align(Alignment.TopEnd)
                        .padding(6.dp * badgeScale)
                        .clip(CircleShape)
                        .background(colors.scrim)
                        .padding(4.dp * badgeScale),
                ) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = "Pinned",
                        tint = colors.primary,
                        modifier = Modifier.size(15.dp * badgeScale),
                    )
                }
            }
        }
        Text(
            col.name,
            color = if (focused || hovered) colors.onBase else colors.onMuted,
            fontSize = Tokens.FontSm,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/**
 * The Collections view's grouping filters (multi-select). "Pinned" shows pinned collections; "My
 * Collections" gathers the user's own and server-shared ones; the rest surface the locally-derived
 * groupings. Legacy [CollectionType.VIRTUAL] rows (pre-split, always genres) fall under Genres so
 * nothing disappears before the next library sync.
 */
enum class CollectionCategory(val label: String, val icon: ImageVector, val matches: (Collection) -> Boolean) {
    PINNED("Pinned", Icons.Filled.PushPin, { it.isPinned }),
    MINE("My Collections", Icons.Filled.Bookmarks, { it.type == CollectionType.USER || it.type == CollectionType.SMART || it.type == CollectionType.FAVORITE }),
    GENRES("Genres", Icons.Filled.Category, { it.type == CollectionType.GENRE || it.type == CollectionType.VIRTUAL }),
    GAME_MODES("Game Modes", Icons.Filled.SportsEsports, { it.type == CollectionType.GAME_MODE }),
    SERIES("Series", Icons.Filled.Layers, { it.type == CollectionType.FRANCHISE }),
}

/**
 * Multi-select segmented pill of the [CollectionCategory] filters; icons only, each with its label as
 * tooltip. A collection shows if it matches any active filter; [onToggle] flips one filter on/off.
 */
@Composable
private fun CollectionCategoryToggle(selected: Set<CollectionCategory>, onToggle: (CollectionCategory) -> Unit) {
    val colors = LocalRomMCartColors.current
    Row(
        Modifier.padding(end = 8.dp).clip(RoundedCornerShape(Tokens.RadiusPill))
            .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusPill)),
    ) {
        CollectionCategory.entries.forEach { cat ->
            SegmentIconButton(cat.icon, cat.label, active = cat in selected, tooltip = cat.label) { onToggle(cat) }
        }
    }
}

private val CollectionCategoriesSaver =
    androidx.compose.runtime.saveable.Saver<Set<CollectionCategory>, String>(
        save = { it.joinToString(",") { c -> c.name } },
        restore = { s -> if (s.isBlank()) emptySet() else s.split(",").mapNotNull { runCatching { CollectionCategory.valueOf(it) }.getOrNull() }.toSet() },
    )
