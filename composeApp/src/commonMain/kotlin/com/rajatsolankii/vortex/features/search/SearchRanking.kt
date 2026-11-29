package com.rajatsolankii.vortex.features.search

import com.rajatsolankii.vortex.features.home.HomeCatalogSection
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.home.stableKey
import kotlin.math.ln

/**
 * Client-side relevance ranking for search results.
 *
 * Addons return results in their own order (often by popularity only), so a query like
 * "dune 2021" or "spider man" can bury the exact title. This re-ranks items by how well the
 * title matches the query, removes duplicates returned by several sources and puts the
 * sections holding the best matches first.
 */
internal object SearchRanking {
    private val yearPattern = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val separatorPattern = Regex("""[^\p{L}\p{N}]+""")
    private val stopWords = setOf("the", "a", "an", "of", "and")

    private val diacritics: Map<Char, Char> = buildMap {
        "àáâãäåāăą".forEach { put(it, 'a') }
        "çćĉċč".forEach { put(it, 'c') }
        "ďđ".forEach { put(it, 'd') }
        "èéêëēĕėęě".forEach { put(it, 'e') }
        "ĝğġģ".forEach { put(it, 'g') }
        "ìíîïĩīĭįı".forEach { put(it, 'i') }
        "ñńņňŉ".forEach { put(it, 'n') }
        "òóôõöøōŏő".forEach { put(it, 'o') }
        "ŕŗř".forEach { put(it, 'r') }
        "śŝşšș".forEach { put(it, 's') }
        "ţťŧț".forEach { put(it, 't') }
        "ùúûüũūŭůűų".forEach { put(it, 'u') }
        "ýÿŷ".forEach { put(it, 'y') }
        "źżž".forEach { put(it, 'z') }
    }

    /** Collapses repeated whitespace so "spider   man" and "spider man" share a request. */
    fun normalizeQuery(query: String): String = query.trim().replace(Regex("\\s+"), " ")

    internal fun normalize(text: String): String {
        val lower = text.lowercase().replace("&", " and ")
        val folded = buildString(lower.length) {
            lower.forEach { ch -> append(diacritics[ch] ?: ch) }
        }
        return folded.replace(separatorPattern, " ").trim()
    }

    internal data class ParsedQuery(
        val text: String,
        val tokens: List<String>,
        val year: Int?,
    )

    internal fun parse(query: String): ParsedQuery {
        val normalized = normalize(query)
        val year = yearPattern.findAll(normalized).lastOrNull()?.value?.toIntOrNull()
        // Keep the year as part of the title text when the whole query is a year ("1917", "2012").
        val withoutYear = if (year != null) {
            normalized.replace(yearPattern, " ").replace(Regex("\\s+"), " ").trim().ifBlank { normalized }
        } else {
            normalized
        }
        val effectiveYear = if (withoutYear == normalized) null else year
        return ParsedQuery(
            text = withoutYear,
            tokens = withoutYear.split(' ').filter { it.isNotBlank() },
            year = effectiveYear,
        )
    }

    internal fun score(item: MetaPreview, query: ParsedQuery): Double {
        if (query.text.isBlank()) return 0.0
        val title = normalize(item.name)
        if (title.isBlank()) return 0.0
        val compactTitle = title.replace(" ", "")
        val compactQuery = query.text.replace(" ", "")

        var score = when {
            title == query.text || compactTitle == compactQuery -> 1000.0
            title.startsWith(query.text) || compactTitle.startsWith(compactQuery) -> 800.0
            " $title ".contains(" ${query.text} ") -> 650.0
            title.contains(query.text) || compactTitle.contains(compactQuery) -> 500.0
            else -> tokenScore(title, query)
        }

        // Prefer titles that are close in length to the query (e.g. "Dune" over "Dune: Part Two").
        if (score >= 500.0) {
            val extra = (title.length - query.text.length).coerceAtLeast(0)
            score -= (extra.coerceAtMost(40)) * 2.0
        }

        val itemYear = item.releaseYear()
        if (query.year != null && itemYear != null) {
            score += when (kotlin.math.abs(itemYear - query.year)) {
                0 -> 200.0
                1 -> 60.0
                else -> -80.0
            }
        }

        // Small popularity tie-breaker so equally good matches keep a sensible order.
        val popularity = item.popularity ?: item.voteCount?.toDouble()
        if (popularity != null && popularity > 0) {
            score += ln(1.0 + popularity).coerceAtMost(12.0)
        }
        return score
    }

    private fun tokenScore(title: String, query: ParsedQuery): Double {
        val titleTokens = title.split(' ').filter { it.isNotBlank() }
        if (titleTokens.isEmpty()) return 0.0
        val significant = query.tokens.filter { it !in stopWords }.ifEmpty { query.tokens }
        if (significant.isEmpty()) return 0.0
        var matched = 0.0
        significant.forEach { token ->
            matched += when {
                titleTokens.any { it == token } -> 1.0
                titleTokens.any { it.startsWith(token) } -> 0.75
                token.length >= 4 && titleTokens.any { it.length >= 4 && isOneEditAway(it, token) } -> 0.6
                else -> 0.0
            }
        }
        val ratio = matched / significant.size
        return if (ratio >= 0.999) 420.0 else ratio * 380.0
    }

    /** Tolerates a single typo ("intersteller" → "interstellar"). */
    private fun isOneEditAway(a: String, b: String): Boolean {
        if (a == b) return true
        val lengthDiff = a.length - b.length
        if (lengthDiff !in -1..1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
                continue
            }
            if (++edits > 1) return false
            when {
                a.length > b.length -> i++
                a.length < b.length -> j++
                else -> {
                    i++
                    j++
                }
            }
        }
        edits += (a.length - i) + (b.length - j)
        return edits <= 1
    }

    /**
     * 0..1 spelling similarity ignoring spaces, punctuation and accents, tolerant of typos:
     * "blockclover" vs "Black Clover" = 0.91.
     */
    fun similarity(rawQuery: String, title: String): Double {
        val q = normalize(rawQuery).replace(" ", "")
        val t = normalize(title).replace(" ", "")
        if (q.isEmpty() || t.isEmpty()) return 0.0
        if (t == q) return 1.0
        if (t.startsWith(q)) return 0.96
        if (t.contains(q)) return 0.9
        val full = 1.0 - levenshtein(q, t).toDouble() / maxOf(q.length, t.length)
        val prefix = if (t.length > q.length) 1.0 - levenshtein(q, t.take(q.length)).toDouble() / q.length else 0.0
        return maxOf(full, prefix * 0.94)
    }

    /**
     * Word pieces to search when the catalog can't match the query itself (typos, missing
     * spaces): "blockclover" -> "blockcl", "kclover", "blockc", "clover", ...
     */
    fun fragmentQueries(rawQuery: String): List<String> {
        val pieces = LinkedHashSet<String>()
        normalize(rawQuery).split(' ').filter { it.length >= 4 }.forEach(pieces::add)
        val compact = normalize(rawQuery).replace(" ", "")
        // Pieces of 3+ letters so short typos split too ("onepie" -> "one" + "pie").
        for (i in 3..(compact.length - 3)) {
            pieces += compact.substring(0, i)
            pieces += compact.substring(i)
        }
        pieces -= compact
        pieces -= normalize(rawQuery)
        return pieces.sortedByDescending { it.length }.take(8)
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    /** Ranks the items of each section and removes items already shown by an earlier section. */
    fun rankSections(sections: List<HomeCatalogSection>, rawQuery: String): List<HomeCatalogSection> {
        val query = parse(rawQuery)
        if (query.text.isBlank()) return sections

        val ranked = sections.mapIndexed { index, section ->
            val scored = section.items
                .mapIndexed { position, item -> Triple(item, score(item, query), position) }
                .sortedWith(compareByDescending<Triple<MetaPreview, Double, Int>> { it.second }.thenBy { it.third })
            RankedSection(
                index = index,
                section = section,
                items = scored,
                bestScore = scored.firstOrNull()?.second ?: 0.0,
            )
        }.sortedWith(
            // Bucket scores so tiny popularity differences don't reshuffle sections.
            compareByDescending<RankedSection> { (it.bestScore / 100.0).toInt() }.thenBy { it.index },
        )

        val seen = HashSet<String>()
        return ranked.mapNotNull { rankedSection ->
            val unique = rankedSection.items
                .map { it.first }
                .filter { item -> seen.add(item.stableKey()) }
            if (unique.isEmpty()) null else rankedSection.section.copy(items = unique)
        }
    }

    private data class RankedSection(
        val index: Int,
        val section: HomeCatalogSection,
        val items: List<Triple<MetaPreview, Double, Int>>,
        val bestScore: Double,
    )
}

internal fun MetaPreview.releaseYear(): Int? {
    val source = rawReleaseDate?.takeIf { it.isNotBlank() } ?: releaseInfo
    return source?.let { Regex("""(19|20)\d{2}""").find(it)?.value?.toIntOrNull() }
}
