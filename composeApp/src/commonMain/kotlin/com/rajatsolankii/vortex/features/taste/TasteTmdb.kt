package com.rajatsolankii.vortex.features.taste

import com.rajatsolankii.vortex.features.vortex.CinemetaApi
import com.rajatsolankii.vortex.features.vortex.TmdbGenres
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A title offered in the taste picker. */
data class TasteCandidate(
    val tmdbId: Int,
    val type: String,
    val name: String,
    val poster: String?,
    val genreIds: List<Int>,
    val genres: List<String> = emptyList(),
    val imdbId: String? = null,
) {
    fun stableKey(): String = imdbId?.takeIf(String::isNotBlank) ?: tmdbId.toString()
    fun toPick(): TastePick = TastePick(tmdbId, type, name, poster, genreIds, genres, imdbId)
}

/**
 * Movie & series lookups behind the taste picker, Home's For You rows, and Pick suggestions.
 * Backed by [CinemetaApi] (`https://v3-cinemeta.strem.io`).
 */
object TasteTmdb {
    private val cacheLock = Mutex()
    private val recommendationCache = mutableMapOf<String, List<JsonObject>>()

    /** Well-known titles to pick from: Cinemeta popular and featured catalogs. */
    suspend fun starterCandidates(type: String): List<TasteCandidate> = coroutineScope {
        val cinemetaType = CinemetaApi.normalizeType(type)
        val pages = listOf(
            async { CinemetaApi.catalog(cinemetaType, "top", skip = 0) },
            async { CinemetaApi.catalog(cinemetaType, "imdbRating", skip = 0) },
        ).awaitAll()
        pages.flatten().toCandidates(cinemetaType)
    }

    suspend fun search(type: String, query: String): List<TasteCandidate> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val cinemetaType = CinemetaApi.normalizeType(type)
        return CinemetaApi.catalog(cinemetaType, "top", search = trimmed, skip = 0)
            .toCandidates(cinemetaType)
    }

    /** Titles similar to [picks] of [type], best matches first, picks themselves left out. */
    suspend fun similarTo(type: String, picks: List<TastePick>): List<TasteCandidate> =
        recommendedCinemeta(type, picks).toCandidates(CinemetaApi.normalizeType(type))

    suspend fun recommendedRaw(type: String, picks: List<TastePick>): List<JsonObject> =
        recommendedCinemeta(type, picks)

    /**
     * Ranked Cinemeta catalog objects tailored to [picks] of [type].
     * Scores titles by overlap with the viewer's most frequent picked genres (supporting
     * both new Cinemeta genre strings and legacy TMDB `genreIds`), IMDb rating, and rank.
     */
    suspend fun recommendedCinemeta(type: String, picks: List<TastePick>): List<JsonObject> {
        val cinemetaType = CinemetaApi.normalizeType(type)
        val typePicks = picks.filter { it.type == cinemetaType }
        val genreWeights = genreWeightsFromPicks(cinemetaType, typePicks)
        val topGenres = genreWeights.entries.sortedByDescending { it.value }.take(2).map { it.key }
        val cacheKey = cinemetaType + ":" +
            typePicks.joinToString(",") { it.stableKey() } +
            "|" + topGenres.joinToString(",")
        cacheLock.withLock { recommendationCache[cacheKey] }?.let { return it }

        val pools = coroutineScope {
            if (topGenres.isNotEmpty()) {
                topGenres.flatMap { genre ->
                    listOf(
                        async { CinemetaApi.catalog(cinemetaType, "top", genre = genre, skip = 0) },
                        async { CinemetaApi.catalog(cinemetaType, "imdbRating", genre = genre, skip = 0) },
                    )
                }.awaitAll()
            } else {
                listOf(
                    async { CinemetaApi.catalog(cinemetaType, "top", skip = 0) },
                    async { CinemetaApi.catalog(cinemetaType, "imdbRating", skip = 0) },
                ).awaitAll()
            }
        }

        val pickedImdbIds = typePicks.mapNotNull { it.imdbId?.lowercase() }.toSet()
        val pickedTmdbIds = typePicks.mapNotNull { it.tmdbId.takeIf { id -> id > 0 } }.toSet()
        val ranked = scoreCinemetaRecommendations(
            pools = pools,
            genreWeights = genreWeights,
            pickedImdbIds = pickedImdbIds,
            pickedTmdbIds = pickedTmdbIds,
        )
        if (ranked.isNotEmpty()) {
            cacheLock.withLock {
                if (recommendationCache.size > 16) recommendationCache.clear()
                recommendationCache[cacheKey] = ranked
            }
        }
        return ranked
    }

    internal fun genreWeightsFromPicks(type: String, picks: List<TastePick>): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        val tmdbMap = TmdbGenres.forType(type)
        picks.forEach { pick ->
            val rawGenres = if (pick.genres.isNotEmpty()) {
                pick.genres
            } else {
                pick.genreIds.mapNotNull { tmdbMap[it] }
            }
            rawGenres.mapNotNull { CinemetaApi.normalizeGenre(it, type) }
                .distinct()
                .forEach { genre ->
                    counts[genre] = (counts[genre] ?: 0) + 1
                }
        }
        return counts
    }

    internal fun scoreCinemetaRecommendations(
        pools: List<List<JsonObject>>,
        genreWeights: Map<String, Int>,
        pickedImdbIds: Set<String> = emptySet(),
        pickedTmdbIds: Set<Int> = emptySet(),
    ): List<JsonObject> {
        val scores = LinkedHashMap<String, Double>()
        val itemsById = HashMap<String, JsonObject>()
        val maxWeight = (genreWeights.values.maxOrNull() ?: 1).coerceAtLeast(1)

        pools.forEach { list ->
            list.forEachIndexed { index, item ->
                val imdbId = CinemetaApi.itemImdbId(item)?.lowercase() ?: return@forEachIndexed
                val moviedbId = CinemetaApi.itemMoviedbId(item)
                if (imdbId in pickedImdbIds) return@forEachIndexed
                if (moviedbId != null && moviedbId in pickedTmdbIds) return@forEachIndexed
                if (CinemetaApi.isLikelyJapaneseAnime(item)) return@forEachIndexed

                itemsById.putIfAbsent(imdbId, item)
                val genreScore = CinemetaApi.itemGenres(item).sumOf { genre ->
                    val weight = genreWeights.entries.firstOrNull { it.key.equals(genre, ignoreCase = true) }?.value ?: 0
                    weight.toDouble() / maxWeight.toDouble()
                }
                val ratingBoost = ((CinemetaApi.itemRatingDouble(item) ?: 6.0) - 5.0).coerceAtLeast(0.0) * 0.25
                val rankBoost = (1.0 - (index / 60.0)).coerceAtLeast(0.1) * 0.6
                val existing = scores[imdbId]
                val candidateScore = genreScore + ratingBoost + rankBoost
                if (existing == null) {
                    scores[imdbId] = candidateScore
                } else {
                    scores[imdbId] = maxOf(existing, candidateScore) + 0.2
                }
            }
        }

        return scores.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Double>> { it.value }
                    .thenByDescending { itemsById[it.key]?.let(CinemetaApi::itemRatingDouble) ?: 0.0 },
            )
            .mapNotNull { itemsById[it.key] }
    }

    private fun List<JsonObject>.toCandidates(type: String): List<TasteCandidate> {
        val seen = mutableSetOf<String>()
        return mapNotNull { item ->
            val imdbId = CinemetaApi.itemImdbId(item) ?: return@mapNotNull null
            if (!seen.add(imdbId.lowercase())) return@mapNotNull null
            if (CinemetaApi.isLikelyJapaneseAnime(item)) return@mapNotNull null
            val numericId = CinemetaApi.tasteNumericId(item) ?: return@mapNotNull null
            val poster = item.stringField("poster") ?: return@mapNotNull null
            val name = item.stringField("name") ?: return@mapNotNull null
            TasteCandidate(
                tmdbId = numericId,
                type = type,
                name = name,
                poster = poster,
                genreIds = emptyList(),
                genres = CinemetaApi.itemGenres(item),
                imdbId = imdbId,
            )
        }
    }
}

private fun JsonObject.stringField(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
