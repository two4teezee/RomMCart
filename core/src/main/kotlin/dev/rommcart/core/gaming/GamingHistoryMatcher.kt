package dev.rommcart.core.gaming

import dev.rommcart.core.model.Game
import dev.rommcart.core.util.TextUtils

/**
 * Pairs "this day in gaming" entries with games in the synced library, so the widget can offer to jump
 * straight to a game you own.
 *
 * Matching is **exact on the normalized title** — [TextUtils.normalizeSearch] on both sides, which is the
 * same form [Game.searchTitle] is built from, so "Ecco the Dolphin" matches regardless of case, accents or
 * punctuation. It is deliberately not fuzzy: this drives a click that navigates somewhere, and landing on
 * the wrong game is worse than showing no match. The cost is that genuine variants ("Mega Man 2" vs
 * "Rockman 2") don't match.
 *
 * One entry can match several games — the same title synced for more than one platform — so callers get a
 * list per entry.
 */
object GamingHistoryMatcher {

    /**
     * Library games matching each of [entries], keyed by entry. Entries with no match are absent from the
     * map, so `map[entry].orEmpty()` reads naturally at the call site. Each entry's matches are ordered by
     * platform slug so the list doesn't reshuffle between recompositions.
     */
    fun match(entries: List<GamingHistoryEntry>, games: List<Game>): Map<GamingHistoryEntry, List<Game>> {
        if (entries.isEmpty() || games.isEmpty()) return emptyMap()
        // searchTitle is precomputed at sync time; fall back to normalizing the title for any row that
        // predates it or was written without one.
        val byTitle = games.groupBy { it.searchTitle.ifBlank { TextUtils.normalizeSearch(it.title) } }
        return entries.associateWith { entry ->
            byTitle[TextUtils.normalizeSearch(entry.title)].orEmpty().sortedBy { it.platformSlug }
        }.filterValues { it.isNotEmpty() }
    }
}
