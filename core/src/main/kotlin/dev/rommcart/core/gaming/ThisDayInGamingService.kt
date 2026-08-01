package dev.rommcart.core.gaming

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.ZoneId

/**
 * One game released on today's calendar day: its [title], the [year] it came out, the [platforms] it
 * shipped on (may be empty), and [link] to its English Wikipedia article.
 */
data class GamingHistoryEntry(
    val title: String,
    val year: Int,
    val platforms: List<String>,
    val link: String,
) {
    /** "Super Mario Land (1989) — Game Boy", for tooltips where the row itself is truncated. */
    val detail: String
        get() = buildString {
            append(title).append(" (").append(year).append(')')
            if (platforms.isNotEmpty()) append(" — ").append(platforms.joinToString(", "))
        }
}

/**
 * Supplies the home-screen "Today in Gaming History" widget with games released on today's calendar day.
 *
 * **Why Wikidata:** the obvious sources for this — MobyGames' "This Day in Gaming" feed and GameFAQs'
 * equivalent page — both sit behind a Cloudflare managed challenge that a non-browser HTTP client cannot
 * solve, so both answer 403 to us no matter what headers we send. Wikidata's public SPARQL endpoint has no
 * such gate, needs no API key, and holds release dates for essentially every notable game, so we query it
 * instead and keep the human-browsable page only as the widget's click-through target.
 *
 * The query asks for games (`P31 = wd:Q7889`) whose release date (`P577`) falls on today's month/day.
 * Requiring an English Wikipedia article is the notability filter: without it the results are dominated by
 * recent Steam shovelware, and with it they're recognizable games. It is also the *cheap* filter — ranking
 * by sitelink count instead needs an `ORDER BY` over every match, which reliably blows the endpoint's 60s
 * timeout. Results come back unordered; we sort oldest-first here so the list reads as history.
 *
 * Results are cached in memory for the calendar day, so navigating home repeatedly issues one query at most.
 */
class ThisDayInGamingService {
    private val log = LoggerFactory.getLogger("dev.rommcart.core.gaming.ThisDayInGamingService")

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // The query is date-scoped, so the cache is keyed by the local calendar day.
    private var cache: Pair<LocalDate, List<GamingHistoryEntry>>? = null

    private fun newClient() = HttpClient(OkHttp) {
        install(HttpTimeout) {
            // Wikidata is a shared public endpoint and this query runs a few seconds on a good day,
            // so the read timeout is deliberately generous compared to our other calls.
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 45_000
            socketTimeoutMillis = 45_000
        }
        expectSuccess = false
    }

    /** Today's entries, from cache when already fetched this day. Throws if the query can't be run/parsed. */
    suspend fun fetch(): List<GamingHistoryEntry> {
        val today = LocalDate.now(ZoneId.systemDefault())
        cache?.let { (day, entries) -> if (day == today) return entries }
        val entries = queryWithRetry(today)
        cache = today to entries
        return entries
    }

    /**
     * Runs the query, retrying once. This is worth doing because of how the endpoint behaves on a *cold*
     * query: the first run for a given day can exceed our timeout (or 504), but Wikidata caches the result
     * server-side, so the immediate retry typically comes back in a couple of seconds. Only the second
     * failure propagates.
     */
    private suspend fun queryWithRetry(day: LocalDate): List<GamingHistoryEntry> {
        // Cancellation is rethrown untouched at every step: the widget's LaunchedEffect is cancelled when
        // the user navigates away mid-fetch, and retrying that would defeat it.
        val first = try {
            return query(day)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            e
        }
        log.debug("Gaming-history query failed, retrying once", first)
        delay(RETRY_DELAY_MS)
        return try {
            query(day)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (second: Exception) {
            second.addSuppressed(first)
            throw second
        }
    }

    private suspend fun query(day: LocalDate): List<GamingHistoryEntry> = newClient().use { client ->
        val response = client.get(SPARQL_URL) {
            parameter("query", sparqlFor(day))
            parameter("format", "json")
            header(HttpHeaders.Accept, "application/sparql-results+json")
            // Wikidata's user-agent policy asks for a descriptive agent naming the client and a contact.
            header(HttpHeaders.UserAgent, USER_AGENT)
        }
        if (!response.status.isSuccess()) {
            // 429 is the one worth naming: the endpoint throttles per IP, and the day-cache means a
            // retry tomorrow (or after the cooldown) will simply work.
            val hint = if (response.status.value == 429) " (rate-limited, try again shortly)" else ""
            error("Wikidata returned HTTP ${response.status.value}$hint")
        }
        parse(response.bodyAsText()).also { log.debug("Loaded {} gaming-history entries for {}", it.size, day) }
    }

    /**
     * Reads SPARQL JSON results into entries, oldest first. A row missing a title or year is skipped rather
     * than failing the whole fetch — a partial list still fills the widget.
     *
     * Internal rather than private so [ThisDayInGamingServiceTest] can pin the response shape without a
     * network call.
     */
    internal fun parse(body: String): List<GamingHistoryEntry> {
        val bindings = json.parseToJsonElement(body)
            .jsonObject["results"]?.jsonObject?.get("bindings")?.jsonArray
            ?: error("Malformed SPARQL response")
        return bindings.mapNotNull { row ->
            val obj = row as? JsonObject ?: return@mapNotNull null
            val title = obj.value("gameLabel")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val year = obj.value("year")?.toIntOrNull() ?: return@mapNotNull null
            GamingHistoryEntry(
                title = title,
                year = year,
                // GROUP_CONCAT hands back one comma-joined string; absent when the game lists no platform.
                platforms = obj.value("platforms").orEmpty()
                    .split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                link = obj.value("article").orEmpty().ifBlank { THIS_DAY_URL },
            )
        }.sortedBy { it.year }
    }

    /** The `value` of a SPARQL binding column, or null when the column is unbound in this row. */
    private fun JsonObject.value(column: String): String? =
        this[column]?.jsonObject?.get("value")?.jsonPrimitive?.content

    private fun sparqlFor(day: LocalDate): String = """
        SELECT ?gameLabel (MIN(?releaseYear) AS ?year) ?article
               (GROUP_CONCAT(DISTINCT ?platformLabel; separator=", ") AS ?platforms)
        WHERE {
          ?game wdt:P31 wd:Q7889 ; wdt:P577 ?date .
          FILTER(MONTH(?date) = ${day.monthValue} && DAY(?date) = ${day.dayOfMonth})
          ?article schema:about ?game ; schema:isPartOf <https://en.wikipedia.org/> .
          ?game rdfs:label ?gameLabel . FILTER(LANG(?gameLabel) = "en")
          BIND(YEAR(?date) AS ?releaseYear)
          OPTIONAL { ?game wdt:P400 ?platform . ?platform rdfs:label ?platformLabel . FILTER(LANG(?platformLabel) = "en") }
        }
        GROUP BY ?game ?gameLabel ?article
        LIMIT $RESULT_LIMIT
    """.trimIndent()

    companion object {
        private const val SPARQL_URL = "https://query.wikidata.org/sparql"

        /**
         * A safety cap, not a curation device: a calendar day holds roughly 55–105 games once the
         * Wikipedia-article filter is applied, and asking for all of them costs no more than asking for 30
         * (~2.5s, ~50 KB). Taking the whole day matters because the widget matches these against the synced
         * library — an arbitrary subset would hide games you actually own.
         */
        private const val RESULT_LIMIT = 150

        private const val USER_AGENT = "RomMCart/1.0 (https://github.com/two4teezee/RomMCart)"

        /** Breather between the two attempts; long enough for the endpoint to settle, short enough to not stall the widget. */
        private const val RETRY_DELAY_MS = 1_500L

        /**
         * Human-browsable "this day in gaming" page, opened when the card is clicked. It's Cloudflare-gated
         * to us but loads fine in a real browser, which is all this link needs to do.
         */
        const val THIS_DAY_URL = "https://gamefaqs.gamespot.com/games/thisdayingaming"
    }
}
