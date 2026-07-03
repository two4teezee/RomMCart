package dev.argosy.desktop.input

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The last input device used; drives focus-chrome visibility (RomM v2 modality). */
enum class InputModality { MOUSE, KEYBOARD, GAMEPAD }

/** Abstract navigation/action events shared across keyboard and gamepad. */
enum class InputEvent {
    UP, DOWN, LEFT, RIGHT,
    CONFIRM, BACK,
    CONTEXT_MENU, SECONDARY,
    PAGE_LEFT, PAGE_RIGHT,
    QUICK_MENU, QUICK_SETTINGS,
    START,
}

/** Tracks the current input modality app-wide. */
class ModalityTracker {
    private val _modality = MutableStateFlow(InputModality.MOUSE)
    val modality: StateFlow<InputModality> = _modality.asStateFlow()

    fun report(m: InputModality) {
        if (_modality.value != m) _modality.value = m
    }

    val focusChromeVisible: Boolean
        get() = _modality.value != InputModality.MOUSE
}

val LocalModality = staticCompositionLocalOf { ModalityTracker() }

/**
 * A handler in the input priority stack. Higher entries (modals, drawers) get
 * first refusal on events, mirroring Argosy's InputDispatcher.
 */
interface InputHandler {
    /** Return true if the event was consumed. */
    fun onEvent(event: InputEvent): Boolean
}

/**
 * Priority-stacked input dispatcher: modal > drawer > screen. The top-most
 * handler that consumes an event wins.
 */
class InputDispatcher {
    private val stack = ArrayDeque<Pair<Int, InputHandler>>()
    private var counter = 0

    /** Registers a handler at [priority] (higher = first). Returns a removal token. */
    fun push(priority: Int, handler: InputHandler): Int {
        val id = counter++
        stack.addLast(id to handler)
        stack.sortByDescending { it.first }
        return id
    }

    fun remove(id: Int) {
        // id is not the priority; we stored insertion id separately via identity.
        val it = stack.indexOfFirst { it.second.hashCode() == id }
        if (it >= 0) stack.removeAt(it)
    }

    fun removeHandler(handler: InputHandler) {
        stack.removeAll { it.second === handler }
    }

    fun dispatch(event: InputEvent): Boolean {
        // Iterate a snapshot sorted by priority desc.
        for ((_, handler) in stack.sortedByDescending { it.first }) {
            if (handler.onEvent(event)) return true
        }
        return false
    }

    companion object {
        const val PRIORITY_SCREEN = 0
        const val PRIORITY_DRAWER = 100
        const val PRIORITY_MODAL = 200
        const val PRIORITY_CRITICAL = 300
    }
}

val LocalInputDispatcher = staticCompositionLocalOf { InputDispatcher() }
