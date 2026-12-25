package com.rajatsolankii.vortex.features.taste

import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * AniList lookups behind the Anime tab in Pick your taste, Home's For You anime row,
 * and taste-driven recommendations in Pick (Mood Discovery).
 *
 * Uses a single batched aliased GraphQL query for recommendations across up to 8 picks
 * to minimize data usage and latency.
 */
object TasteAnime {
    private val cacheLock = Mutex()
    private val recommendationCache = mutableMapOf<String, List<JsonObject>>()

    suspend fun starterCandidates(): List<TasteCandidate> {
        val adultLine = if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()) "isAdult: false," else ""
        val gql = """
            query {
              Page(page: 1, perPage: 30) {
                media(
                  type: ANIME,
                  $adultLine
                  sort: [POPULARITY_DESC],
                  averageScore_greater: 65,
                  status_in: [FINISHED, RELEASING]
                ) {
                  $MEDIA_FIELDS
                }
              }
            }
        """.trimIndent()
        val root = VortexAnimeBackend.postAniList(gql, buildJsonObject {}) ?: return emptyList()
        return root.pageMedia().toCandidates()
    }

    suspend fun search(query: String): List<TasteCandidate> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val adultLine = if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()) "isAdult: false," else ""
        val gql = """
            query (${'$'}search: String) {
              Page(page: 1, perPage: 25) {
                media(
                  type: ANIME,
                  $adultLine
                  search: ${'$'}search,
                  sort: [SEARCH_MATCH]
                ) {
                  $MEDIA_FIELDS
                }
              }
            }
        """.trimIndent()
        val root = VortexAnimeBackend.postAniList(gql, buildJsonObject { put("search", trimmed) })
            ?: return emptyList()
        return root.pageMedia().toCandidates()
    }

    suspend fun similarTo(picks: List<TastePick>): List<TasteCandidate> =
        recommendedRaw(picks).toCandidates()

    /**
     * Ranked AniList media objects tailored to [picks] (filtered to `type == "anime"`).
     * Batches recommendation lookups into 1 GraphQL call and pads with top picked genres if sparse.
     */
    suspend fun recommendedRaw(picks: List<TastePick>): List<JsonObject> {
        val animePicks = picks.filter { it.type == "anime" }
        if (animePicks.isEmpty()) return emptyList()
        val recentPicks = animePicks.takeLast(8)
        val cacheKey = recentPicks.joinToString(",") { it.tmdbId.toString() } +
            "|" + animePicks.flatMap { it.genres }.distinct().sorted().joinToString(",")
        cacheLock.withLock { recommendationCache[cacheKey] }?.let { return it }

        val pickedIds = animePicks.map { it.tmdbId }.toSet()
        val recommendationLists = fetchBatchedRecommendations(recentPicks.map { it.tmdbId })

        val topGenres = topGenresFromPicks(animePicks, limit = 2)
        val scoredFromRecs = scoreAnimeRecommendations(
            recommendationLists = recommendationLists,
            pickedIds = pickedIds,
            preferredGenres = topGenres.toSet(),
        )

        val combined = if (scoredFromRecs.size < 25) {
            val padding = fetchByGenres(topGenres, excludedIds = pickedIds)
            val existingIds = scoredFromRecs.mapNotNull { it.intField("id") }.toSet()
            scoredFromRecs + padding.filter { it.intField("id") !in existingIds && it.intField("id") !in pickedIds }
        } else {
            scoredFromRecs
        }

        if (combined.isNotEmpty()) {
            cacheLock.withLock {
                if (recommendationCache.size > 16) recommendationCache.clear()
                recommendationCache[cacheKey] = combined
            }
        }
        return combined
    }

    suspend fun invalidateCache() {
        cacheLock.withLock { recommendationCache.clear() }
    }

    internal fun topGenresFromPicks(picks: List<TastePick>, limit: Int = 2): List<String> =
        picks.flatMap { it.genres }
            .map(String::trim)
            .filter(String::isNotEmpty)
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }

    internal fun scoreAnimeRecommendations(
        recommendationLists: List<List<JsonObject>>,
        pickedIds: Set<Int>,
        preferredGenres: Set<String> = emptySet(),
    ): List<JsonObject> {
        val scores = LinkedHashMap<Int, Double>()
        val itemsById = HashMap<Int, JsonObject>()
        recommendationLists.forEach { list ->
            list.forEachIndexed { index, media ->
                val id = media.intField("id")?.takeIf { it > 0 } ?: return@forEachIndexed
                if (id in pickedIds) return@forEachIndexed
                val status = media.strField("status")
                if (status.equals("NOT_YET_RELEASED", true) || status.equals("CANCELLED", true)) {
                    return@forEachIndexed
                }
                itemsById.putIfAbsent(id, media)
                val rankBoost = (1.0 - (index / 20.0)).coerceAtLeast(0.1)
                val genres = media.stringList("genres")
                val genreBonus = if (preferredGenres.isNotEmpty()) {
                    genres.count { it in preferredGenres } * 0.25
                } else {
                    0.0
                }
                scores[id] = (scores[id] ?: 0.0) + 1.0 + rankBoost + genreBonus
            }
        }
        return scores.entries
            .sortedWith(
                compareByDescending<Map.Entry<Int, Double>> { it.value }
                    .thenByDescending { itemsById[it.key]?.intField("averageScore") ?: 0 },
            )
            .mapNotNull { itemsById[it.key] }
    }

    private suspend fun fetchBatchedRecommendations(ids: List<Int>): List<List<JsonObject>> {
        if (ids.isEmpty()) return emptyList()
        val body = ids.mapIndexed { idx, id ->
            """
            m$idx: Media(id: $id, type: ANIME) {
              recommendations(sort: [RATING_DESC], perPage: 10) {
                nodes {
                  mediaRecommendation {
                    $MEDIA_FIELDS
                  }
                }
              }
            }
            """.trimIndent()
        }.joinToString("\n")
        val gql = "query {\n$body\n}"
        val data = VortexAnimeBackend.postAniList(gql, buildJsonObject {})
            ?.get("data") as? JsonObject
            ?: return emptyList()
        return ids.indices.map { idx ->
            (data["m$idx"] as? JsonObject)
                ?.get("recommendations")?.let { it as? JsonObject }
                ?.get("nodes")?.let { it as? JsonArray }
                .orEmpty()
                .mapNotNull { node ->
                    (node as? JsonObject)?.get("mediaRecommendation") as? JsonObject
                }
        }
    }

    private suspend fun fetchByGenres(genres: List<String>, excludedIds: Set<Int>): List<JsonObject> {
        val adultLine = if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()) "isAdult: false," else ""
        val gql = """
            query (${'$'}genreIn: [String], ${'$'}idNotIn: [Int]) {
              Page(page: 1, perPage: 25) {
                media(
                  type: ANIME,
                  $adultLine
                  sort: [POPULARITY_DESC],
                  averageScore_greater: 68,
                  genre_in: ${'$'}genreIn,
                  id_not_in: ${'$'}idNotIn,
                  status_in: [FINISHED, RELEASING]
                ) {
                  $MEDIA_FIELDS
                }
              }
            }
        """.trimIndent()
        val variables = buildJsonObject {
            if (genres.isNotEmpty()) {
                put("genreIn", buildJsonArray { genres.forEach { add(JsonPrimitive(it)) } })
            }
            if (excludedIds.isNotEmpty()) {
                put("idNotIn", buildJsonArray { excludedIds.take(40).forEach { add(JsonPrimitive(it)) } })
            }
        }
        return VortexAnimeBackend.postAniList(gql, variables)?.pageMedia().orEmpty()
    }

    private fun JsonObject.pageMedia(): List<JsonObject> =
        (this["data"] as? JsonObject)
            ?.get("Page")?.let { it as? JsonObject }
            ?.get("media")?.let { it as? JsonArray }
            .orEmpty()
            .mapNotNull { it as? JsonObject }

    private fun List<JsonObject>.toCandidates(): List<TasteCandidate> {
        val seen = mutableSetOf<Int>()
        return mapNotNull { item ->
            val id = item.intField("id")?.takeIf { it > 0 } ?: return@mapNotNull null
            if (!seen.add(id)) return@mapNotNull null
            val titleObj = item["title"] as? JsonObject
            val title = titleObj?.strField("english")
                ?: titleObj?.strField("romaji")
                ?: titleObj?.strField("userPreferred")
                ?: return@mapNotNull null
            val poster = (item["coverImage"] as? JsonObject)?.strField("large") ?: return@mapNotNull null
            TasteCandidate(
                tmdbId = id,
                type = "anime",
                name = title,
                poster = poster,
                genreIds = emptyList(),
                genres = item.stringList("genres"),
            )
        }
    }

    private const val MEDIA_FIELDS = """
        id
        title { english romaji userPreferred }
        description(asHtml: false)
        coverImage { large }
        bannerImage
        format
        episodes
        seasonYear
        averageScore
        status
        genres
        nextAiringEpisode { episode airingAt }
    """
}

private fun JsonObject.intField(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull
private fun JsonObject.strField(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.stringList(name: String): List<String> =
    (this[name] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
