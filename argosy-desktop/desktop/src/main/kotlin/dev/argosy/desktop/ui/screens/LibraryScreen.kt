package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

    var sortAlpha by remember { mutableStateOf(true) }
    var favoritesOnly by remember { mutableStateOf(false) }

    val games = remember(library, platformId, favoritesOnly, sortAlpha) {
        var list = if (platformId != null) app.gamesForPlatform(platformId) else library.allGames
        if (favoritesOnly) list = list.filter { it.isFavorite }
        list = if (sortAlpha) list.sortedBy { it.sortTitle } else list.sortedByDescending { it.addedAt }
        list
    }

    Column(Modifier.fillMaxSize().background(colors.base)) {
        Row(Modifier.fillMaxWidth().padding(Tokens.RowPad)) {
            Text(title, color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 24.dp))
            FilterChip("A-Z", sortAlpha) { sortAlpha = true }
            FilterChip("Recent", !sortAlpha) { sortAlpha = false }
            FilterChip("Favorites", favoritesOnly) { favoritesOnly = !favoritesOnly }
            Box(Modifier.weight(1f))
            Text("${games.size} games", color = colors.onMuted)
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = Tokens.RowPad - 6.dp),
            contentPadding = PaddingValues(bottom = 48.dp),
        ) {
            items(games, key = { it.id }) { game ->
                GameCard(
                    game,
                    onOpen = { app.navigate(Screen.GameDetail(game.id)) },
                    onContext = { app.toggleFavorite(game) },
                )
            }
        }
    }
}

@Composable
fun FilterChip(label: String, active: Boolean, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Box(
        Modifier.padding(end = 8.dp)
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(if (active) colors.primary else if (focused) colors.surfaceStrong else colors.surface)
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(label, color = if (active) androidx.compose.ui.graphics.Color.White else colors.onMuted, fontSize = Tokens.FontSm)
    }
}
