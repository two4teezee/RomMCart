package dev.argosy.desktop.input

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

    fun setActions(onConfirm: (() -> Unit)?, onContext: (() -> Unit)?) {
        confirm = onConfirm
        context = onContext
    }

    fun clearIf(onConfirm: (() -> Unit)?) {
        if (confirm === onConfirm) {
            confirm = null
            context = null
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
}

val LocalFocusActions = staticCompositionLocalOf { FocusActions() }
