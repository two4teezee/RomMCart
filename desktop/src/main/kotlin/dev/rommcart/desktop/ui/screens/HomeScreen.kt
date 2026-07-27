package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Platform
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.app.Screen
import dev.rommcart.desktop.theme.ArtBackdrop
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.ui.BackdropSource
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.hoverBackdrop
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

@Composable
fun HomeScreen(app: AppState) {
    dev.rommcart.desktop.ui.hints.ScreenHints(
        dev.rommcart.desktop.input.InputButton.DPAD to "Navigate",
        dev.rommcart.desktop.input.InputButton.LB_RB to "Section",
        dev.rommcart.desktop.input.InputButton.Y to "Favorite",
        dev.rommcart.desktop.input.InputButton.A to "Select",
    )
    val colors = LocalRomMCartColors.current
    val library by app.library.collectAsState()

    Box(Modifier.fillMaxSize()) {
        // Backdrop from the first continue-playing game's art.
        val backdropPath = library.continuePlaying.firstOrNull()?.backgroundPath
            ?: library.continuePlaying.firstOrNull()?.coverPath
            ?: library.recentlyAdded.firstOrNull()?.coverPath
        dev.rommcart.desktop.ui.RegisterBackdrop(rememberLocalPainter(backdropPath))

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 32.dp, bottom = 48.dp),
        ) {
            if (library.browsablePlatforms.isEmpty()) {
                item { EmptyLibraryCta(app) }
            }
            item { dev.rommcart.desktop.ui.widgets.WidgetRow(app) }
            item { CardRow("Continue Playing", library.continuePlaying, railKey = "home-continue", onOpen = { app.openGame(it.id, library.continuePlaying.map { g -> g.id }) }, onSecondary = { app.toggleFavorite(it) }) }
            item { CardRow("Recently Added", library.recentlyAdded, railKey = "home-recent", onOpen = { app.openGame(it.id, library.recentlyAdded.map { g -> g.id }) }, onSecondary = { app.toggleFavorite(it) }) }
            item { PlatformRow(app, library.browsablePlatforms) }
            items(library.pinnedCollections, key = { it.id }) { col ->
                val games = app.collectionById(col.id)?.gameIds?.mapNotNull { app.gameById(it) } ?: emptyList()
                CardRow(col.name, games, railKey = "home-coll-${col.id}", onOpen = { app.openGame(it.id, games.map { g -> g.id }) }, onSecondary = { app.toggleFavorite(it) })
            }
        }
    }
}

@Composable
private fun PlatformRow(app: AppState, platforms: List<Platform>) {
    if (platforms.isEmpty()) return
    val colors = LocalRomMCartColors.current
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
fun PlatformTile(platform: Platform, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isFocused()
    val hovered = interaction.isHovered()
    // Border/glow light up under controller focus or mouse hover (per the highlight settings), matching
    // GameCard; the zoom still follows plain focus/hover so mouse users keep the pop.
    val highlighted = interaction.isHighlighted()
    val scale by animateFloatAsState(
        targetValue = if (focused || hovered) Tokens.FocusScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "platformScale",
    )
    // Prefer the bundled platform icon; fall back to the RomM logo.
    val icon = dev.rommcart.desktop.theme.rememberPlatformIconPainter(platform.slug)
    val logo = rememberLocalPainter(platform.logoPath)
    val shape = RoundedCornerShape(Tokens.RadiusCard)
    Column(
        Modifier.padding(6.dp).scale(scale).size(width = 160.dp, height = 200.dp)
            .hoverBackdrop(BackdropSource(platformSlug = platform.slug, zoom = 3f))
            // Glow must precede the clip so its outward bloom isn't clipped away.
            .focusGlow(interaction, shape)
            .clip(shape)
            // Slightly translucent glass card.
            .background((if (focused) colors.surfaceStrong else colors.surface).copy(alpha = 0.05f))
            // Accent border on highlight; falls back to the faint resting hairline the card always had.
            .highlightBorder(highlighted, shape, colors.onMuted.copy(alpha = 0.05f))
            .focusItem(interaction, onConfirm = onClick)
            .padding(horizontal = 12.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            when {
                icon != null -> androidx.compose.foundation.Image(
                    icon,
                    contentDescription = platform.displayName,
                    modifier = Modifier.size(76.dp),
                    contentScale = ContentScale.Fit,
                )
                logo != null -> androidx.compose.foundation.Image(logo, contentDescription = platform.displayName, modifier = Modifier.fillMaxWidth())
            }
        }
        Text(
            platform.displayName,
            color = colors.onBase,
            fontWeight = FontWeight.SemiBold,
            fontSize = Tokens.FontSm,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "${platform.romCount} game${if (platform.romCount == 1) "" else "s"}",
            color = colors.onFaint,
            fontSize = Tokens.FontXs,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun EmptyLibraryCta(app: AppState) {
    val colors = LocalRomMCartColors.current
    val conn by app.connectionState.collectAsState()
    Column(Modifier.fillMaxWidth().padding(Tokens.RowPad)) {
        Text("Your library is empty", color = colors.onBase, fontSize = Tokens.Font2xl, fontWeight = FontWeight.SemiBold)
        Text(
            if (conn is dev.rommcart.core.api.ConnectionState.Connected) "Sync your RomM library to get started." else "Connect to a RomM server in Settings, then sync.",
            color = colors.onMuted,
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        val interaction = rememberInteraction()
        val focused = interaction.isFocused()
        val hovered = interaction.isHovered()
        Row(
            Modifier.clip(RoundedCornerShape(Tokens.RadiusPill))
                .background(if (focused || hovered) colors.primaryHover else colors.primary)
                .focusItem(interaction, onConfirm = { app.syncLibrary() })
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Text("Sync Library", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}
