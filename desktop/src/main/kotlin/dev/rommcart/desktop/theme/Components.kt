package dev.rommcart.desktop.theme

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.ui.LocalBoxArtInnerShadow
import dev.rommcart.desktop.ui.boxArtInnerShadow
import dev.rommcart.desktop.ui.rememberBoxArtInnerShadowAlpha
import androidx.compose.ui.draw.paint

/** Frosted glass panel: translucent fill + hairline border + rounded corners. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Tokens.RadiusCard,
    containerColor: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalRomMCartColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(containerColor ?: colors.panel)
            .border(1.dp, colors.panelBorder, RoundedCornerShape(cornerRadius)),
        content = content,
    )
}

/**
 * A content list-row card — same glass treatment as [GlassPanel] but with the lighter 30% fill the nav
 * rail and filter panel use, so the backdrop artwork reads through a list of rows. Modals and dialogs
 * keep the opaque [GlassPanel] fill, where legibility matters more than depth.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Tokens.RadiusCard,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalRomMCartColors.current
    GlassPanel(modifier, cornerRadius, containerColor = colors.panel.copy(alpha = 0.3f), content = content)
}

/**
 * Backdrop appearance, set from Settings › Theme. [blur] is a 0..10 level (7 ≈ the historical fixed 42dp
 * blur, 0 disables it); [tint] is a 1..10 level for how strongly the theme base washes over the art
 * (1 = none, 10 = nearly opaque, 7 = the historical wash).
 */
data class BackdropStyle(val blur: Int = 7, val tint: Int = 7)

/** Each blur level adds this much radius; level 7 lands on the historical 42dp default. */
private val BackdropBlurPerLevel = 6.dp

val LocalBackdropStyle = staticCompositionLocalOf { BackdropStyle() }

/**
 * Dual-layer blurred cover-art backdrop that cross-fades when the focused/hovered
 * artwork changes. Mirrors RomM v2's .r-v2-bg layers. Blur level and background tint come from
 * [LocalBackdropStyle] (Settings › Theme).
 */
@Composable
fun ArtBackdrop(
    painter: Painter?,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
) {
    val colors = LocalRomMCartColors.current
    val style = LocalBackdropStyle.current
    val base = colors.base
    val blurRadius = BackdropBlurPerLevel * style.blur.coerceIn(0, 10)
    // Tint 1..10 scales the legibility wash: level 7 reproduces the historical 0.55/0.85/0.98 gradient,
    // level 1 removes it (art fully visible), level 10 pushes it near-opaque.
    val tintScale = (style.tint.coerceIn(1, 10) - 1) / 6f
    // clip so a >1 zoom (e.g. a platform icon blown up as texture) doesn't bleed past the backdrop.
    Box(modifier.fillMaxSize().clip(androidx.compose.ui.graphics.RectangleShape).background(base)) {
        Crossfade(targetState = painter, label = "backdrop") { p ->
            if (p != null) {
                androidx.compose.foundation.Image(
                    painter = p,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().scale(zoom)
                        .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier),
                )
            }
        }
        // Gradient wash for legibility, darkened for a more subdued backdrop, scaled by the tint level.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to base.copy(alpha = (0.55f * tintScale).coerceIn(0f, 1f)),
                    0.6f to base.copy(alpha = (0.85f * tintScale).coerceIn(0f, 1f)),
                    1f to base.copy(alpha = (0.98f * tintScale).coerceIn(0f, 1f)),
                ),
            ),
        )
    }
}

/**
 * A box-art tile with focus scale/glow and elevation shadow. Defaults to a 2:3 tile that crops the art
 * to fill; [aspectOverride] fixes a different shape. With [crop] = false it instead takes the art's own
 * aspect ratio and fits it whole (no crop); the caller then anchors one dimension (e.g. a fixed height)
 * and the other follows the cover's shape.
 */
@Composable
fun BoxArtTile(
    painter: Painter?,
    title: String,
    focused: Boolean,
    modifier: Modifier = Modifier,
    hovered: Boolean = false,
    crop: Boolean = true,
    // Tile ratio (w/h) supplied by the caller: in no-crop mode the art's own ratio from the aspect
    // cache, so the tile sizes deterministically before the art loads (no reflow); in crop mode a fixed
    // shape other than 2:3 (the Continue Playing rail's wide in-game art). Null falls back to the
    // painter's intrinsic size (no-crop) or 2:3 (crop).
    aspectOverride: Float? = null,
    // Show the art whole inside the tile instead of filling it. For a fixed-ratio tile holding art of
    // an unknown shape — a cover standing in for a missing title screen — so the rail stays uniform
    // without cropping the odd one out.
    fitArt: Boolean = false,
    scaleOverride: Float? = null,
    // The highlight border colour when [focused]; null follows the accent. Callers pass the configured
    // border-highlight colour so the box-art highlight matches the rest of the app.
    highlightColor: Color? = null,
    // Highlight border thickness when [focused]; callers pass the configured thickness (0.dp = none).
    highlightWidth: androidx.compose.ui.unit.Dp = 2.5.dp,
    // Supply the card's interaction source to enable the box-art inner shadow, which needs the raw
    // focus/hover state (the [focused] flag above is already gated by the border-highlight settings).
    interactionSource: androidx.compose.foundation.interaction.MutableInteractionSource? = null,
) {
    val colors = LocalRomMCartColors.current
    // Mouse hover zooms the art like focus does (the highlight), but only focus draws the border.
    // Callers can supply [scaleOverride] to drive the zoom themselves (e.g. to keep overlaid badges
    // in step with the art) — otherwise it's animated locally.
    val animated by animateFloatAsState(
        targetValue = if (focused || hovered) Tokens.FocusScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "focusScale",
    )
    val scale = scaleOverride ?: animated
    val borderColor by animateColorAsState(
        targetValue = if (focused) (highlightColor ?: colors.primary) else Color.Transparent,
        label = "focusBorder",
    )
    // In no-crop mode the tile takes the cover's own aspect ratio (falling back to 2:3 until the art has
    // loaded and its intrinsic size is known), so the whole image shows and its width follows its shape.
    val ratio = if (crop) {
        aspectOverride ?: Tokens.BoxArtRatio
    } else {
        aspectOverride
            ?: painter?.intrinsicSize
                ?.takeIf { it.isSpecified && it.width > 0f && it.height > 0f && it.width.isFinite() && it.height.isFinite() }
                ?.let { it.width / it.height }
            ?: Tokens.BoxArtRatio
    }
    // The inner shadow is hover/focus-gated, so it needs an interaction source to read. Callers that
    // manage their own (e.g. GameCard, which also feeds it gamepad focus) pass one; for the rest we
    // track hover locally so the effect still shows on covers like the game detail view, collections,
    // and widgets — otherwise only GameCard-based art would ever show it. Local hover uses a direct
    // pointerInput (not a fresh MutableInteractionSource), so the very first hover isn't dropped by the
    // interaction SharedFlow subscription race — which showed the shadow only on the second hover.
    // Hover/focus for the inner shadow are read here in the BODY (not inside a composed modifier), so the
    // interaction collector subscribes immediately and the first hover counts. Callers that pass an
    // interaction source (GameCard, feeding gamepad focus too) use it; the rest track hover via a local
    // pointerInput below.
    val ownSource = remember { MutableInteractionSource() }
    val shadowSource = interactionSource ?: ownSource
    var localHovered by remember { mutableStateOf(false) }
    val srcHovered by shadowSource.collectIsHoveredAsState()
    val srcFocused by shadowSource.collectIsFocusedAsState()
    val shadowHovered = if (interactionSource == null) localHovered else srcHovered
    val shadowFocused = if (interactionSource == null) false else srcFocused
    val shadowCfg = LocalBoxArtInnerShadow.current
    val shadowAlpha = rememberBoxArtInnerShadowAlpha(shadowHovered, shadowFocused)
    val shadowTint = shadowCfg.color ?: colors.primary
    val shadowStrength = shadowCfg.intensity.coerceIn(0.2f, 2f)
    Box(
        modifier = modifier
            .then(
                if (interactionSource == null) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                when (awaitPointerEvent().type) {
                                    PointerEventType.Enter -> localHovered = true
                                    PointerEventType.Exit -> localHovered = false
                                    else -> {}
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                },
            )
            .scale(scale)
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(Tokens.RadiusArt))
            .background(colors.surfaceStrong)
            .border(if (focused) highlightWidth else 0.dp, borderColor, RoundedCornerShape(Tokens.RadiusArt))
            // Last in the chain so the shadow overlays the art but sits under the accent border.
            .boxArtInnerShadow(shadowAlpha, shadowTint, shadowStrength, RoundedCornerShape(Tokens.RadiusArt)),
    ) {
        if (painter != null) {
            androidx.compose.foundation.Image(
                painter = painter,
                contentDescription = title,
                // The tile already matches the art's ratio in no-crop mode, so Fit shows it whole with no
                // letterbox bars; crop mode fills the fixed tile unless the caller asked to fit instead.
                contentScale = if (crop && !fitArt) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // Placeholder with title text.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(colors.surface, colors.surfaceStrong)),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    title,
                    color = colors.onMuted,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
    }
}

/** White-emphasis Play pill designed to sit over cover art (fixed overlay tokens). */
@Composable
fun PlayPill(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Tokens.RadiusPill))
            .background(Tokens.OverlayEmphasis)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Tokens.OverlayEmphasisText, fontWeight = FontWeight.Bold, fontSize = Tokens.FontMd)
    }
}

/** Uppercase eyebrow label (section headers). */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    val colors = LocalRomMCartColors.current
    Text(
        text.uppercase(),
        color = colors.onMuted,
        fontSize = Tokens.FontXs,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = androidx.compose.ui.unit.TextUnit(0.08f, androidx.compose.ui.unit.TextUnitType.Em),
        modifier = modifier,
    )
}
