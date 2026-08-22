package dev.rommcart.core

import dev.rommcart.core.model.Game
import dev.rommcart.core.model.continuePlayingArtPath
import dev.rommcart.core.model.continuePlayingArtToFetch
import dev.rommcart.core.prefs.ContinuePlayingArt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ContinuePlayingArtTest {
    private fun game(
        coverPath: String? = "/cache/cover.webp",
        urlTitleScreen: String? = null,
        titleScreenPath: String? = null,
        screenshotUrls: String? = null,
        screenshotPath: String? = null,
    ) = Game(
        rommId = 1,
        platformId = 1,
        platformSlug = "snes",
        title = "Chrono Trigger",
        sortTitle = "chrono trigger",
        searchTitle = "chrono trigger",
        coverPath = coverPath,
        urlTitleScreen = urlTitleScreen,
        titleScreenPath = titleScreenPath,
        screenshotUrls = screenshotUrls,
        screenshotPath = screenshotPath,
    )

    @Test
    fun eachStylePaintsItsOwnArt() {
        val g = game(titleScreenPath = "/cache/titlescreen.webp", screenshotPath = "/cache/screenshot.webp")
        assertEquals("/cache/cover.webp", g.continuePlayingArtPath(ContinuePlayingArt.BOX_ART))
        assertEquals("/cache/titlescreen.webp", g.continuePlayingArtPath(ContinuePlayingArt.TITLE_SCREEN))
        assertEquals("/cache/screenshot.webp", g.continuePlayingArtPath(ContinuePlayingArt.SCREENSHOT))
    }

    @Test
    fun uncachedArtReadsAsNoneSoTheCardFallsBackToItsCover() {
        val g = game(urlTitleScreen = "/assets/romm/resources/title.png")
        assertNull(g.continuePlayingArtPath(ContinuePlayingArt.TITLE_SCREEN))
        assertNull(g.continuePlayingArtPath(ContinuePlayingArt.SCREENSHOT))
    }

    @Test
    fun fetchesOnlyWhatIsMissingAndKnown() {
        val g = game(urlTitleScreen = "/assets/romm/resources/title.png")
        assertEquals("/assets/romm/resources/title.png", g.continuePlayingArtToFetch(ContinuePlayingArt.TITLE_SCREEN))
        // Nothing to fetch: no screenshot reported, and covers are cached by the normal sync pass.
        assertNull(g.continuePlayingArtToFetch(ContinuePlayingArt.SCREENSHOT))
        assertNull(g.continuePlayingArtToFetch(ContinuePlayingArt.BOX_ART))
    }

    @Test
    fun cachedArtIsNotRefetched() {
        val g = game(
            urlTitleScreen = "/assets/romm/resources/title.png",
            titleScreenPath = "/cache/titlescreen.webp",
        )
        assertNull(g.continuePlayingArtToFetch(ContinuePlayingArt.TITLE_SCREEN))
    }

    @Test
    fun screenshotArtUsesTheFirstOfThePipeJoinedList() {
        val g = game(screenshotUrls = "  |/resources/shot-1.png|/resources/shot-2.png")
        assertEquals("/resources/shot-1.png", g.continuePlayingArtToFetch(ContinuePlayingArt.SCREENSHOT))
    }

    @Test
    fun blankUrlsAreNotWorthFetching() {
        val g = game(urlTitleScreen = "   ", screenshotUrls = "")
        assertNull(g.continuePlayingArtToFetch(ContinuePlayingArt.TITLE_SCREEN))
        assertNull(g.continuePlayingArtToFetch(ContinuePlayingArt.SCREENSHOT))
    }
}
