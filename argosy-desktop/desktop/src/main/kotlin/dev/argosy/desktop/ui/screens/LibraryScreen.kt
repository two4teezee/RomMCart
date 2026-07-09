package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.core.model.Game
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.app.Screen
import dev.argosy.desktop.theme.ArtBackdrop
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens
import dev.argosy.desktop.ui.focusItem
import dev.argosy.desktop.ui.isFocused
import dev.argosy.desktop.ui.rememberInteraction

@Composable
fun LibraryScreen(app: AppState, platformId: Long?) {
    val colors = LocalArgosyColors.current
    val library by app.library.collectAsState()
    val settings by app.settingsFlow.collectAsState()

    val platform = platformId?.let { app.platformById(it) }
    val title = platform?.displayName ?: "Library"

    // rememberSaveable (+ the SaveableStateHolder in RootShell keyed per screen) preserves the
    // filter/sort/scroll state across navigation, so returning from a game restores this exact view.
    // Each platform screen and the all-library view get their own saved slot via the screen key.
    var filters by rememberSaveable(stateSaver = LibraryFilterStateSaver) { mutableStateOf(LibraryFilterState()) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showHiddenOnly by rememberSaveable { mutableStateOf(false) }
    var listView by rememberSaveable { mutableStateOf(false) }
    var listSort by rememberSaveable(stateSaver = ListSortStateSaver) { mutableStateOf(ListSortState()) }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    val baseGames = remember(library, platformId, showHiddenOnly) {
        if (showHiddenOnly) {
            app.hiddenGames(platformId)
        } else if (platformId != null) {
            app.gamesForPlatform(platformId)
        } else {
            library.allGames
        }
    }
    val options = remember(baseGames, platformId) {
        LibraryFilterOptions(baseGames, showPlatform = platformId == null) { id -> app.platformById(id)?.displayName ?: "Unknown" }
    }
    val games = remember(baseGames, filters) { baseGames.applyLibraryFilters(filters) }

    Box(Modifier.fillMaxSize().background(colors.base)) {
        ArtBackdrop(rememberRandomBoxArt(games))
        Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(Tokens.RowPad), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            // fill = false keeps short titles compact (chips stay grouped next to them); long platform
            // names are capped to the leftover space and truncate instead of pushing the chips off-screen.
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
            LibrarySearchField(filters.searchTerm, onValueChange = { filters = filters.copy(searchTerm = it) }, modifier = Modifier.width(220.dp).padding(end = 16.dp))
            FilterChip("A-Z", filters.sort == LibrarySort.ALPHA, outlined = true) { filters = filters.copy(sort = LibrarySort.ALPHA) }
            FilterChip("Recent", filters.sort == LibrarySort.RECENT, outlined = true) { filters = filters.copy(sort = LibrarySort.RECENT) }
            FilterChip("Favorites", filters.favoritesOnly, outlined = true) { filters = filters.copy(favoritesOnly = !filters.favoritesOnly) }
            FilterChip("Downloaded", filters.downloadedOnly, outlined = true) { filters = filters.copy(downloadedOnly = !filters.downloadedOnly) }
            FilterChip("Hidden", showHiddenOnly, outlined = true) { showHiddenOnly = !showHiddenOnly }
            FilterChip(
                if (filters.activeFacetCount > 0) "Filters (${filters.activeFacetCount})" else "Filters",
                showFilters || filters.activeFacetCount > 0,
                outlined = true,
            ) { showFilters = !showFilters }
            ViewModeToggle(listView) { listView = it }
        }

        Row(Modifier.fillMaxSize()) {
            if (listView) {
                val sortedGames = remember(games, listSort) {
                    games.sortedForList(listSort) { id -> app.platformById(id)?.displayName ?: "" }
                }
                LibraryListView(
                    app = app,
                    games = sortedGames,
                    listState = listState,
                    onOpen = { app.openGame(it.id, sortedGames.map { g -> g.id }) },
                    onFavorite = { if (showHiddenOnly) app.toggleHidden(it) else app.toggleFavorite(it) },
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
            } else {
                dev.argosy.desktop.ui.IndexedGrid(
                    gridState = gridState,
                    sortKeys = games.map { it.sortTitle },
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    modifier = Modifier.weight(1f).fillMaxSize().padding(start = Tokens.RowPad - 6.dp),
                    showAlphabet = filters.sort == LibrarySort.ALPHA,
                ) {
                    items(games, key = { it.id }) { game ->
                        GameCard(
                            game,
                            onOpen = { app.openGame(game.id, games.map { it.id }) },
                            // While browsing hidden games, the useful quick action is unhiding them
                            // rather than favoriting — there'd otherwise be no way to unhide short
                            // of visiting the detail page for a game the grid doesn't even show.
                            onContext = { if (showHiddenOnly) app.toggleHidden(game) else app.toggleFavorite(game) },
                        )
                    }
                }
            }

            if (showFilters) {
                // Tell the shell a right panel is open so it hides the nav arrows behind us.
                androidx.compose.runtime.DisposableEffect(Unit) {
                    app.setRightPanelOpen(true)
                    onDispose { app.setRightPanelOpen(false) }
                }
                LibraryFilterPanel(options, filters, onChange = { filters = it })
            }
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
    return dev.argosy.desktop.theme.rememberLocalPainter(picked?.coverPath)
}

/** Segmented grid/list view switcher for the Library. */
@Composable
private fun ViewModeToggle(listView: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalArgosyColors.current
    Row(
        Modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
            .border(1.dp, colors.onMuted.copy(alpha = 0.4f), RoundedCornerShape(Tokens.RadiusPill)),
    ) {
        ViewModeButton(Icons.Filled.GridView, "Grid view", active = !listView) { onChange(false) }
        ViewModeButton(Icons.AutoMirrored.Filled.ViewList, "List view", active = listView) { onChange(true) }
    }
}

@Composable
private fun ViewModeButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, active: Boolean, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    Box(
        Modifier.background(if (active) colors.primary else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(
            icon,
            contentDescription = desc,
            tint = if (active) androidx.compose.ui.graphics.Color.White else colors.onMuted,
            modifier = Modifier.width(20.dp),
        )
    }
}

@Composable
fun FilterChip(label: String, active: Boolean, enabled: Boolean = true, outlined: Boolean = false, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = enabled && interaction.isFocused()
    Box(
        Modifier.padding(end = 8.dp)
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(if (active && enabled) colors.primary else if (focused) colors.surfaceStrong else colors.surface)
            .then(if (outlined) Modifier.border(1.dp, colors.onMuted.copy(alpha = 0.4f), RoundedCornerShape(Tokens.RadiusPill)) else Modifier)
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
