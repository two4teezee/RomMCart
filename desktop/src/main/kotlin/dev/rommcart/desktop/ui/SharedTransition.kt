package dev.rommcart.desktop.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/**
 * The Compose analogue of RomM's web View-Transitions morph (a shared `view-transition-name` on the
 * clicked cover that the browser pairs with the detail hero). Here the navigation host installs a
 * [SharedTransitionScope] (via [SharedTransitionLayout]) and, per screen, an [AnimatedVisibilityScope]
 * (from `AnimatedContent`); a cover tagged with the same key in both the grid and the detail view then
 * morphs (translate + scale) between its two positions while the rest of the content crossfades.
 *
 * Both are null outside the animated nav host (e.g. the Home rails), where covers render normally.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

val LocalNavAnimatedScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/** Duration of the cover morph + content crossfade; kept modest so navigation still feels snappy. */
const val CoverMorphMillis = 280

/**
 * The tile whose cover should morph on the next navigation, identified by a per-instance id (e.g.
 * "grid-42", "home-recent-42"). Mirrors RomM's module-level `pendingMorphName`: because a game can
 * appear in several Home rails at once, only the *clicked* tile paints the shared key — two tiles with
 * the same ROM never collide. A tile sets this in its activation handler just before navigating.
 */
val clickedMorphSource = mutableStateOf<String?>(null)

/** Shared-element morph on [key]; null (or outside a transition scope) is a no-op. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedMorphElement(key: String?): Modifier {
    if (key == null) return this
    val scope = LocalSharedTransitionScope.current ?: return this
    val animatedScope = LocalNavAnimatedScope.current ?: return this
    return with(scope) {
        this@sharedMorphElement.sharedElement(
            rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedScope,
            boundsTransform = { _, _ -> tween(CoverMorphMillis) },
        )
    }
}

/** A game cover morph. [gameId] null = no-op. */
@Composable
fun Modifier.gameCoverSharedElement(gameId: Long?): Modifier =
    sharedMorphElement(gameId?.let { "rom-cover-$it" })

/** A collection cover morph. [collectionId] null = no-op. */
@Composable
fun Modifier.collectionCoverSharedElement(collectionId: Long?): Modifier =
    sharedMorphElement(collectionId?.let { "coll-cover-$it" })
