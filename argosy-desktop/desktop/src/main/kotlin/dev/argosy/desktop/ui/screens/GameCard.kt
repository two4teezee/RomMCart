package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.argosy.core.model.Game
import dev.argosy.desktop.theme.BoxArtTile
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens
import dev.argosy.desktop.theme.rememberLocalPainter
import dev.argosy.desktop.ui.focusItem
import dev.argosy.desktop.ui.isFocused
import dev.argosy.desktop.ui.rememberInteraction

@Composable
fun GameCard(
    game: Game,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onContext: (() -> Unit)? = null,
) {
    val colors = LocalArgosyColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val painter = rememberLocalPainter(game.coverPath)

    Column(
        modifier
            .width(150.dp)
            .focusItem(interaction, onConfirm = onOpen, onContext = onContext)
            .padding(6.dp),
    ) {
        Box {
            BoxArtTile(painter = painter, title = game.title, focused = focused, modifier = Modifier.fillMaxWidth())
            if (game.isFavorite) {
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = "Favorite",
                    tint = colors.favorite,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                )
            }
            if (!game.isDownloaded) {
                Box(
                    Modifier.align(Alignment.BottomStart).padding(6.dp)
                        .clip(RoundedCornerShape(Tokens.RadiusPill))
                        .background(colors.scrim)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Cloud", color = colors.onBase, fontSize = Tokens.FontXs)
                }
            }
        }
        Text(
            game.title,
            color = if (focused) colors.onBase else colors.onMuted,
            fontSize = Tokens.FontSm,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
fun CardRow(
    title: String,
    games: List<Game>,
    onOpen: (Game) -> Unit,
) {
    if (games.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            title,
            color = LocalArgosyColors.current.onBase,
            fontSize = Tokens.FontXl,
            modifier = Modifier.padding(start = Tokens.RowPad, bottom = 8.dp),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = Tokens.RowPad - 6.dp)) {
            items(games, key = { it.id }) { game ->
                GameCard(game, onOpen = { onOpen(game) })
            }
        }
    }
}
