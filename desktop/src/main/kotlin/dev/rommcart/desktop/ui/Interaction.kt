package dev.rommcart.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asSkiaPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import dev.rommcart.desktop.input.InputModality
import dev.rommcart.desktop.input.LocalFocusActions
import dev.rommcart.desktop.input.LocalModality
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens

/**
 * Makes an element focusable + clickable and registers its confirm/context
 * actions with [FocusActions] while focused, so gamepad/keyboard confirm works.
 * Returns focus state via [content] so callers can render focus chrome.
 */
@Composable
fun rememberInteraction(): MutableInteractionSource = remember { MutableInteractionSource() }

fun Modifier.focusItem(
    interactionSource: MutableInteractionSource,
    onConfirm: () -> Unit,
    onContext: (() -> Unit)? = null,
    onSecondary: (() -> Unit)? = null,
): Modifier = composed {
    val focusActions = LocalFocusActions.current
    val focused by interactionSource.collectIsFocusedAsState()
    // Keep this element's actions registered for as long as it's focused, refreshed on every
    // recomposition — so a value captured in [onConfirm] (e.g. a toggle's current checked state) never
    // goes stale, and a button that stays focused while a popup opens/closes re-registers itself once
    // the popup is gone. Relying only on the focus-gain edge (below) left the last-registered closure
    // stale whenever the item recomposed without a fresh gain event.
    if (focused) {
        SideEffect { focusActions.setActions(onConfirm, onContext, onSecondary) }
    }
    this
        .onFocusChanged { fs ->
            if (fs.isFocused) focusActions.setActions(onConfirm, onContext, onSecondary) else focusActions.clearIf(onConfirm)
        }
        .focusable(interactionSource = interactionSource)
        .hoverable(interactionSource = interactionSource)
        .clickable(interactionSource = interactionSource, indication = null, onClick = onConfirm)
}

/**
 * Solid accent-border highlight appearance, provided from settings at the root. Independent of the glow:
 * [enabled] is the master switch; [onHover]/[onGamepad] pick which input contexts light it up; [color]
 * null = follow the accent color.
 */
data class HighlightBorderConfig(
    val enabled: Boolean = true,
    val onHover: Boolean = true,
    val onGamepad: Boolean = true,
    val color: Color? = null,
    /** Accent border thickness; 0.dp means "no accent border" (highlight then relies on bg/glow). */
    val width: androidx.compose.ui.unit.Dp = 2.dp,
)

val LocalHighlightBorder = staticCompositionLocalOf { HighlightBorderConfig() }

/** Focus-glow appearance, provided from settings at the root. [color] null = follow the accent color. */
data class FocusGlowConfig(
    val enabled: Boolean = false,
    val onHover: Boolean = true,
    val onGamepad: Boolean = true,
    val intensity: Float = 1f,
    val color: Color? = null,
)

val LocalFocusGlow = staticCompositionLocalOf { FocusGlowConfig() }

/**
 * Box-art inner-shadow appearance, provided from settings at the root. Mirrors [FocusGlowConfig], but
 * applies only to box art: instead of blooming outward it darkens inward from the cover's edges.
 * [color] null = follow the accent color.
 */
data class BoxArtInnerShadowConfig(
    val enabled: Boolean = false,
    val onHover: Boolean = true,
    val onGamepad: Boolean = true,
    val intensity: Float = 1f,
    val color: Color? = null,
)

val LocalBoxArtInnerShadow = staticCompositionLocalOf { BoxArtInnerShadowConfig() }

/**
 * Whether an element should show its solid accent-border highlight. Driven by [LocalHighlightBorder]:
 * true under gamepad/keyboard focus (when [HighlightBorderConfig.onGamepad]) or mouse hover (when
 * [HighlightBorderConfig.onHover] and the mouse is the active device). Use this in place of a bare
 * `isFocused()` for any border/tint that represents the highlight, so a programmatic focus (e.g. landing
 * on the Play button when a detail view opens) doesn't light up while the user is on the mouse, and so
 * the border/glow are independently controllable.
 */
@Composable
fun MutableInteractionSource.isHighlighted(): Boolean {
    val focused by collectIsFocusedAsState()
    val hovered by collectIsHoveredAsState()
    val modality by LocalModality.current.modality.collectAsState()
    val cfg = LocalHighlightBorder.current
    if (!cfg.enabled) return false
    // Hover chrome shows only while the mouse is the active device — so navigating with a controller
    // hides the highlight under a resting cursor (and vice-versa), never both at once.
    return (focused && modality != InputModality.MOUSE && cfg.onGamepad) ||
        (hovered && modality == InputModality.MOUSE && cfg.onHover)
}

/** The configured border-highlight colour (or the accent when unset). */
@Composable
fun highlightBorderColor(): Color = LocalHighlightBorder.current.color ?: LocalRomMCartColors.current.primary

/** The configured border-highlight thickness (0.dp = no accent border). */
@Composable
fun highlightBorderWidth(): androidx.compose.ui.unit.Dp = LocalHighlightBorder.current.width

/**
 * Draws the accent highlight border when [highlighted] (at the configured thickness + colour), else an
 * [idleWidth]/[idleColor] resting border. When the configured thickness is 0.dp the accent border is
 * skipped and the idle border is kept, so "None" thickness relies on background/glow instead.
 */
@Composable
fun Modifier.highlightBorder(
    highlighted: Boolean,
    shape: Shape,
    idleColor: Color,
    idleWidth: androidx.compose.ui.unit.Dp = 1.dp,
): Modifier {
    val cfg = LocalHighlightBorder.current
    val colors = LocalRomMCartColors.current
    val showAccent = highlighted && cfg.width > 0.dp
    return border(
        if (showAccent) cfg.width else idleWidth,
        if (showAccent) (cfg.color ?: colors.primary) else idleColor,
        shape,
    )
}

/**
 * A soft glow that traces a focused element's [shape] outline and blooms outward from it, complementing
 * the element's own accent border — shown only under gamepad/keyboard focus (never mouse hover). Rendered
 * as a Skia-blurred stroke of the shape's own outline, so it hugs the border rather than filling the
 * centre. MUST be placed **before** any `.clip(...)` in the chain, or the outward bloom gets clipped away.
 * Colour follows the settings glow colour (or accent), with per-call [color] override; strength scales
 * the bloom radius + opacity.
 */
fun Modifier.focusGlow(
    interactionSource: MutableInteractionSource,
    shape: Shape = androidx.compose.foundation.shape.RoundedCornerShape(Tokens.RadiusCard),
    color: Color? = null,
): Modifier = composed {
    val cfg = LocalFocusGlow.current
    val colors = LocalRomMCartColors.current
    val modality by LocalModality.current.modality.collectAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    // Show under gamepad/keyboard focus or mouse hover, each gated by its own toggle (and hover only
    // while the mouse is the active device).
    val highlighted = (focused && modality != InputModality.MOUSE && cfg.onGamepad) ||
        (hovered && modality == InputModality.MOUSE && cfg.onHover)
    val active = cfg.enabled && highlighted
    val alpha by animateFloatAsState(if (active) 1f else 0f, tween(150), label = "focusGlow")
    val tint = color ?: cfg.color ?: colors.primary
    val strength = cfg.intensity.coerceIn(0.2f, 2f)
    // Keep the draw node in the chain unconditionally and gate on [alpha] inside the draw phase, so the
    // glow animates in reliably on the first hover (returning `this` while alpha≈0 dropped it).
    drawBehind {
        if (alpha <= 0.001f) return@drawBehind
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = androidx.compose.ui.graphics.Path().apply {
            when (outline) {
                is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
                is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
                is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
            }
        }
        // Two blurred passes: a tight bright ring at the border + a wider soft bloom emanating outward.
        val strokePx = 2.dp.toPx()
        drawIntoCanvas { canvas ->
            fun ring(blurDp: Float, a: Float, widthMul: Float) {
                val paint = org.jetbrains.skia.Paint().apply {
                    // Strength scales both the bloom radius (below) and the opacity, so the Settings
                    // "Glow strength" presets are actually visible — not just a subtle blur change.
                    this.color = tint.copy(alpha = (a * alpha * strength).coerceIn(0f, 1f)).toArgb()
                    mode = org.jetbrains.skia.PaintMode.STROKE
                    strokeWidth = strokePx * widthMul
                    isAntiAlias = true
                    maskFilter = org.jetbrains.skia.MaskFilter.makeBlur(
                        org.jetbrains.skia.FilterBlurMode.NORMAL,
                        (blurDp * strength).dp.toPx().coerceAtLeast(0.1f),
                    )
                }
                canvas.nativeCanvas.drawPath(path.asSkiaPath(), paint)
            }
            ring(blurDp = 9f, a = 0.35f, widthMul = 3f) // wide outward bloom
            ring(blurDp = 3f, a = 0.55f, widthMul = 1.5f) // tight ring hugging the border
        }
    }
}

/**
 * A soft shadow cast *inward* from a box art's [shape] edges — the counterpart to [focusGlow], which
 * blooms outward. Drawn as a blurred stroke of the shape's outline clipped to the shape itself, so only
 * the inner half survives and the art darkens towards its border. Place this **after** the `.clip(...)`
 * (and after any `.border(...)`, so the accent border stays crisp on top) — it overlays the content
 * rather than drawing behind it. Colour follows the settings shadow colour (or accent); intensity scales
 * the spread and opacity.
 */
fun Modifier.boxArtInnerShadow(
    alpha: Float,
    tint: Color,
    strength: Float,
    shape: Shape = androidx.compose.foundation.shape.RoundedCornerShape(Tokens.RadiusArt),
): Modifier = drawWithContent {
    // A pure draw modifier: all reactive state (hover/focus/modality/config/animation) is computed in
    // the caller's composable BODY and passed in as [alpha]. This is deliberately NOT a `composed {}`
    // modifier — a composed block's interaction collector subscribes a beat late and dropped the very
    // first hover, so the shadow only appeared on the second hover.
    drawContent()
    if (alpha <= 0.001f) return@drawWithContent
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = androidx.compose.ui.graphics.Path().apply {
        when (outline) {
            is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
            is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
            is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
        }
    }
    val skiaPath = path.asSkiaPath()
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        native.save()
        // Clip to the art so the stroke's outer half is discarded, leaving an inward-only falloff.
        native.clipPath(skiaPath, true)
        fun edge(blurDp: Float, a: Float, widthDp: Float) {
            val paint = org.jetbrains.skia.Paint().apply {
                this.color = tint.copy(alpha = (a * alpha * strength).coerceIn(0f, 1f)).toArgb()
                mode = org.jetbrains.skia.PaintMode.STROKE
                // Doubled because the outer half of the stroke falls outside the clip.
                strokeWidth = (widthDp * strength).dp.toPx() * 2f
                isAntiAlias = true
                maskFilter = org.jetbrains.skia.MaskFilter.makeBlur(
                    org.jetbrains.skia.FilterBlurMode.NORMAL,
                    (blurDp * strength).dp.toPx().coerceAtLeast(0.1f),
                )
            }
            native.drawPath(skiaPath, paint)
        }
        edge(blurDp = 10f, a = 0.55f, widthDp = 10f) // broad falloff reaching into the art
        edge(blurDp = 4f, a = 0.45f, widthDp = 3f) // denser darkening right at the edge
        native.restore()
    }
}

/**
 * Resolves the box-art inner-shadow config into an animated [alpha] for the current hover/focus state,
 * to be handed to the pure [boxArtInnerShadow] draw modifier. Computed in the composable BODY (not a
 * `composed {}` modifier) so the interaction collector subscribes immediately and the first hover counts.
 */
@Composable
fun rememberBoxArtInnerShadowAlpha(hovered: Boolean, focused: Boolean): Float {
    val cfg = LocalBoxArtInnerShadow.current
    val modality by LocalModality.current.modality.collectAsState()
    val highlighted = (focused && modality != InputModality.MOUSE && cfg.onGamepad) ||
        (hovered && modality == InputModality.MOUSE && cfg.onHover)
    val active = cfg.enabled && highlighted
    val alpha by animateFloatAsState(if (active) 1f else 0f, tween(150), label = "boxArtInnerShadow")
    return alpha
}

@Composable
fun MutableInteractionSource.isFocused(): Boolean {
    val focused by collectIsFocusedAsState()
    return focused
}

/** Mouse-hover state, for revealing a hover-only affordance (e.g. an edit icon) on a card. */
@Composable
fun MutableInteractionSource.isHovered(): Boolean {
    val hovered by collectIsHoveredAsState()
    return hovered
}

/**
 * A very subtle translucent veil for button hover feedback. Layer it right after the element's base
 * background (and after its `clip`, so it respects rounded corners); it draws nothing when not hovered.
 */
fun Modifier.hoverHighlight(hovered: Boolean): Modifier = composed {
    // Only while the mouse is the active device, so it doesn't linger under a resting cursor during
    // controller navigation.
    val modality by LocalModality.current.modality.collectAsState()
    if (hovered && modality == InputModality.MOUSE) background(LocalRomMCartColors.current.onBase.copy(alpha = 0.05f)) else this
}

/**
 * One-stop clickable for plain buttons: the same subtle hover veil as [hoverHighlight] plus a
 * click handler with the default Material indication suppressed, so every button hovers identically.
 * Use in place of `.clickable { … }` (after the element's `clip`/`background`). For buttons that also
 * need focus chrome, keep [focusItem] + [hoverHighlight] instead.
 */
fun Modifier.hoverButton(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val modality by LocalModality.current.modality.collectAsState()
    this
        .then(if (enabled && hovered && modality == InputModality.MOUSE) Modifier.background(LocalRomMCartColors.current.onBase.copy(alpha = 0.05f)) else Modifier)
        .hoverable(interaction, enabled = enabled)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
}
