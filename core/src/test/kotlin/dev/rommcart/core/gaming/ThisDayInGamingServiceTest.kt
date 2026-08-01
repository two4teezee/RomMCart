package dev.rommcart.core.gaming

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Pins the parsing of Wikidata's SPARQL JSON. The fixture is a verbatim excerpt of a real
 * `query.wikidata.org/sparql` response for July 31 — including the empty-`platforms` row that
 * `GROUP_CONCAT` produces for a game with no platform statements — so a change in the response shape
 * fails here rather than silently emptying the widget.
 */
class ThisDayInGamingServiceTest {
    private val service = ThisDayInGamingService()

    private val response = """
        {
          "head": { "vars": [ "gameLabel", "year", "article", "platforms" ] },
          "results": { "bindings": [
            {
              "gameLabel": { "xml:lang": "en", "type": "literal", "value": "Ecco the Dolphin" },
              "article": { "type": "uri", "value": "https://en.wikipedia.org/wiki/Ecco_the_Dolphin_(video_game)" },
              "year": { "datatype": "http://www.w3.org/2001/XMLSchema#integer", "type": "literal", "value": "1992" },
              "platforms": { "type": "literal", "value": "macOS, Sega Genesis/Mega Drive, Microsoft Windows" }
            },
            {
              "gameLabel": { "xml:lang": "en", "type": "literal", "value": "Super Mario Land" },
              "article": { "type": "uri", "value": "https://en.wikipedia.org/wiki/Super_Mario_Land" },
              "year": { "datatype": "http://www.w3.org/2001/XMLSchema#integer", "type": "literal", "value": "1989" },
              "platforms": { "type": "literal", "value": "Game Boy" }
            },
            {
              "gameLabel": { "xml:lang": "en", "type": "literal", "value": "Herc's Adventures" },
              "article": { "type": "uri", "value": "https://en.wikipedia.org/wiki/Herc%27s_Adventures" },
              "year": { "datatype": "http://www.w3.org/2001/XMLSchema#integer", "type": "literal", "value": "1997" },
              "platforms": { "type": "literal", "value": "" }
            }
          ] }
        }
    """.trimIndent()

    @Test
    fun parsesEntriesOldestFirst() {
        val entries = service.parse(response)
        assertEquals(listOf(1989, 1992, 1997), entries.map { it.year })
        assertEquals(listOf("Super Mario Land", "Ecco the Dolphin", "Herc's Adventures"), entries.map { it.title })
    }

    @Test
    fun splitsPlatformsAndLinksToWikipedia() {
        val mario = service.parse(response).single { it.title == "Super Mario Land" }
        assertEquals(listOf("Game Boy"), mario.platforms)
        assertEquals("https://en.wikipedia.org/wiki/Super_Mario_Land", mario.link)

        val ecco = service.parse(response).single { it.title == "Ecco the Dolphin" }
        assertEquals(listOf("macOS", "Sega Genesis/Mega Drive", "Microsoft Windows"), ecco.platforms)
    }

    /** GROUP_CONCAT emits "" for a game with no platform statements — that must not become [""]. */
    @Test
    fun emptyPlatformListStaysEmpty() {
        val herc = service.parse(response).single { it.title == "Herc's Adventures" }
        assertTrue(herc.platforms.isEmpty())
        assertEquals("Herc's Adventures (1997)", herc.detail)
    }

    @Test
    fun detailIncludesYearAndPlatforms() {
        val mario = service.parse(response).single { it.title == "Super Mario Land" }
        assertEquals("Super Mario Land (1989) — Game Boy", mario.detail)
    }

    @Test
    fun rowsMissingTitleOrYearAreSkippedNotFatal() {
        val partial = """
            { "results": { "bindings": [
              { "gameLabel": { "value": "No Year" }, "article": { "value": "https://example.org" } },
              { "year": { "value": "1990" }, "article": { "value": "https://example.org" } },
              { "gameLabel": { "value": "Good" }, "year": { "value": "1990" }, "article": { "value": "https://example.org" } }
            ] } }
        """.trimIndent()
        assertEquals(listOf("Good"), service.parse(partial).map { it.title })
    }

    @Test
    fun emptyResultSetParsesToEmptyList() {
        assertEquals(emptyList<GamingHistoryEntry>(), service.parse("""{ "results": { "bindings": [] } }"""))
    }

    @Test
    fun jsonWithoutBindingsFails() {
        // A well-formed JSON body that isn't a SPARQL result set (an endpoint error payload, say) must
        // raise rather than quietly read as "no games today".
        assertFailsWith<IllegalStateException> { service.parse("""{ "error": "nope" }""") }
    }
}
