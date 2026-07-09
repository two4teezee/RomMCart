package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.core.model.Collection
import dev.argosy.core.model.CollectionType
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.app.Screen
import dev.argosy.desktop.theme.ArtBackdrop
import dev.argosy.desktop.theme.BoxArtTile
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens
import dev.argosy.desktop.theme.rememberLocalPainter
import dev.argosy.desktop.ui.focusItem
import dev.argosy.desktop.ui.isFocused
import dev.argosy.desktop.ui.isHovered
import dev.argosy.desktop.ui.rememberInteraction

private enum class CollectionSort { ALPHA, RECENT }

@Composable
fun CollectionsScreen(app: AppState, collectionId: Long? = null) {
    val library by app.library.collectAsState()

    if (collectionId != null) {
        val col = app.collectionById(collectionId)
        if (col != null) CollectionDetailScreen(app, col)
        return
    }

    val colors = LocalArgosyColors.current
    // rememberSaveable (+ RootShell's SaveableStateHolder) keeps search/sort/scroll across navigation.
    var searchTerm by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable(stateSaver = Saver<CollectionSort, String>(save = { it.name }, restore = { CollectionSort.valueOf(it) })) { mutableStateOf(CollectionSort.ALPHA) }
    var showHiddenOnly by rememberSaveable { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    val collections = remember(library.collections, searchTerm, sort, showHiddenOnly) {
        var list = library.collections.filter { it.isHidden == showHiddenOnly }
        if (searchTerm.isNotBlank()) {
            list = list.filter { it.name.contains(searchTerm, ignoreCase = true) }
        }
        when (sort) {
            CollectionSort.ALPHA -> list.sortedBy { it.name.lowercase() }
            CollectionSort.RECENT -> list.sortedByDescending { it.addedAt }
        }
    }

    // A random blurred box-art backdrop drawn from the games across the displayed collections.
    val backdropGames = remember(collections) {
        collections.flatMap { it.gameIds }.distinct().mapNotNull { app.gameById(it) }
    }
    Box(Modifier.fillMaxSize().background(colors.base)) {
        ArtBackdrop(rememberRandomBoxArt(backdropGames))
        Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(Tokens.RowPad), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.padding(end = 24.dp)) {
                Text("Collections", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                Text("${collections.size} collections", color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 2.dp))
            }
            LibrarySearchField(
                searchTerm,
                onValueChange = { searchTerm = it },
                modifier = Modifier.width(220.dp).padding(end = 16.dp),
                placeholder = "Search collections...",
            )
            FilterChip("A-Z", sort == CollectionSort.ALPHA, outlined = true) { sort = CollectionSort.ALPHA }
            FilterChip("Recent", sort == CollectionSort.RECENT, outlined = true) { sort = CollectionSort.RECENT }
            FilterChip("Hidden", showHiddenOnly, outlined = true) { showHiddenOnly = !showHiddenOnly }
        }
        dev.argosy.desktop.ui.IndexedGrid(
            gridState = gridState,
            sortKeys = collections.map { it.name },
            columns = GridCells.Adaptive(220.dp),
            modifier = Modifier.fillMaxSize().padding(start = Tokens.RowPad - 6.dp),
            showAlphabet = sort == CollectionSort.ALPHA,
        ) {
            items(collections, key = { "${it.type}-${it.id}" }) { col ->
                CollectionTile(col, onOpen = { app.openCollection(col.id) }, onPin = { app.pinCollection(col, !col.isPinned) })
            }
        }
        }
    }
}

@Composable
private fun CollectionDetailScreen(app: AppState, col: Collection) {
    val colors = LocalArgosyColors.current
    val library by app.library.collectAsState()
    // Re-read the collection's games so state updates (download/hide) reflect without navigating away.
    val games = remember(library, col.id, col.gameIds) { col.gameIds.mapNotNull { app.gameById(it) }.sortedBy { it.sortTitle } }
    val detailGridState = rememberLazyGridState()

    Box(Modifier.fillMaxSize()) {
        // A random game's art from the collection, falling back to the collection's own cover.
        val gameArt = rememberRandomBoxArt(games)
        val fallback = rememberLocalPainter(col.coverPath)
        ArtBackdrop(gameArt ?: fallback)

        Row(Modifier.fillMaxSize().padding(Tokens.RowPad), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            // Cover column
            Column(Modifier.width(280.dp)) {
                BoxArtTile(rememberLocalPainter(col.coverPath), col.name, focused = false, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryAction("Download All", Icons.Filled.Download) { app.downloadCollection(col) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryAction(
                            if (col.isHidden) "Unhide" else "Hide",
                            if (col.isHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        ) { app.toggleCollectionHidden(col) }
                    }
                }
            }

            // Detail column
            Column(Modifier.weight(1f)) {
                Text(col.name, color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold)
                Text("${games.size} games", color = colors.onMuted, fontSize = Tokens.FontMd, modifier = Modifier.padding(top = 6.dp))
                col.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = colors.onMuted, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 8.dp))
                }
                Spacer(Modifier.height(16.dp))
                dev.argosy.desktop.ui.IndexedGrid(
                    gridState = detailGridState,
                    sortKeys = games.map { it.sortTitle },
                    columns = GridCells.Adaptive(150.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(games, key = { it.id }) { game ->
                        GameCard(
                            game,
                            onOpen = { app.openGame(game.id, games.map { it.id }) },
                            onContext = { app.toggleFavorite(game) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionTile(col: Collection, onOpen: () -> Unit, onPin: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    val scale by animateFloatAsState(
        targetValue = if (focused || hovered) Tokens.FocusScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "collectionScale",
    )
    val cover = rememberLocalPainter(col.coverPath)
    Box(
        Modifier.padding(6.dp).scale(scale).fillMaxWidth().height(120.dp)
            .clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (focused) colors.surfaceStrong else colors.surface)
            .focusItem(interaction, onConfirm = onOpen, onContext = onPin)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Mosaic thumbnail tiled from up to four member covers (falls back to a blank tile).
            Box(
                Modifier.fillMaxHeight().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(colors.base),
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
