package dev.rommcart.desktop.input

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
    TRIGGER_LEFT, TRIGGER_RIGHT,
    QUICK_MENU,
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
 * Priority-stacked input dispatcher: modal > drawer > screen. The highest-priority
 * handler that consumes an event wins; within a priority tier the newest handler
 * gets first refusal (so the topmost modal shadows an older one).
 */
class InputDispatcher {
    private data class Entry(val id: Int, val priority: Int, val handler: InputHandler)

    private val log = org.slf4j.LoggerFactory.getLogger(InputDispatcher::class.java)
    private val stack = mutableListOf<Entry>()
    private var counter = 0

    /** Registers a handler at [priority] (higher = first). Returns a removal token. */
    @Synchronized
    fun push(priority: Int, handler: InputHandler): Int {
        val id = counter++
        stack.add(Entry(id, priority, handler))
        return id
    }

    @Synchronized
    fun remove(id: Int) {
        stack.removeAll { it.id == id }
    }

    @Synchronized
    fun removeHandler(handler: InputHandler) {
        stack.removeAll { it.handler === handler }
    }

    fun dispatch(event: InputEvent): Boolean {
        val snapshot = synchronized(this) {
            stack.sortedWith(compareByDescending<Entry> { it.priority }.thenByDescending { it.id })
        }
        // TEMP troubleshooting: trace each event + which handler consumes it, and guard against a
        // throwing handler taking the app down (log + skip instead of crashing).
        log.info("input {} -> {} handler(s)", event, snapshot.size)
        for (entry in snapshot) {
            val consumed = try {
                entry.handler.onEvent(event)
            } catch (t: Throwable) {
                log.error("input handler (priority={}) threw on {}: {}", entry.priority, event, t.toString(), t)
                false
            }
            if (consumed) {
                log.info("input {} consumed by handler priority={}", event, entry.priority)
                return true
            }
        }
        log.info("input {} unconsumed", event)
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

/** Whether a gamepad is currently connected (from [GamepadService.connected]); drives the hint bar. */
val LocalGamepadConnected = staticCompositionLocalOf<StateFlow<Boolean>> { MutableStateFlow(false) }

/**
 * Registers an [InputHandler] on the dispatcher for this composable's lifetime — screens use it to
 * override or extend the global handler (e.g. GameDetail claiming PAGE_LEFT/RIGHT), and modals use
 * it at [InputDispatcher.PRIORITY_MODAL] to trap BACK while open.
 */
@androidx.compose.runtime.Composable
fun ScreenInputHandler(
    priority: Int = InputDispatcher.PRIORITY_SCREEN + 10,
    handle: (InputEvent) -> Boolean,
) {
    val dispatcher = LocalInputDispatcher.current
    val latest = androidx.compose.runtime.rememberUpdatedState(handle)
    androidx.compose.runtime.DisposableEffect(dispatcher, priority) {
        val handler = object : InputHandler {
            override fun onEvent(event: InputEvent): Boolean = latest.value(event)
        }
        dispatcher.push(priority, handler)
        onDispose { dispatcher.removeHandler(handler) }
    }
}
