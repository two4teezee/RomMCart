package dev.rommcart.desktop.input

import com.studiohartman.jamepad.ControllerManager
import com.studiohartman.jamepad.ControllerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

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
    // Gates input processing: gamepad events are only acted on while the app window is focused, so the
    // controller doesn't drive RomMCart while it sits in the background. Connection tracking continues.
    private val isActive: () -> Boolean = { true },
) {
    private val log = org.slf4j.LoggerFactory.getLogger(GamepadService::class.java)
    private var job: Job? = null
    private var manager: ControllerManager? = null

    // SDL has hard thread affinity: on macOS its IOKit hot-plug run-loop source is scheduled on the
    // thread that calls initSDLGamepad, and only update() calls on THAT SAME thread drain device
    // add/remove events. A pooled dispatcher (Dispatchers.IO) resumes on a different thread after each
    // delay(), so hot-plug was never seen. Pin the whole poll loop to one dedicated thread.
    private val sdlDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "gamepad-sdl").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    /** True while a controller is connected — drives the gamepad hint bar's "Smart" visibility. */
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    // Edge-detection state
    private var prev = ButtonSnapshot()
    private var navHeldSince = 0L
    private var lastNavEmit = 0L
    private var lastNavDir: InputEvent? = null

    fun start() {
        if (job != null) return
        job = scope.launch(sdlDispatcher) {
            val mgr = runCatching { ControllerManager().also { it.initSDLGamepad() } }
                .onFailure { log.warn("Gamepad init failed ({}): {}", it::class.simpleName, it.message) }
                .getOrNull() ?: return@launch
            log.info("Gamepad service started (SDL initialized)")
            manager = mgr
            var lastLoggedCount = -1
            while (isActive) {
                // Process SDL connect/disconnect events so controllers plugged in AFTER startup are
                // picked up (hot-plug) — without this, numControllers/getState never see late arrivals.
                runCatching { mgr.update() }
                val count = runCatching { mgr.numControllers }.getOrDefault(0)
                if (count != lastLoggedCount) { log.info("Gamepad controllers detected: {}", count); lastLoggedCount = count }
                val state = runCatching { mgr.getState(0) }.getOrNull()
                val isConnected = state != null && state.isConnected
                if (_connected.value != isConnected) { _connected.value = isConnected; log.info("Gamepad connected = {}", isConnected) }
                if (isConnected && isActive()) {
                    process(state!!)
                } else {
                    // Not processing (window unfocused or no pad): clear edge state so a button held
                    // while we were inactive doesn't fire the instant focus/connection returns.
                    prev = ButtonSnapshot()
                    lastNavDir = null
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
        edge(s.start, prev.start) { fire(InputEvent.START) }
        // Analog triggers are treated as digital buttons past a threshold (edge-triggered).
        val ltDown = s.leftTrigger > TRIGGER
        val rtDown = s.rightTrigger > TRIGGER
        edge(ltDown, prev.lt) { fire(InputEvent.TRIGGER_LEFT) }
        edge(rtDown, prev.rt) { fire(InputEvent.TRIGGER_RIGHT) }

        prev = ButtonSnapshot(
            a = s.a, b = s.b, x = s.x, y = s.y, lb = s.lb, rb = s.rb,
            lsClick = s.leftStickClick, rsClick = s.rightStickClick, start = s.start,
            lt = ltDown, rt = rtDown,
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
        _connected.value = false
        runCatching { sdlDispatcher.close() }
    }

    private data class ButtonSnapshot(
        val a: Boolean = false, val b: Boolean = false, val x: Boolean = false, val y: Boolean = false,
        val lb: Boolean = false, val rb: Boolean = false,
        val lsClick: Boolean = false, val rsClick: Boolean = false, val start: Boolean = false,
        val lt: Boolean = false, val rt: Boolean = false,
    )

    companion object {
        private const val POLL_MS = 16L
        private const val STICK = 0.6f
        private const val TRIGGER = 0.5f
        private const val INITIAL_DELAY = 350L
        private const val REPEAT_MS = 110L
    }
}
