package dev.rommcart.desktop.input

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Bridges the abstract input model to the currently focused UI element. Each
 * focusable tile registers its confirm/context actions while focused, so a
 * gamepad "A"/"X" (or keyboard Enter) invokes the right action regardless of
 * input device. This mirrors how RomM v2 unifies input across modalities.
 */
class FocusActions {
    private var confirm: (() -> Unit)? = null
    private var context: (() -> Unit)? = null
    private var secondary: (() -> Unit)? = null

    /**
     * True while a text field has keyboard focus. The root key handler checks this
     * before mapping raw keys to gamepad-style shortcuts (e.g. G/F), so typing into
     * a search or text field isn't hijacked by those global bindings.
     */
    var textInputFocused: Boolean = false

    fun setActions(onConfirm: (() -> Unit)?, onContext: (() -> Unit)?, onSecondary: (() -> Unit)? = null) {
        confirm = onConfirm
        context = onContext
        secondary = onSecondary
    }

    fun clearIf(onConfirm: (() -> Unit)?) {
        if (confirm === onConfirm) {
            confirm = null
            context = null
            secondary = null
        }
    }

    fun invokeConfirm(): Boolean {
        val c = confirm ?: return false
        c(); return true
    }

    fun invokeContext(): Boolean {
        val c = context ?: return false
        c(); return true
    }

    fun invokeSecondary(): Boolean {
        val c = secondary ?: return false
        c(); return true
    }
}

val LocalFocusActions = staticCompositionLocalOf { FocusActions() }
