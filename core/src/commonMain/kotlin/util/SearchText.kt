package com.stationly.core.util

/**
 * Text as a search compares it: lower case, common accents plain,
 * apostrophes and full stops dropped, "&" read as "and", and anything else
 * that is not a letter or a digit a single space.
 *
 * So "st jamess park" finds St. James's Park, "earls" finds Earl's Court and
 * "elephant and castle" finds Elephant & Castle. The backend's station search
 * (`DataCacheService.searchText`) uses the same rule, so a name found there is
 * found again on the route map (2026-12-25).
 */
object SearchText {
    private val dropped = Regex("['\u2018\u2019`\u00b4.]")
    private val gaps = Regex("[^a-z0-9]+")
    private val plain = mapOf(
        'à' to 'a', 'á' to 'a', 'â' to 'a', 'ä' to 'a', 'ã' to 'a', 'å' to 'a',
        'è' to 'e', 'é' to 'e', 'ê' to 'e', 'ë' to 'e',
        'ì' to 'i', 'í' to 'i', 'î' to 'i', 'ï' to 'i',
        'ò' to 'o', 'ó' to 'o', 'ô' to 'o', 'ö' to 'o', 'õ' to 'o',
        'ù' to 'u', 'ú' to 'u', 'û' to 'u', 'ü' to 'u',
        'ç' to 'c', 'ñ' to 'n',
    )

    fun of(text: String): String {
        val lower = text.lowercase()
        val unaccented = buildString(lower.length) { lower.forEach { append(plain[it] ?: it) } }
        return unaccented
            .replace(dropped, "")
            .replace("&", " and ")
            .replace(gaps, " ")
            .trim()
    }

    /** Whether [name] holds [query], both read as [of]; a query of only punctuation holds nothing. */
    fun matches(name: String, query: String): Boolean {
        val q = of(query)
        return q.isNotEmpty() && of(name).contains(q)
    }
}
