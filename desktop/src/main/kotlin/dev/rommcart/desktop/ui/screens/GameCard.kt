package dev.rommcart.desktop.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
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
import dev.rommcart.desktop.ui.dragScroll
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.gameCoverSharedElement
import dev.rommcart.desktop.ui.hoverBackdrop
import dev.rommcart.desktop.ui.isFocused
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

/** Box-art width for the current [BoxArtSize], provided from settings at the root; NORMAL is the baseline. */
val LocalBoxArtWidth = androidx.compose.runtime.staticCompositionLocalOf { BoxArtSize.NORMAL.width }

/** When true, cards render covers at their natural aspect (normalised height, no crop); provided at root. */
val LocalDoNotCropBoxArt = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The card width each [BoxArtSize] renders at; NORMAL (150dp) is the historical default. */
val BoxArtSize.width: androidx.compose.ui.unit.Dp
    get() = when (this) {
        BoxArtSize.SMALL -> 120.dp
        BoxArtSize.NORMAL -> 150.dp
        BoxArtSize.LARGE -> 190.dp
    }

/**
 * In-game art a card paints instead of its cover — the Continue Playing rail's title screen or
 * screenshot. It renders in a fixed 4:3 tile sized to the box-art height, so a rail of these keeps the
 * same height as the box-art rails around it. A null [path] means this game has no such art (or it
 * hasn't been cached yet): the cover shows whole inside that same tile, so the row stays uniform.
 */
data class WideCardArt(val path: String?)

@Composable
fun GameCard(
    game: Game,
    modifier: Modifier = Modifier,
    // In no-crop mode, the cover's known aspect (w/h) so the card sizes deterministically to match the
    // grid's row packing. Null lets the tile derive it from the loaded art instead.
    coverAspect: Float? = null,
    // A unique per-instance id (e.g. "grid-42", "home-recent-42") enabling the cover morph into the
    // detail view on open. Only the clicked tile paints the shared key, so the same game appearing in
    // several Home rails never collides. Null (the default) = no morph.
    morphSourceId: String? = null,
    // Non-null to paint in-game art instead of the cover (Continue Playing). See [WideCardArt].
    wideArt: WideCardArt? = null,
    onOpen: () -> Unit,
    onContext: (() -> Unit)? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val colors = LocalRomMCartColors.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val cardWidth = LocalBoxArtWidth.current
    val noCrop = LocalDoNotCropBoxArt.current
    // In no-crop mode the card fixes the art *height* (matching what a 2:3 cover of this size would be
    // tall) and lets width follow each cover's shape. The 12dp accounts for the card's 6dp padding.
    val artHeight = (cardWidth - 12.dp) / Tokens.BoxArtRatio
    // Wide art keeps that same art height and takes the width its 4:3 shape needs, so the rail's height
    // matches the box-art rails. It ignores no-crop mode, which is a setting about covers.
    val wide = wideArt != null
    val wideWidth = artHeight * Tokens.SceneArtRatio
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
    // Wide mode with no art of its own falls back to the cover, fitted whole in the wide tile.
    val painter = rememberLocalPainter(wideArt?.path ?: game.coverPath)
    val platformIcon = dev.rommcart.desktop.theme.rememberPlatformIconPainter(game.platformSlug)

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

    // Pre-tag the hovered/focused tile as the morph source — a frame or more before the click — so on
    // open the source cover is already a shared element from the very first transition frame and the
    // forward morph plays its full duration. (The return trip already looks right because the detail
    // cover is always tagged and the grid card stays tagged from the outbound trip.) Only the last
    // hovered/focused tile is tagged, so a game appearing in several Home rails never collides.
    val cursorHere = focused || hovered
    androidx.compose.runtime.LaunchedEffect(cursorHere, morphSourceId) {
        if (cursorHere && morphSourceId != null) dev.rommcart.desktop.ui.clickedMorphSource.value = morphSourceId
    }
    val morphEnabled = morphSourceId != null && morphSourceId == dev.rommcart.desktop.ui.clickedMorphSource.value
    // The detail view's shared element is the cover, so only a cover morphs into it — a wide card is
    // showing a different image (or the same one in a different shape) and just cross-fades instead.
    val coverMorphMod = Modifier.gameCoverSharedElement(if (morphEnabled && !wide) game.id else null)
    val backdropSource = (game.backgroundPath ?: game.coverPath)?.let { BackdropSource(coverPath = it) }
    Column(
        modifier
            // Crop mode fixes the card width; no-crop lets it wrap to the cover's natural width.
            .then(
                when {
                    wide -> Modifier.width(wideWidth + 12.dp)
                    noCrop -> Modifier
                    else -> Modifier.width(cardWidth)
                },
            )
            // A zoomed card draws above its neighbours, so the enlarged art is never overlapped by the
            // cards composed after it. Keyed off the animated scale so it stays on top while shrinking back.
            .zIndex(if (scale > 1f) 1f else 0f)
            .padding(6.dp)
            .hoverBackdrop(backdropSource)
            // Record which tile was activated (so its cover — and only its cover — morphs) right before
            // navigating.
            .focusItem(
                interaction,
                onConfirm = { morphSourceId?.let { dev.rommcart.desktop.ui.clickedMorphSource.value = it }; onOpen() },
                onContext = onContext,
                onSecondary = onSecondary,
            ),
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
            val sizeMod = if (noCrop && !wide) Modifier.height(artHeight) else Modifier.fillMaxWidth()
            BoxArtTile(painter = painter, title = game.title, focused = highlighted, hovered = hovered, crop = wide || !noCrop, aspectOverride = if (wide) Tokens.SceneArtRatio else coverAspect.takeIf { noCrop }, fitArt = wide && wideArt?.path == null, scaleOverride = scale, highlightColor = dev.rommcart.desktop.ui.highlightBorderColor(), highlightWidth = dev.rommcart.desktop.ui.highlightBorderWidth(), interactionSource = interaction, modifier = sizeMod.then(coverMorphMod))
            // Platform badge, in the corner the favourite heart used to occupy. Drawn with Image rather
            // than Icon because the bundled icons are full-colour rasters — tinting would flatten them.
            if (platformIcon != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).badgeShift(sx = 1, sy = -1).padding(badgeInset)
                        .clip(CircleShape)
                        .background(colors.scrim)
                        .padding(badgePad),
                ) {
                    androidx.compose.foundation.Image(
                        platformIcon,
                        contentDescription = game.platformSlug,
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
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
            // No-crop cards have no fixed width, so pin the title to the measured art width — otherwise a
            // long title would stretch the card wider than its cover.
            modifier = Modifier.padding(top = 6.dp).then(
                if (noCrop && !wide && artSize.width > 0) {
                    Modifier.width(with(density) { artSize.width.toDp() })
                } else {
                    Modifier
                },
            ),
        )
    }
}

@Composable
fun CardRow(
    title: String,
    games: List<Game>,
    onOpen: (Game) -> Unit,
    onSecondary: ((Game) -> Unit)? = null,
    // Distinguishes this rail so a game appearing in several rails still yields unique morph-source ids.
    railKey: String = title,
    // Optional drag handle rendered just before the section title (Home-screen section reordering).
    handle: (@Composable () -> Unit)? = null,
    // Non-null to paint in-game art on each card instead of covers (Continue Playing). See [WideCardArt].
    wideArtOf: ((Game) -> WideCardArt)? = null,
) {
    if (games.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            Modifier.padding(start = Tokens.RowPad, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (handle != null) { handle(); Spacer(Modifier.width(6.dp)) }
            Text(title, color = LocalRomMCartColors.current.onBase, fontSize = Tokens.FontXl)
        }
        val rowState = rememberLazyListState()
        LazyRow(
            Modifier.dragScroll(rowState),
            state = rowState,
            contentPadding = PaddingValues(horizontal = Tokens.RowPad - 6.dp),
        ) {
            items(games, key = { it.id }) { game ->
                GameCard(
                    game,
                    morphSourceId = "$railKey-${game.id}",
                    wideArt = wideArtOf?.invoke(game),
                    onOpen = { onOpen(game) },
                    onSecondary = onSecondary?.let { { it(game) } },
                )
            }
        }
    }
}
