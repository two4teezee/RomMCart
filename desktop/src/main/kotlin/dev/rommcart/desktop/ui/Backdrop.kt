package dev.rommcart.desktop.ui

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.painter.Painter
import dev.rommcart.desktop.theme.ArtBackdrop
import dev.rommcart.desktop.theme.rememberLocalPainter
import dev.rommcart.desktop.theme.rememberPlatformIconPainter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What a hovered element wants the screen backdrop to show: a local cover, or a platform icon (zoomed). */
data class BackdropSource(
    val coverPath: String? = null,
    val platformSlug: String? = null,
    val zoom: Float = 1f,
)

/**
 * Drives the screen backdrop from whatever the pointer is hovering. Hysteresis is twofold: a new
 * source must be hovered for [DWELL_MS] before it takes over (so sweeping the pointer across a grid
 * doesn't strobe the background), and leaving an element does NOT revert — the last hovered art stays
 * until something else wins, avoiding flicker in the gaps between items. Reset on screen changes.
 */
class BackdropController(private val scope: CoroutineScope) {
    private val _active = MutableStateFlow<BackdropSource?>(null)
    val active: StateFlow<BackdropSource?> = _active.asStateFlow()

    // The current screen's default art (shown when nothing is hovered). Screens register it via
    // [RegisterBackdrop]; the single full-window [BackdropLayer] in RootShell renders it.
    var defaultPainter by mutableStateOf<Painter?>(null)
        private set
    var defaultZoom by mutableStateOf(1f)
        private set

    fun setDefault(painter: Painter?, zoom: Float) {
        defaultPainter = painter
        defaultZoom = zoom
    }

    private var pending: BackdropSource? = null
    private var commitJob: Job? = null

    fun enter(source: BackdropSource) {
        if (source == _active.value || source == pending) return
        pending = source
        commitJob?.cancel()
        commitJob = scope.launch {
            delay(DWELL_MS)
            if (pending == source) _active.value = source
        }
    }

    /** Only cancels a not-yet-committed change for the element being left; the committed art is sticky. */
    fun exit(source: BackdropSource) {
        if (pending == source) {
            pending = null
            commitJob?.cancel()
        }
    }

    /** Clears everything so a newly-entered screen shows its own default until something is hovered. */
    fun reset() {
        pending = null
        commitJob?.cancel()
        _active.value = null
    }

    companion object {
        const val DWELL_MS = 180L
    }
}

val LocalBackdrop = staticCompositionLocalOf<BackdropController> {
    error("No BackdropController provided")
}

/**
 * The single, full-window backdrop layer (rendered once by RootShell, behind the nav rail so the art
 * originates at the window's top-left). Shows the hovered element's art when one is active, otherwise
 * the current screen's registered default (see [RegisterBackdrop]).
 */
@Composable
fun BackdropLayer() {
    val controller = LocalBackdrop.current
    val src by controller.active.collectAsState()
    // Both resolvers no-op on null input, so calling them unconditionally is safe.
    val coverPainter = rememberLocalPainter(src?.coverPath)
    val iconPainter = rememberPlatformIconPainter(src?.platformSlug)
    val hoverPainter = when {
        src?.platformSlug != null -> iconPainter
        src?.coverPath != null -> coverPainter
        else -> null
    }
    ArtBackdrop(
        painter = hoverPainter ?: controller.defaultPainter,
        zoom = if (hoverPainter != null) (src?.zoom ?: 1f) else controller.defaultZoom,
    )
}

/**
 * Screens call this to declare their default backdrop art (and zoom). It's a side-effect only — the
 * actual drawing happens in the window-level [BackdropLayer] — so the background spans the whole
 * window rather than only the content area to the right of the nav rail.
 */
@Composable
fun RegisterBackdrop(painter: Painter?, zoom: Float = 1f) {
    val controller = LocalBackdrop.current
    LaunchedEffect(painter, zoom) { controller.setDefault(painter, zoom) }
}

/** Makes an element feed the screen backdrop while hovered. No-op when [source] is null (e.g. no art). */
fun Modifier.hoverBackdrop(source: BackdropSource?): Modifier = composed {
    val controller = LocalBackdrop.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    LaunchedEffect(hovered, source) {
        val s = source ?: return@LaunchedEffect
        if (hovered) controller.enter(s) else controller.exit(s)
    }
    hoverable(interaction)
}
