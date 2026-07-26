package dev.rommcart.core.gaming

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import org.slf4j.LoggerFactory
import org.w3c.dom.Element
import java.time.LocalDate
import java.time.ZoneId
import javax.xml.parsers.DocumentBuilderFactory

/** One event from MobyGames' "This Day in Gaming" feed: a headline and a link to its page. */
data class GamingHistoryEntry(val title: String, val link: String, val summary: String)

/**
 * Fetches MobyGames' "This Day in Gaming" Atom feed
 * (https://www.mobygames.com/this-day-in-gaming/feed.atom) for the home-screen widget.
 *
 * Heads up: the feed sits behind a Cloudflare "managed challenge" that a non-browser HTTP client can't
 * solve, so this fetch commonly returns 403 and [fetch] throws — the widget degrades to a link out to the
 * page (which a real browser loads fine). Results are cached in memory for the calendar day so navigating
 * home repeatedly doesn't refetch.
 */
class ThisDayInGamingService {
    private val log = LoggerFactory.getLogger("dev.rommcart.core.gaming.ThisDayInGamingService")

    // The this-day page is date-scoped, so the cache is keyed by the local calendar day.
    private var cache: Pair<LocalDate, List<GamingHistoryEntry>>? = null

    private fun newClient() = HttpClient(OkHttp) {
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 20_000
            socketTimeoutMillis = 20_000
        }
        expectSuccess = false
    }

    /** Today's entries, from cache when already fetched this day. Throws if the feed can't be fetched/parsed. */
    suspend fun fetch(): List<GamingHistoryEntry> {
        val today = LocalDate.now(ZoneId.systemDefault())
        cache?.let { (day, entries) -> if (day == today) return entries }
        val entries = fetchFeed()
        cache = today to entries
        return entries
    }

    private suspend fun fetchFeed(): List<GamingHistoryEntry> = newClient().use { client ->
        val response = client.get(FEED_URL) {
            // Best-effort browser-like headers; won't defeat the JS challenge but harmless when it's absent.
            header(HttpHeaders.Accept, "application/atom+xml, application/xml;q=0.9, */*;q=0.8")
            header(HttpHeaders.UserAgent, BROWSER_UA)
        }
        if (!response.status.isSuccess()) error("MobyGames returned HTTP ${response.status.value}")
        parse(response.bodyAsText())
    }

    private fun parse(xml: String): List<GamingHistoryEntry> {
        val doc = secureDocumentBuilder().parse(xml.byteInputStream())
        val entries = doc.getElementsByTagName("entry")
        return (0 until entries.length).mapNotNull { i ->
            val entry = entries.item(i) as? Element ?: return@mapNotNull null
            val title = entry.firstText("title") ?: return@mapNotNull null
            GamingHistoryEntry(
                title = title,
                link = entry.linkHref() ?: THIS_DAY_URL,
                summary = (entry.firstText("summary") ?: entry.firstText("content")).orEmpty().stripHtml(),
            )
        }
    }

    private fun secureDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
        // Atom carries no DOCTYPE; forbidding one closes the XXE hole outright.
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        isExpandEntityReferences = false
    }.newDocumentBuilder()

    /** First direct child element [tag]'s trimmed text, or null. */
    private fun Element.firstText(tag: String): String? {
        val nodes = getElementsByTagName(tag)
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            // Only this entry's own child, not one nested in a related-game sub-element.
            if (el.parentNode === this) return el.textContent?.trim()?.takeIf { it.isNotEmpty() }
        }
        return null
    }

    /** The entry's alternate link href (falls back to the first link), or null if none. */
    private fun Element.linkHref(): String? {
        val links = getElementsByTagName("link")
        var first: String? = null
        for (i in 0 until links.length) {
            val el = links.item(i) as? Element ?: continue
            if (el.parentNode !== this) continue
            val href = el.getAttribute("href").takeIf { it.isNotBlank() } ?: continue
            if (first == null) first = href
            if (el.getAttribute("rel").let { it.isBlank() || it == "alternate" }) return href
        }
        return first
    }

    companion object {
        private const val FEED_URL = "https://www.mobygames.com/this-day-in-gaming/feed.atom"
        const val THIS_DAY_URL = "https://www.mobygames.com/this-day-in-gaming/"
        private const val BROWSER_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        /** Strips HTML tags and collapses whitespace, for showing feed summaries as plain text. */
        private fun String.stripHtml(): String =
            replace(Regex("<[^>]*>"), " ")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
                .replace(Regex("\\s+"), " ")
                .trim()
    }
}
