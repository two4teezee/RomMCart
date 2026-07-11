package dev.argosy.desktop.ui

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.painter.Painter
import dev.argosy.desktop.theme.ArtBackdrop
import dev.argosy.desktop.theme.rememberLocalPainter
import dev.argosy.desktop.theme.rememberPlatformIconPainter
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
 * The screen backdrop: shows the hovered element's art (crossfading via [ArtBackdrop]) when one is
 * active, otherwise the screen's own [default] (e.g. a random cover or platform icon).
 */
@Composable
fun HoverBackdrop(default: Painter?, defaultZoom: Float = 1f) {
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
        painter = hoverPainter ?: default,
        zoom = if (hoverPainter != null) (src?.zoom ?: 1f) else defaultZoom,
    )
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
