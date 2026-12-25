package com.rajatsolankii.vortex.features.taste

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.features.vortex.VortexApi
import com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** A title offered in the taste picker. */
data class TasteCandidate(
    val tmdbId: Int,
    val type: String,
    val name: String,
    val poster: String?,
    val genreIds: List<Int>,
    val genres: List<String> = emptyList(),
) {
    fun toPick(): TastePick = TastePick(tmdbId, type, name, poster, genreIds, genres)
}

/** TMDB lookups behind the taste picker and the For You rows. */
object TasteTmdb {
    private val log = Logger.withTag("TasteTmdb")
    private val cacheLock = Mutex()
    private val recommendationCache = mutableMapOf<String, List<JsonObject>>()

    private fun tmdbType(type: String) = if (type == "series") "tv" else "movie"

    /** Well-known titles to pick from: this week's trending, then all-time popular. */
    suspend fun starterCandidates(type: String): List<TasteCandidate> = coroutineScope {
        val kind = tmdbType(type)
        val pages = listOf(
            async { results("trending/$kind/week", mapOf("page" to "1")) },
            async { results("$kind/popular", mapOf("page" to "1")) },
            async { results("$kind/top_rated", mapOf("page" to "1")) },
        ).awaitAll()
        pages.flatten().toCandidates(type)
    }

    suspend fun search(type: String, query: String): List<TasteCandidate> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return results("search/${tmdbType(type)}", mapOf("query" to trimmed, "include_adult" to "false"))
            .toCandidates(type)
    }

    /** Titles similar to [picks] of [type], best matches first, picks themselves left out. */
    suspend fun similarTo(type: String, picks: List<TastePick>): List<TasteCandidate> =
        recommendedRaw(type, picks).toCandidates(type)

    /**
     * Raw TMDB results for a For You row: recommendations for every pick, scored by how many
     * picks recommend a title and how high, padded with popular titles in the viewer's top genres.
     */
    suspend fun recommendedRaw(type: String, picks: List<TastePick>): List<JsonObject> {
        val typePicks = picks.filter { it.type == type }
        val cacheKey = type + ":" + typePicks.joinToString(",") { it.tmdbId.toString() }
        cacheLock.withLock { recommendationCache[cacheKey] }?.let { return it }

        val kind = tmdbType(type)
        val pickedIds = typePicks.map { it.tmdbId }.toSet()
        val scores = LinkedHashMap<Int, Double>()
        val itemsById = HashMap<Int, JsonObject>()

        val perPick = coroutineScope {
            typePicks.takeLast(12).map { pick ->
                async { results("$kind/${pick.tmdbId}/recommendations", mapOf("page" to "1")) }
            }.awaitAll()
        }
        perPick.forEach { list ->
            list.forEachIndexed { index, item ->
                val id = item.intField("id") ?: return@forEachIndexed
                if (id in pickedIds || VortexBuiltinAddon.isTmdbJapaneseAnime(item)) return@forEachIndexed
                itemsById.putIfAbsent(id, item)
                val rank = 1.0 - (index / 40.0)
                scores[id] = (scores[id] ?: 0.0) + 1.0 + rank
            }
        }

        val topGenres = typePicks.flatMap { it.genreIds }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(2).map { it.key }
        val padding = if (itemsById.size < 30) {
            val query = buildMap {
                put("sort_by", "popularity.desc")
                put("vote_count.gte", "200")
                put("page", "1")
                if (topGenres.isNotEmpty()) put("with_genres", topGenres.joinToString("|"))
            }
            results("discover/$kind", query)
        } else {
            emptyList()
        }
        padding.forEach { item ->
            val id = item.intField("id") ?: return@forEach
            if (id in pickedIds || VortexBuiltinAddon.isTmdbJapaneseAnime(item)) return@forEach
            itemsById.putIfAbsent(id, item)
            scores.putIfAbsent(id, 0.5)
        }

        val ranked = scores.entries
            .sortedWith(
                compareByDescending<Map.Entry<Int, Double>> { it.value }
                    .thenByDescending { itemsById[it.key]?.doubleField("popularity") ?: 0.0 },
            )
            .mapNotNull { itemsById[it.key] }
        if (ranked.isNotEmpty()) {
            cacheLock.withLock {
                if (recommendationCache.size > 16) recommendationCache.clear()
                recommendationCache[cacheKey] = ranked
            }
        }
        return ranked
    }

    private suspend fun results(path: String, query: Map<String, String>): List<JsonObject> =
        runCatching { VortexApi.tmdb(path, query + ("include_adult" to "false")) }
            .onFailure { log.w { "TMDB $path failed: ${it.message}" } }
            .getOrNull()
            ?.get("results")
            ?.let { it as? JsonArray }
            ?.mapNotNull { it as? JsonObject }
            .orEmpty()

    private fun List<JsonObject>.toCandidates(type: String): List<TasteCandidate> {
        val seen = mutableSetOf<Int>()
        return mapNotNull { item ->
            val id = item.intField("id") ?: return@mapNotNull null
            if (!seen.add(id)) return@mapNotNull null
            if (VortexBuiltinAddon.isTmdbJapaneseAnime(item)) return@mapNotNull null
            val poster = VortexApi.image(item.stringField("poster_path"), "w342") ?: return@mapNotNull null
            TasteCandidate(
                tmdbId = id,
                type = type,
                name = item.stringField("title") ?: item.stringField("name") ?: return@mapNotNull null,
                poster = poster,
                genreIds = (item["genre_ids"] as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.intOrNull },
            )
        }
    }
}

private fun JsonObject.intField(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull
private fun JsonObject.doubleField(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull
private fun JsonObject.stringField(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
