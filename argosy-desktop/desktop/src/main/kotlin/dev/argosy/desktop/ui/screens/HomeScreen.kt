package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.core.model.Platform
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.app.Screen
import dev.argosy.desktop.theme.ArtBackdrop
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens
import dev.argosy.desktop.theme.rememberLocalPainter
import dev.argosy.desktop.ui.focusItem
import dev.argosy.desktop.ui.isFocused
import dev.argosy.desktop.ui.rememberInteraction

@Composable
fun HomeScreen(app: AppState) {
    val colors = LocalArgosyColors.current
    val library by app.library.collectAsState()

    Box(Modifier.fillMaxSize()) {
        // Backdrop from the first continue-playing game's art.
        val backdropPath = library.continuePlaying.firstOrNull()?.backgroundPath
            ?: library.continuePlaying.firstOrNull()?.coverPath
            ?: library.recentlyAdded.firstOrNull()?.coverPath
        ArtBackdrop(rememberLocalPainter(backdropPath))

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 32.dp, bottom = 48.dp),
        ) {
            item {
                Text(
                    "Argosy",
                    color = colors.onBase,
                    fontSize = Tokens.Font4xl,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = Tokens.RowPad, bottom = 16.dp),
                )
            }
            if (library.browsablePlatforms.isEmpty()) {
                item { EmptyLibraryCta(app) }
            }
            item { CardRow("Continue Playing", library.continuePlaying) { app.openGame(it.id, library.continuePlaying.map { g -> g.id }) } }
            item { CardRow("Recently Added", library.recentlyAdded) { app.openGame(it.id, library.recentlyAdded.map { g -> g.id }) } }
            item { PlatformRow(app, library.browsablePlatforms) }
            items(library.pinnedCollections, key = { it.id }) { col ->
                val games = app.collectionById(col.id)?.gameIds?.mapNotNull { app.gameById(it) } ?: emptyList()
                CardRow(col.name, games) { app.openGame(it.id, games.map { g -> g.id }) }
            }
        }
    }
}

@Composable
private fun PlatformRow(app: AppState, platforms: List<Platform>) {
    if (platforms.isEmpty()) return
    val colors = LocalArgosyColors.current
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Platforms", color = colors.onBase, fontSize = Tokens.FontXl, modifier = Modifier.padding(start = Tokens.RowPad, bottom = 8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = Tokens.RowPad - 6.dp)) {
            items(platforms, key = { it.id }) { platform ->
                PlatformTile(platform) { app.navigate(Screen.PlatformLibrary(platform.id)) }
            }
        }
    }
}

@Composable
private fun PlatformTile(platform: Platform, onClick: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val logo = rememberLocalPainter(platform.logoPath)
    Column(
        Modifier.padding(6.dp).size(width = 150.dp, height = 110.dp)
            .clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (focused) colors.surfaceStrong else colors.surface)
            .focusItem(interaction, onConfirm = onClick)
            .padding(12.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
    ) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            if (logo != null) {
                androidx.compose.foundation.Image(logo, contentDescription = platform.displayName, modifier = Modifier.fillMaxWidth())
            } else {
                Text(platform.displayName, color = colors.onBase, fontWeight = FontWeight.SemiBold)
            }
        }
        Text("${platform.romCount} games", color = colors.onFaint, fontSize = Tokens.FontXs)
    }
}

@Composable
private fun EmptyLibraryCta(app: AppState) {
    val colors = LocalArgosyColors.current
    val conn by app.connectionState.collectAsState()
    Column(Modifier.fillMaxWidth().padding(Tokens.RowPad)) {
        Text("Your library is empty", color = colors.onBase, fontSize = Tokens.Font2xl, fontWeight = FontWeight.SemiBold)
        Text(
            if (conn is dev.argosy.core.api.ConnectionState.Connected) "Sync your RomM library to get started." else "Connect to a RomM server in Settings, then sync.",
            color = colors.onMuted,
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        val interaction = rememberInteraction()
        val focused = interaction.isFocused()
        Row(
            Modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
                .background(if (focused) colors.primaryHover else colors.primary)
                .focusItem(interaction, onConfirm = { app.syncLibrary() })
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Text("Sync Library", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}
