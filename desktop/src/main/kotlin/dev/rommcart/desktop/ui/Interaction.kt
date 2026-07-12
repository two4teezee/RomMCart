package dev.rommcart.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import dev.rommcart.desktop.input.LocalFocusActions
import dev.rommcart.desktop.theme.LocalRomMCartColors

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
): Modifier = composed {
    val focusActions = LocalFocusActions.current
    this
        .onFocusChanged { fs ->
            if (fs.isFocused) focusActions.setActions(onConfirm, onContext) else focusActions.clearIf(onConfirm)
        }
        .focusable(interactionSource = interactionSource)
        .hoverable(interactionSource = interactionSource)
        .clickable(interactionSource = interactionSource, indication = null, onClick = onConfirm)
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
    if (hovered) background(LocalRomMCartColors.current.onBase.copy(alpha = 0.05f)) else this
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
    this
        .then(if (enabled && hovered) Modifier.background(LocalRomMCartColors.current.onBase.copy(alpha = 0.05f)) else Modifier)
        .hoverable(interaction, enabled = enabled)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
}
