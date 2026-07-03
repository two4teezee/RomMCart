package dev.argosy.desktop.input

import com.studiohartman.jamepad.ControllerManager
import com.studiohartman.jamepad.ControllerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Polls connected gamepads via Jamepad (SDL under the hood: XInput/DirectInput on
 * Windows) and emits abstract [InputEvent]s. Handles D-pad + left-stick nav with
 * initial-delay/repeat, and edge-triggered buttons. Right-stick click and stick
 * clicks map to quick menu/settings.
 */
class GamepadService(
    private val modality: ModalityTracker,
    private val onEvent: (InputEvent) -> Unit,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var manager: ControllerManager? = null

    // Edge-detection state
    private var prev = ButtonSnapshot()
    private var navHeldSince = 0L
    private var lastNavEmit = 0L
    private var lastNavDir: InputEvent? = null

    fun start() {
        if (job != null) return
        job = scope.launch(Dispatchers.IO) {
            val mgr = runCatching { ControllerManager().also { it.initSDLGamepad() } }.getOrNull() ?: return@launch
            manager = mgr
            while (isActive) {
                val state = runCatching { mgr.getState(0) }.getOrNull()
                if (state != null && state.isConnected) {
                    process(state)
                }
                delay(POLL_MS)
            }
        }
    }

    private fun process(s: ControllerState) {
        val now = System.currentTimeMillis()

        // Directional (dpad or left stick past deadzone)
        val dir = when {
            s.dpadUp || s.leftStickY > STICK -> InputEvent.UP
            s.dpadDown || s.leftStickY < -STICK -> InputEvent.DOWN
            s.dpadLeft || s.leftStickX < -STICK -> InputEvent.LEFT
            s.dpadRight || s.leftStickX > STICK -> InputEvent.RIGHT
            else -> null
        }
        if (dir != null) {
            modality.report(InputModality.GAMEPAD)
            if (dir != lastNavDir) {
                emitNav(dir); navHeldSince = now; lastNavEmit = now; lastNavDir = dir
            } else {
                val elapsed = now - navHeldSince
                val interval = if (elapsed > INITIAL_DELAY) REPEAT_MS else INITIAL_DELAY
                if (now - lastNavEmit >= interval) { emitNav(dir); lastNavEmit = now }
            }
        } else {
            lastNavDir = null
        }

        // Buttons (edge-triggered)
        edge(s.a, prev.a) { fire(InputEvent.CONFIRM) }
        edge(s.b, prev.b) { fire(InputEvent.BACK) }
        edge(s.x, prev.x) { fire(InputEvent.CONTEXT_MENU) }
        edge(s.y, prev.y) { fire(InputEvent.SECONDARY) }
        edge(s.lb, prev.lb) { fire(InputEvent.PAGE_LEFT) }
        edge(s.rb, prev.rb) { fire(InputEvent.PAGE_RIGHT) }
        edge(s.leftStickClick, prev.lsClick) { fire(InputEvent.QUICK_MENU) }
        edge(s.rightStickClick, prev.rsClick) { fire(InputEvent.QUICK_SETTINGS) }
        edge(s.start, prev.start) { fire(InputEvent.START) }

        prev = ButtonSnapshot(
            a = s.a, b = s.b, x = s.x, y = s.y, lb = s.lb, rb = s.rb,
            lsClick = s.leftStickClick, rsClick = s.rightStickClick, start = s.start,
        )
    }

    private inline fun edge(current: Boolean, previous: Boolean, action: () -> Unit) {
        if (current && !previous) action()
    }

    private fun emitNav(dir: InputEvent) = fire(dir)

    private fun fire(e: InputEvent) {
        modality.report(InputModality.GAMEPAD)
        onEvent(e)
    }

    fun stop() {
        job?.cancel(); job = null
        runCatching { manager?.quitSDLGamepad() }
        manager = null
    }

    private data class ButtonSnapshot(
        val a: Boolean = false, val b: Boolean = false, val x: Boolean = false, val y: Boolean = false,
        val lb: Boolean = false, val rb: Boolean = false,
        val lsClick: Boolean = false, val rsClick: Boolean = false, val start: Boolean = false,
    )

    companion object {
        private const val POLL_MS = 16L
        private const val STICK = 0.6f
        private const val INITIAL_DELAY = 350L
        private const val REPEAT_MS = 110L
    }
}
