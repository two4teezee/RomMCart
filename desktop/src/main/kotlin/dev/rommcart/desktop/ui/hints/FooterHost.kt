package dev.rommcart.desktop.ui.hints

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import dev.rommcart.desktop.input.InputButton

/** One button→label hint shown on the gamepad bar. [enabled] false dims it (action unavailable now). */
data class HintItem(val button: InputButton, val label: String, val enabled: Boolean = true)

/** The set of hints a screen or modal contributes while it's on screen. */
data class FooterEntry(val hints: List<HintItem>)

/**
 * Registration stack for the app-root gamepad hint bar (ported from Argosy Launcher's FooterHost).
 * Each screen/modal registers a [FooterEntry] for its composable lifetime; [top] returns the most
 * recently registered one, so an open modal's hints shadow the screen beneath it.
 */
class FooterHostController {
    private var nextId = 0L
    private val stack = mutableStateListOf<Pair<Long, FooterEntry>>()

    internal fun allocateId(): Long = nextId++

    internal fun set(id: Long, entry: FooterEntry) {
        val idx = stack.indexOfFirst { it.first == id }
        if (idx >= 0) stack[idx] = id to entry else stack.add(id to entry)
    }

    internal fun remove(id: Long) {
        stack.removeAll { it.first == id }
    }

    /** The active hint set (last registered wins), or null when nothing is registered. */
    val top: FooterEntry? get() = stack.lastOrNull()?.second
}

val LocalFooterHost = staticCompositionLocalOf { FooterHostController() }

/**
 * Registers gamepad hints on the root bar for this composable's lifetime. Call once near the top of a
 * screen (or modal). Hints are recomputed on recomposition, so labels can be dynamic.
 */
@Composable
fun ScreenHints(vararg hints: Pair<InputButton, String>) {
    ScreenHintsWithState(remember(hints.contentDeepToString()) { hints.map { HintItem(it.first, it.second) } })
}

@Composable
fun ScreenHintsWithState(hints: List<HintItem>) {
    val host = LocalFooterHost.current
    val id = remember { host.allocateId() }
    SideEffect { host.set(id, FooterEntry(hints)) }
    DisposableEffect(host, id) { onDispose { host.remove(id) } }
}
