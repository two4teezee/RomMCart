package dev.rommcart.desktop.ui

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Click-and-drag ("flick") scrolling for a scrollable, with a release-velocity fling.
 *
 * Compose's built-in scroll gesture deliberately ignores mouse drags (its `canDrag` check rejects
 * `PointerType.Mouse`), so on desktop a rail can only be scrolled by the wheel or by moving focus. This
 * modifier adds the drag back with a plain `draggable`, whose default `canDrag` accepts every pointer.
 *
 * Place it on the scrollable itself. Once the drag passes touch slop, `draggable` consumes the pointer's
 * movement, which cancels the press on whatever card the drag started on — so a flick never opens a game.
 */
@Composable
fun Modifier.dragScroll(
    state: ScrollableState,
    orientation: Orientation = Orientation.Horizontal,
): Modifier {
    val flingBehavior = ScrollableDefaults.flingBehavior()
    // `dispatchRawDelta` scrolls synchronously from the (non-suspending) drag callback. Routing each
    // event through `scrollBy` in its own coroutine instead makes consecutive deltas fight over the
    // scroll mutex, and the drag stutters.
    val dragState = rememberDraggableState { delta -> state.dispatchRawDelta(-delta) }
    return draggable(
        state = dragState,
        orientation = orientation,
        // A grab mid-fling must stop the fling first, or the animation keeps pushing against the drag.
        // An empty user-input-priority scroll session is enough to cancel it.
        onDragStarted = { state.scroll(MutatePriority.UserInput) {} },
        onDragStopped = { velocity -> state.scroll { with(flingBehavior) { performFling(-velocity) } } },
    )
}
