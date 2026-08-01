package dev.rommcart.core.gaming

import dev.rommcart.core.model.Game
import dev.rommcart.core.util.TextUtils
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GamingHistoryMatcherTest {

    private fun entry(title: String, year: Int = 1990) =
        GamingHistoryEntry(title, year, emptyList(), "https://en.wikipedia.org/wiki/$title")

    private fun game(id: Long, title: String, platformSlug: String, searchTitle: String? = null) = Game(
        id = id,
        rommId = id,
        platformId = id,
        platformSlug = platformSlug,
        title = title,
        sortTitle = TextUtils.sortTitle(title),
        searchTitle = searchTitle ?: TextUtils.normalizeSearch(title),
    )

    @Test
    fun matchesOnNormalizedTitle() {
        val ecco = game(1, "Ecco the Dolphin", "genesis")
        val result = GamingHistoryMatcher.match(listOf(entry("Ecco the Dolphin")), listOf(ecco))
        assertEquals(listOf(ecco), result.values.single())
    }

    @Test
    fun ignoresCaseAccentsAndPunctuation() {
        val herc = game(1, "Herc's Adventures", "psx")
        val pokemon = game(2, "Pokemon Red", "gb")
        val result = GamingHistoryMatcher.match(
            listOf(entry("HERC'S ADVENTURES"), entry("Pokémon Red")),
            listOf(herc, pokemon),
        )
        assertEquals(setOf(herc, pokemon), result.values.flatten().toSet())
    }

    @Test
    fun oneEntryCanMatchSeveralPlatforms() {
        val genesis = game(1, "Ecco the Dolphin", "genesis")
        val segacd = game(2, "Ecco the Dolphin", "segacd")
        val other = game(3, "Sonic the Hedgehog", "genesis")
        val result = GamingHistoryMatcher.match(listOf(entry("Ecco the Dolphin")), listOf(genesis, segacd, other))
        // Ordered by platform slug so the widget's list doesn't reshuffle between recompositions.
        assertEquals(listOf(genesis, segacd), result.values.single())
    }

    @Test
    fun unmatchedEntriesAreAbsentFromTheMap() {
        val result = GamingHistoryMatcher.match(
            listOf(entry("Ecco the Dolphin"), entry("Some Game You Don't Own")),
            listOf(game(1, "Ecco the Dolphin", "genesis")),
        )
        assertEquals(1, result.size)
        assertTrue(result.keys.single().title == "Ecco the Dolphin")
        assertTrue(result[entry("Some Game You Don't Own")].orEmpty().isEmpty())
    }

    /** Different games sharing a title must not bleed into each other's rows. */
    @Test
    fun doesNotMatchDifferentTitles() {
        val result = GamingHistoryMatcher.match(
            listOf(entry("Super Mario Land")),
            listOf(game(1, "Super Mario Land 2: 6 Golden Coins", "gb")),
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun fallsBackToNormalizingWhenSearchTitleIsBlank() {
        val legacy = game(1, "Ecco the Dolphin", "genesis", searchTitle = "")
        val result = GamingHistoryMatcher.match(listOf(entry("Ecco the Dolphin")), listOf(legacy))
        assertEquals(listOf(legacy), result.values.single())
    }

    @Test
    fun emptyInputsYieldNoMatches() {
        assertTrue(GamingHistoryMatcher.match(emptyList(), listOf(game(1, "Ecco", "genesis"))).isEmpty())
        assertTrue(GamingHistoryMatcher.match(listOf(entry("Ecco")), emptyList()).isEmpty())
    }
}
