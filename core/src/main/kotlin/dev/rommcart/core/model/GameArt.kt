package dev.rommcart.core.model

import dev.rommcart.core.prefs.ContinuePlayingArt

/**
 * Which image a Continue Playing card paints, and which one still needs fetching, for a given
 * [ContinuePlayingArt] mode.
 *
 * Both are pure lookups over a [Game] so the rule ("show the chosen art, fall back to the cover";
 * "fetch only what isn't cached and the server actually has") is testable without a DB or a server.
 */

/** The local file to paint for [mode], or null when this game has none and the card falls back to its cover. */
fun Game.continuePlayingArtPath(mode: ContinuePlayingArt): String? = when (mode) {
    ContinuePlayingArt.BOX_ART -> coverPath
    ContinuePlayingArt.TITLE_SCREEN -> titleScreenPath
    ContinuePlayingArt.SCREENSHOT -> screenshotPath
}

/**
 * The server URL to cache for [mode], or null when there's nothing to do — the art is already cached,
 * the server never reported one, or the mode is box art (covers are cached by the normal sync pass).
 */
fun Game.continuePlayingArtToFetch(mode: ContinuePlayingArt): String? {
    if (continuePlayingArtPath(mode) != null) return null
    return when (mode) {
        ContinuePlayingArt.BOX_ART -> null
        ContinuePlayingArt.TITLE_SCREEN -> urlTitleScreen
        ContinuePlayingArt.SCREENSHOT -> firstScreenshotUrl
    }?.takeIf { it.isNotBlank() }
}
