package dev.rommcart.desktop.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.rommcart.core.model.Game
import dev.rommcart.core.prefs.BoxArtSize
import dev.rommcart.desktop.theme.BoxArtTile
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.hoverBackdrop
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

/** Box-art width for the current [BoxArtSize], provided from settings at the root; NORMAL is the baseline. */
val LocalBoxArtWidth = androidx.compose.runtime.staticCompositionLocalOf { BoxArtSize.NORMAL.width }

/** The card width each [BoxArtSize] renders at; NORMAL (150dp) is the historical default. */
val BoxArtSize.width: androidx.compose.ui.unit.Dp
    get() = when (this) {
        BoxArtSize.SMALL -> 120.dp
        BoxArtSize.NORMAL -> 150.dp
        BoxArtSize.LARGE -> 190.dp
    }

@Composable
fun GameCard(
    game: Game,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onContext: (() -> Unit)? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val colors = LocalRomMCartColors.current
    val cardWidth = LocalBoxArtWidth.current
    // Overlaid badges scale with the art, so they stay proportional across Small/Normal/Large rather
    // than sitting fixed-size in a corner that has grown or shrunk around them. NORMAL (150dp) = 1x.
    val badgeScale = (cardWidth / 150.dp).coerceIn(0.8f, 1.4f)
    val badgeInset = 6.dp * badgeScale
    val badgePad = 4.dp * badgeScale
    val badgeIcon = 15.dp * badgeScale
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    // The border only lights up under controller/keyboard attention (or hover, if opted in); the zoom
    // still follows plain focus/hover so mouse users keep the pop.
    val highlighted = interaction.isHighlighted()
    val painter = rememberLocalPainter(game.coverPath)

    // One animated scale drives both the art zoom and the badge nudge, so they stay in lock-step.
    val scale by animateFloatAsState(
        targetValue = if (focused || hovered) Tokens.FocusScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "cardScale",
    )
    var artSize by remember { mutableStateOf(IntSize.Zero) }
    // The art scales about its centre, so a corner moves out by (scale-1)*half-extent. Shift each badge
    // by that same amount (via graphicsLayer translation — position only, not size) so it rides along.
    fun Modifier.badgeShift(sx: Int, sy: Int) = graphicsLayer {
        translationX = sx * (scale - 1f) * artSize.width / 2f
        translationY = sy * (scale - 1f) * artSize.height / 2f
    }

    val backdropSource = (game.backgroundPath ?: game.coverPath)?.let { BackdropSource(coverPath = it) }
    Column(
        modifier
            .width(cardWidth)
            // A zoomed card draws above its neighbours, so the enlarged art is never overlapped by the
            // cards composed after it. Keyed off the animated scale so it stays on top while shrinking back.
            .zIndex(if (scale > 1f) 1f else 0f)
            .padding(6.dp)
            .hoverBackdrop(backdropSource)
            .focusItem(interaction, onConfirm = onOpen, onContext = onContext, onSecondary = onSecondary),
    ) {
        // Glow traces only the box art (not the title below it). It lives on its own layer scaled in
        // lockstep with the art (via the same `scale`), otherwise the focus zoom would grow the art
        // right over the glow's bloom and hide it.
        Box(Modifier.onSizeChanged { artSize = it }) {
            Box(
                Modifier.matchParentSize()
                    .scale(scale)
                    .focusGlow(interaction, androidx.compose.foundation.shape.RoundedCornerShape(Tokens.RadiusArt)),
            )
            BoxArtTile(painter = painter, title = game.title, focused = highlighted, hovered = hovered, scaleOverride = scale, highlightColor = dev.rommcart.desktop.ui.highlightBorderColor(), highlightWidth = dev.rommcart.desktop.ui.highlightBorderWidth(), interactionSource = interaction, modifier = Modifier.fillMaxWidth())
            if (game.isFavorite) {
                Box(
                    Modifier.align(Alignment.TopEnd).badgeShift(sx = 1, sy = -1).padding(badgeInset)
                        .clip(CircleShape)
                        .background(colors.scrim)
                        .padding(badgePad),
                ) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = "Favorite",
                        tint = colors.favorite,
                        modifier = Modifier.size(badgeIcon),
                    )
                }
            }
            if (!game.isDownloaded) {
                Box(
                    Modifier.align(Alignment.BottomStart).badgeShift(sx = -1, sy = 1).padding(badgeInset)
                        .clip(CircleShape)
                        .background(colors.scrim)
                        .padding(badgePad),
                ) {
                    Icon(
                        Icons.Filled.Cloud,
                        contentDescription = "Not downloaded",
                        tint = colors.onBase,
                        modifier = Modifier.size(badgeIcon),
                    )
                }
            }
        }
        Text(
            game.title,
            color = if (focused || hovered) colors.onBase else colors.onMuted,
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
    onSecondary: ((Game) -> Unit)? = null,
) {
    if (games.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            title,
            color = LocalRomMCartColors.current.onBase,
            fontSize = Tokens.FontXl,
            modifier = Modifier.padding(start = Tokens.RowPad, bottom = 8.dp),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = Tokens.RowPad - 6.dp)) {
            items(games, key = { it.id }) { game ->
                GameCard(game, onOpen = { onOpen(game) }, onSecondary = onSecondary?.let { { it(game) } })
            }
        }
    }
}
