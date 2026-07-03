package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.core.model.Collection
import dev.argosy.core.model.CollectionType
import dev.argosy.desktop.app.AppState
import dev.argosy.desktop.app.Screen
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens
import dev.argosy.desktop.ui.focusItem
import dev.argosy.desktop.ui.isFocused
import dev.argosy.desktop.ui.rememberInteraction

@Composable
fun CollectionsScreen(app: AppState, collectionId: Long? = null) {
    val colors = LocalArgosyColors.current
    val library by app.library.collectAsState()

    if (collectionId != null) {
        val col = app.collectionById(collectionId)
        if (col != null) {
            val games = col.gameIds.mapNotNull { app.gameById(it) }
            Column(Modifier.fillMaxSize().background(colors.base)) {
                Text(col.name, color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(Tokens.RowPad))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    modifier = Modifier.fillMaxSize().padding(horizontal = Tokens.RowPad - 6.dp),
                    contentPadding = PaddingValues(bottom = 48.dp),
                ) {
                    items(games, key = { it.id }) { game ->
                        GameCard(game, onOpen = { app.navigate(Screen.GameDetail(game.id)) })
                    }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(colors.base)) {
        Text("Collections", color = colors.onBase, fontSize = Tokens.Font3xl, fontWeight = FontWeight.Bold, modifier = Modifier.padding(Tokens.RowPad))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(220.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = Tokens.RowPad - 6.dp),
            contentPadding = PaddingValues(bottom = 48.dp),
        ) {
            items(library.collections, key = { "${it.type}-${it.id}" }) { col ->
                CollectionTile(col, onOpen = { app.navigate(Screen.CollectionView(col.id)) }, onPin = { app.pinCollection(col, !col.isPinned) })
            }
        }
    }
}

@Composable
private fun CollectionTile(col: Collection, onOpen: () -> Unit, onPin: () -> Unit) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    Box(
        Modifier.padding(6.dp).fillMaxWidth().height(120.dp)
            .clip(RoundedCornerShape(Tokens.RadiusCard))
            .background(if (focused) colors.surfaceStrong else colors.surface)
            .focusItem(interaction, onConfirm = onOpen, onContext = onPin)
            .padding(16.dp),
    ) {
        Column {
            Text(col.name, color = colors.onBase, fontWeight = FontWeight.SemiBold, fontSize = Tokens.FontLg)
            Text("${col.gameIds.size} games", color = colors.onFaint, fontSize = Tokens.FontSm, modifier = Modifier.padding(top = 4.dp))
            val typeLabel = when (col.type) {
                CollectionType.VIRTUAL -> "Auto"
                CollectionType.SMART -> "Smart"
                CollectionType.FAVORITE -> "Favorites"
                CollectionType.USER -> "Custom"
            }
            Text(typeLabel, color = colors.accent, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 4.dp))
        }
        if (col.isPinned) {
            Icon(Icons.Filled.PushPin, contentDescription = "Pinned", tint = colors.primary, modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}
