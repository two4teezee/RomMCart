package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PushPin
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
        val col = app.collectionById(collectionId)
        if (col != null) CollectionDetailScreen(app, col)
        return
    }

    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Section",
        dev.rommcart.desktop.input.InputButton.Y to "Pin",
        dev.rommcart.desktop.input.InputButton.B to "Back",
        dev.rommcart.desktop.input.InputButton.A to "Open",
    )
    val colors = LocalRomMCartColors.current
    // rememberSaveable (+ RootShell's SaveableStateHolder) keeps search/sort/view/scroll across navigation.
    var searchTerm by rememberSaveable { mutableStateOf("") }
    var sortAscending by rememberSaveable { mutableStateOf(true) }
    var showHiddenOnly by rememberSaveable { mutableStateOf(false) }
    var listView by rememberSaveable { mutableStateOf(false) }
    var listSort by rememberSaveable(stateSaver = CollectionListSortSaver) { mutableStateOf(CollectionListSort()) }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    val filtered = remember(library.collections, searchTerm, showHiddenOnly) {
        var list = library.collections.filter { it.isHidden == showHiddenOnly }
        if (searchTerm.isNotBlank()) list = list.filter { it.name.contains(searchTerm, ignoreCase = true) }
        list
    }
    // The grid + alphabet index follow the name sort pill; the list view sorts by its columns.
    val gridCollections = remember(filtered, sortAscending) {
        if (sortAscending) filtered.sortedBy { it.name.lowercase() } else filtered.sortedByDescending { it.name.lowercase() }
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
        // An 18dp gap between the toolbar and the first collection tile, matching the library views: 8dp
        // here plus the grid's 10dp top inset (headroom for the hover zoom).
        Row(Modifier.fillMaxWidth().padding(start = Tokens.RowPad, end = Tokens.RowPad, top = Tokens.RowPad, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.padding(end = 24.dp)) {
                Text("Collections", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                Text("${filtered.size} collections", color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 2.dp))
            }
            LibrarySearchField(
                searchTerm,
                onValueChange = { searchTerm = it },
                modifier = Modifier.width(220.dp).padding(end = 16.dp),
                placeholder = "Search collections...",
            )
            // Disabled in list view, where sorting is driven by the clickable column headers instead.
            AlphaSortToggle(active = true, ascending = sortAscending, enabled = !listView) { asc -> sortAscending = asc }
            ViewModeToggle(listView) { listView = it }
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
                columns = GridCells.Adaptive(220.dp),
                modifier = Modifier.fillMaxSize().padding(start = Tokens.RowPad - 6.dp),
                showAlphabet = true,
                descending = !sortAscending,
            ) {
                items(gridCollections, key = { "${it.type}-${it.id}" }) { col ->
                    CollectionTile(col, onOpen = { app.openCollection(col.id) }, onPin = { app.pinCollection(col, !col.isPinned) })
                }
            }
        }
        }
    }
}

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

@Composable
private fun CollectionTile(col: Collection, onOpen: () -> Unit, onPin: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    // Accent border on controller focus / mouse hover (per the highlight settings) — the glow was already
    // here; this adds the matching border so collection tiles highlight like every other card.
    val highlighted = interaction.isHighlighted()
    val scale by animateFloatAsState(
        targetValue = if (focused || hovered) Tokens.FocusScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "collectionScale",
    )
    val cover = rememberLocalPainter(col.coverPath)
    val shape = RoundedCornerShape(Tokens.RadiusCard)
    Box(
        Modifier.padding(6.dp).scale(scale).fillMaxWidth().height(120.dp)
            .focusGlow(interaction, shape)
            .hoverBackdrop(col.coverPath?.let { BackdropSource(coverPath = it) })
            .clip(shape)
            .background(if (focused) colors.surfaceStrong else colors.surface)
            .highlightBorder(highlighted, shape, androidx.compose.ui.graphics.Color.Transparent, 0.dp)
            .focusItem(interaction, onConfirm = onOpen, onSecondary = onPin)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Mosaic thumbnail tiled from up to four member covers (falls back to a blank tile). Tagged
            // as the morph source into the expanded collection view's cover.
            Box(
                Modifier.fillMaxHeight().aspectRatio(2f / 3f)
                    .collectionCoverSharedElement(col.id)
                    .clip(RoundedCornerShape(8.dp)).background(colors.base),
            ) {
                if (cover != null) {
                    androidx.compose.foundation.Image(
                        cover,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(col.name, color = colors.onBase, fontWeight = FontWeight.SemiBold, fontSize = Tokens.FontLg, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("${col.gameIds.size} games", color = colors.onFaint, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 4.dp))
                val typeLabel = when (col.type) {
                    CollectionType.VIRTUAL -> "Auto"
                    CollectionType.SMART -> "Smart"
                    CollectionType.FAVORITE -> "Favorites"
                    CollectionType.USER -> "Custom"
                }
                Text(typeLabel, color = colors.accent, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (col.isPinned) {
            Icon(Icons.Filled.PushPin, contentDescription = "Pinned", tint = colors.primary, modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}
