package dev.rommcart.core.util

import java.text.Normalizer

object TextUtils {
    private val articleRegex = Regex("^(the|a|an)\\s+", RegexOption.IGNORE_CASE)
    private val diacritics = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val nonAlnum = Regex("[^a-z0-9 ]")

    /** Lowercased, accent-stripped, punctuation-free form for LIKE search. */
    fun normalizeSearch(title: String): String {
        val decomposed = Normalizer.normalize(title, Normalizer.Form.NFD)
        return diacritics.replace(decomposed, "")
            .lowercase()
            .let { nonAlnum.replace(it, " ") }
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** Sort key that ignores leading articles and case. */
    fun sortTitle(title: String): String =
        articleRegex.replace(title.trim(), "").lowercase()

    /** Extracts a 4-digit year from an ISO date or year string. */
    fun extractYear(date: String?): Int? {
        if (date.isNullOrBlank()) return null
        val m = Regex("(\\d{4})").find(date) ?: return null
        return m.groupValues[1].toIntOrNull()?.takeIf { it in 1950..2100 }
    }
}
