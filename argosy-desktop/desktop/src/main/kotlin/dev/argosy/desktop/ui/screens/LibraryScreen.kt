package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
    val gridState = rememberLazyGridState()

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

    Column(Modifier.fillMaxSize().background(colors.base)) {
        Row(Modifier.fillMaxWidth().padding(Tokens.RowPad), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.padding(end = 24.dp)) {
                Text(title, color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                Text("${games.size} games", color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 2.dp))
            }
            LibrarySearchField(filters.searchTerm, onValueChange = { filters = filters.copy(searchTerm = it) }, modifier = Modifier.width(220.dp).padding(end = 16.dp))
            FilterChip("A-Z", filters.sort == LibrarySort.ALPHA) { filters = filters.copy(sort = LibrarySort.ALPHA) }
            FilterChip("Recent", filters.sort == LibrarySort.RECENT) { filters = filters.copy(sort = LibrarySort.RECENT) }
            FilterChip("Favorites", filters.favoritesOnly) { filters = filters.copy(favoritesOnly = !filters.favoritesOnly) }
            FilterChip("Downloaded", filters.downloadedOnly) { filters = filters.copy(downloadedOnly = !filters.downloadedOnly) }
            FilterChip("Hidden", showHiddenOnly) { showHiddenOnly = !showHiddenOnly }
            FilterChip(
                if (filters.activeFacetCount > 0) "Filters (${filters.activeFacetCount})" else "Filters",
                showFilters || filters.activeFacetCount > 0,
            ) { showFilters = !showFilters }
        }

        Row(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                state = gridState,
                modifier = Modifier.weight(1f).fillMaxSize().padding(horizontal = Tokens.RowPad - 6.dp),
                contentPadding = PaddingValues(bottom = 48.dp),
            ) {
                items(games, key = { it.id }) { game ->
                    GameCard(
                        game,
                        onOpen = { app.openGame(game.id) },
                        // While browsing hidden games, the useful quick action is unhiding them
                        // rather than favoriting — there'd otherwise be no way to unhide short
                        // of visiting the detail page for a game the grid doesn't even show.
                        onContext = { if (showHiddenOnly) app.toggleHidden(game) else app.toggleFavorite(game) },
                    )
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

@Composable
fun FilterChip(label: String, active: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = enabled && interaction.isFocused()
    Box(
        Modifier.padding(end = 8.dp)
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(if (active && enabled) colors.primary else if (focused) colors.surfaceStrong else colors.surface)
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
