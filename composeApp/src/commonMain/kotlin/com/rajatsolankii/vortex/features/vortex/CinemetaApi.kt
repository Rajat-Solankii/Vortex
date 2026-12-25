package com.rajatsolankii.vortex.features.vortex

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.features.addons.httpGetText
import com.rajatsolankii.vortex.features.home.MetaPreview
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.round
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Client for Stremio's Cinemeta v3 addon (`https://v3-cinemeta.strem.io`), used as the
 * primary catalog, search, metadata, Taste, Pick, and calendar source for movies and series.
 *
 * Anime remains backed by [VortexAnimeBackend] (AniList / Konoha / AniZip).
 * Every Cinemeta catalog and meta payload includes `moviedb_id`, so this client caches
 * `tt... <-> tmdbId` bidirectionally in memory to let [VortexServers] build stream URLs
 * without hitting `api.watchvortex.me`.
 */
object CinemetaApi {
    const val BASE_URL = "https://v3-cinemeta.strem.io"
    const val PAGE_SIZE = 50

    private const val REQUEST_TIMEOUT_MS = 10_000L
    private const val CATALOG_TTL_MS = 5 * 60_000L
    private const val META_TTL_MS = 30 * 60_000L
    private const val MAX_CATALOG_CACHE = 48
    private const val MAX_META_CACHE = 128
    private const val MAX_ID_CACHE = 4_000

    private val log = Logger.withTag("CinemetaApi")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val clock = TimeSource.Monotonic
    private val lock = Mutex()

    private data class CachedCatalog(val items: List<JsonObject>, val storedAt: TimeMark)
    private data class CachedMeta(val meta: JsonObject, val storedAt: TimeMark)

    private val catalogCache = LinkedHashMap<String, CachedCatalog>()
    private val metaCache = LinkedHashMap<String, CachedMeta>()
    private val imdbToTmdb = LinkedHashMap<String, Int>()
    private val tmdbToImdb = LinkedHashMap<String, String>()

    val MOVIE_GENRES: List<String> = listOf(
        "Action", "Adventure", "Animation", "Biography", "Comedy", "Crime",
        "Documentary", "Drama", "Family", "Fantasy", "History", "Horror",
        "Mystery", "Romance", "Sci-Fi", "Sport", "Thriller", "War", "Western",
    )

    val SERIES_GENRES: List<String> = listOf(
        "Action", "Adventure", "Animation", "Biography", "Comedy", "Crime",
        "Documentary", "Drama", "Family", "Fantasy", "Game-Show", "History",
        "Horror", "Mystery", "Reality-TV", "Romance", "Sci-Fi", "Sport",
        "Talk-Show", "Thriller", "War", "Western",
    )

    fun genresFor(type: String): List<String> =
        if (isSeriesType(type)) SERIES_GENRES else MOVIE_GENRES

    fun normalizeType(type: String): String =
        if (isSeriesType(type)) "series" else "movie"

    private fun isSeriesType(type: String): Boolean =
        type.equals("series", ignoreCase = true) ||
            type.equals("tv", ignoreCase = true) ||
            type.equals("show", ignoreCase = true) ||
            type.equals("tvshow", ignoreCase = true)

    /**
     * Maps TMDB / UI genre names to Cinemeta's genre vocabulary (for example
     * `"Science Fiction"` -> `"Sci-Fi"`, `"Action & Adventure"` -> `"Action"`).
     * Returns `null` when no supported Cinemeta genre matches.
     */
    fun normalizeGenre(genre: String?, type: String): String? {
        val raw = genre?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val allowed = genresFor(type)
        allowed.firstOrNull { it.equals(raw, ignoreCase = true) }?.let { return it }

        val mapped = when (raw.lowercase()) {
            "science fiction", "sci-fi & fantasy", "scifi", "sci fi" -> "Sci-Fi"
            "action & adventure" -> "Action"
            "war & politics" -> "War"
            "sports" -> "Sport"
            "kids" -> "Family"
            "reality" -> "Reality-TV"
            "talk" -> "Talk-Show"
            "game show" -> "Game-Show"
            "soap" -> "Drama"
            "music", "musical" -> "Drama"
            else -> null
        } ?: return null
        return allowed.firstOrNull { it.equals(mapped, ignoreCase = true) }
    }

    /** Builds a Cinemeta v3 catalog URL with optional `genre`, `search`, and `skip` extras. */
    fun catalogUrl(
        type: String,
        catalogId: String,
        genre: String? = null,
        search: String? = null,
        skip: Int = 0,
    ): String {
        val cinemetaType = normalizeType(type)
        val extras = buildList {
            genre?.trim()?.takeIf(String::isNotEmpty)?.let { add("genre=${it.encodeQueryValue()}") }
            search?.trim()?.takeIf(String::isNotEmpty)?.let { add("search=${it.encodeQueryValue()}") }
            if (skip > 0) add("skip=$skip")
        }
        return if (extras.isEmpty()) {
            "$BASE_URL/catalog/$cinemetaType/$catalogId.json"
        } else {
            "$BASE_URL/catalog/$cinemetaType/$catalogId/${extras.joinToString("&")}.json"
        }
    }

    fun metaUrl(type: String, imdbId: String): String {
        val cleanId = imdbId.trim().substringBefore(':')
        return "$BASE_URL/meta/${normalizeType(type)}/$cleanId.json"
    }

    suspend fun catalog(
        type: String,
        catalogId: String,
        genre: String? = null,
        search: String? = null,
        skip: Int = 0,
    ): List<JsonObject> =
        runCatching { catalogOrThrow(type = type, catalogId = catalogId, genre = genre, search = search, skip = skip) }
            .onFailure { log.w { "Cinemeta catalog failed ($type/$catalogId): ${it.message}" } }
            .getOrDefault(emptyList())

    suspend fun catalogOrThrow(
        type: String,
        catalogId: String,
        genre: String? = null,
        search: String? = null,
        skip: Int = 0,
    ): List<JsonObject> {
        val url = catalogUrl(type = type, catalogId = catalogId, genre = genre, search = search, skip = skip)
        lock.withLock {
            catalogCache[url]?.takeIf { it.storedAt.elapsedNow().inWholeMilliseconds < CATALOG_TTL_MS }?.let {
                return it.items
            }
        }
        val text = withTimeoutOrNull(REQUEST_TIMEOUT_MS) { httpGetText(url) }
            ?: error("Cinemeta request timed out: $url")

        val items = json.parseToJsonElement(text)
            .let { it as? JsonObject }
            ?.array("metas")
            .orEmpty()
            .mapNotNull { it as? JsonObject }
            .filter { it.imdbId() != null }

        if (items.isNotEmpty()) {
            val normalizedType = normalizeType(type)
            lock.withLock {
                if (catalogCache.size >= MAX_CATALOG_CACHE) catalogCache.remove(catalogCache.keys.first())
                catalogCache[url] = CachedCatalog(items, clock.markNow())
                items.forEach { rememberIdsLocked(it, normalizedType) }
            }
        }
        return items
    }

    suspend fun meta(type: String, imdbId: String): JsonObject? {
        val cleanId = imdbId.trim().substringBefore(':')
        if (!cleanId.startsWith("tt", ignoreCase = true)) return null
        val normalizedType = normalizeType(type)
        val cacheKey = "$normalizedType|$cleanId"
        lock.withLock {
            metaCache[cacheKey]?.takeIf { it.storedAt.elapsedNow().inWholeMilliseconds < META_TTL_MS }?.let {
                return it.meta
            }
        }
        val url = metaUrl(normalizedType, cleanId)
        val text = withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
            runCatching { httpGetText(url) }
                .onFailure { log.w { "Cinemeta meta failed ($url): ${it.message}" } }
                .getOrNull()
        } ?: return null

        val metaObj = runCatching {
            json.parseToJsonElement(text)
                .let { it as? JsonObject }
                ?.get("meta") as? JsonObject
        }.onFailure { log.w { "Cinemeta meta parse failed ($url): ${it.message}" } }
            .getOrNull()
            ?: return null

        lock.withLock {
            if (metaCache.size >= MAX_META_CACHE) metaCache.remove(metaCache.keys.first())
            metaCache[cacheKey] = CachedMeta(metaObj, clock.markNow())
            rememberIdsLocked(metaObj, normalizedType)
        }
        return metaObj
    }

    /** Resolves a `tt...` IMDb ID to its numeric TMDB `moviedb_id` via cache or Cinemeta meta. */
    suspend fun resolveTmdbIdFromImdb(imdbId: String, type: String): Int? {
        val cleanId = imdbId.trim().substringBefore(':').lowercase()
        if (!cleanId.startsWith("tt")) return null
        lock.withLock { imdbToTmdb[cleanId] }?.let { return it }
        val metaObj = meta(type, cleanId) ?: return null
        return metaObj.int("moviedb_id")?.takeIf { it > 0 }
    }

    /** Returns a cached IMDb `tt...` ID for a numeric TMDB ID when already seen in Cinemeta. */
    suspend fun cachedImdbIdForTmdbId(tmdbId: Int, type: String): String? {
        if (tmdbId <= 0) return null
        val key = "${normalizeType(type)}|$tmdbId"
        return lock.withLock {
            tmdbToImdb[key]
                ?: tmdbToImdb["movie|$tmdbId"]
                ?: tmdbToImdb["series|$tmdbId"]
        }
    }

    /** Deterministic collision-free numeric ID derived from an IMDb ID when `moviedb_id` is absent. */
    fun fallbackNumericId(imdbId: String): Int {
        val digits = imdbId.trim().substringBefore(':').removePrefix("tt").removePrefix("TT").toIntOrNull()
        return if (digits != null && digits > 0) -digits else -(imdbId.hashCode() and 0x7FFF_FFFF)
    }

    /** Returns the item's `moviedb_id` when present, or a negative fallback key derived from `imdb_id`. */
    fun tasteNumericId(item: JsonObject): Int? {
        val imdbId = item.imdbId() ?: return null
        return item.int("moviedb_id")?.takeIf { it > 0 } ?: fallbackNumericId(imdbId)
    }

    fun itemImdbId(item: JsonObject): String? = item.imdbId()
    fun itemMoviedbId(item: JsonObject): Int? = item.int("moviedb_id")?.takeIf { it > 0 }
    fun itemGenres(item: JsonObject): List<String> = item.genres()
    fun itemCountry(item: JsonObject): String? = item.str("country")
    fun itemRatingDouble(item: JsonObject): Double? = item.ratingDouble()

    /** Excludes Japanese animated titles from movie/series rows so they stay in the Anime tab. */
    fun isLikelyJapaneseAnime(item: JsonObject): Boolean {
        val genres = item.genres()
        if (genres.none { it.equals("Animation", ignoreCase = true) }) return false
        val country = item.str("country") ?: return false
        return country.contains("Japan", ignoreCase = true)
    }

    /** Builds a Stremio catalog preview item directly from a Cinemeta payload. */
    fun previewJson(item: JsonObject, type: String): JsonObject {
        val normalizedType = normalizeType(type)
        val imdbId = item.imdbId().orEmpty()
        return buildJsonObject {
            put("id", imdbId)
            put("imdb_id", imdbId)
            put("type", normalizedType)
            put("name", item.str("name") ?: "")
            item.int("moviedb_id")?.takeIf { it > 0 }?.let { put("moviedb_id", it) }
            item.str("poster")?.let { put("poster", it) }
            item.str("background")?.let { put("background", it) }
            item.str("logo")?.let { put("logo", it) }
            item.str("description")?.let { put("description", it) }
            item.releaseInfo()?.let { put("releaseInfo", it) }
            item.str("released")?.let { put("released", it) }
            item.ratingString()?.let { put("imdbRating", it) }
            (item.str("language") ?: item.str("country"))?.let { put("language", it) }
            val genres = item.genres()
            if (genres.isNotEmpty()) putJsonArray("genres") { genres.forEach { add(it) } }
        }
    }

    /** Converts a Cinemeta meta payload into the normalized Stremio `{"meta": ...}` response. */
    fun normalizeMetaResponse(
        raw: JsonObject,
        type: String,
        requestedId: String? = null,
        moreLikeThis: List<JsonObject> = emptyList(),
    ): JsonObject {
        val normalizedType = normalizeType(type)
        val isSeries = normalizedType == "series"
        val imdbId = raw.imdbId() ?: requestedId?.substringBefore(':').orEmpty()
        val normalized = buildJsonObject {
            raw.forEach { (key, value) ->
                when (key) {
                    "id", "type", "imdbRating", "videos", "behaviorHints", "genres", "releaseInfo", "moreLikeThis" -> Unit
                    else -> put(key, value)
                }
            }
            put("id", imdbId)
            put("type", normalizedType)
            if (imdbId.isNotEmpty()) put("imdb_id", imdbId)
            raw.releaseInfo()?.let { put("releaseInfo", it) }
            raw.ratingString()?.let { put("imdbRating", it) }
            val genres = raw.genres()
            if (genres.isNotEmpty()) putJsonArray("genres") { genres.forEach { add(it) } }
            if (isSeries) {
                putJsonArray("videos") {
                    raw.array("videos").mapNotNull { it as? JsonObject }.forEach { ep ->
                        val season = ep.int("season") ?: return@forEach
                        val episode = ep.int("episode") ?: ep.int("number") ?: return@forEach
                        val epId = ep.str("id") ?: "$imdbId:$season:$episode"
                        add(
                            buildJsonObject {
                                ep.forEach { (k, v) -> put(k, v) }
                                put("id", epId)
                                put("season", season)
                                put("episode", episode)
                                if (ep.str("title") == null) {
                                    put("title", ep.str("name") ?: "Episode $episode")
                                }
                                if (ep.str("overview") == null) {
                                    ep.str("description")?.let { put("overview", it) }
                                }
                                if (ep.str("released") == null) {
                                    ep.str("firstAired")?.let { put("released", it) }
                                }
                            },
                        )
                    }
                }
            } else {
                putJsonObject("behaviorHints") {
                    val existing = raw["behaviorHints"] as? JsonObject
                    existing?.forEach { (k, v) -> put(k, v) }
                    if (existing?.str("defaultVideoId") == null && imdbId.isNotEmpty()) {
                        put("defaultVideoId", imdbId)
                    }
                }
            }
            if (moreLikeThis.isNotEmpty()) {
                putJsonArray("moreLikeThis") {
                    moreLikeThis.take(12).forEach { rec ->
                        val recId = rec.imdbId() ?: return@forEach
                        val recName = rec.str("name") ?: return@forEach
                        add(
                            buildJsonObject {
                                put("id", recId)
                                put("type", normalizedType)
                                put("name", recName)
                                rec.str("poster")?.let { put("poster", it) }
                                rec.str("background")?.let { put("banner", it) }
                                rec.str("description")?.let { put("description", it) }
                                rec.releaseInfo()?.let { put("releaseInfo", it) }
                                rec.ratingString()?.let { put("imdbRating", it) }
                                val recGenres = rec.genres()
                                if (recGenres.isNotEmpty()) putJsonArray("genres") { recGenres.forEach { add(it) } }
                            },
                        )
                    }
                }
            }
        }
        return buildJsonObject { put("meta", normalized) }
    }

    /** Picks similar titles from cached Cinemeta catalogs sharing genres with the given title. */
    suspend fun similarTitles(
        type: String,
        excludeImdbId: String,
        genres: List<String>,
        limit: Int = 12,
    ): List<JsonObject> {
        val normalizedType = normalizeType(type)
        val wantedGenres = genres.mapNotNull { normalizeGenre(it, normalizedType) }.distinct()
        val primaryGenre = wantedGenres.firstOrNull()
        val pool = catalog(type = normalizedType, catalogId = "top", genre = primaryGenre, skip = 0)
            .ifEmpty { catalog(type = normalizedType, catalogId = "top", skip = 0) }
        val cleanExclude = excludeImdbId.trim().substringBefore(':').lowercase()
        val wantedSet = wantedGenres.map { it.lowercase() }.toSet()
        return pool
            .filter { item ->
                val itemId = item.imdbId()?.lowercase() ?: return@filter false
                itemId != cleanExclude && !isLikelyJapaneseAnime(item) && item.str("poster") != null
            }
            .distinctBy { it.imdbId()?.lowercase() }
            .sortedWith(
                compareByDescending<JsonObject> { item ->
                    if (wantedSet.isEmpty()) 0 else item.genres().count { it.lowercase() in wantedSet }
                }.thenByDescending { it.ratingDouble() ?: 0.0 },
            )
            .take(limit)
    }

    /** Converts a Cinemeta catalog JSON item into a [MetaPreview] for Discover grids. */
    fun toMetaPreview(item: JsonObject, type: String): MetaPreview? {
        val imdbId = item.imdbId() ?: return null
        val name = item.str("name") ?: return null
        val poster = item.str("poster") ?: return null
        val released = item.str("released")
        return MetaPreview(
            id = imdbId,
            type = normalizeType(type),
            name = name,
            poster = poster,
            banner = item.str("background") ?: "https://images.metahub.space/background/medium/$imdbId/img",
            logo = item.str("logo") ?: "https://images.metahub.space/logo/medium/$imdbId/img",
            description = item.str("description"),
            releaseInfo = item.releaseInfo(),
            rawReleaseDate = released?.take(10),
            imdbRating = item.ratingString(),
            genres = item.genres(),
            language = item.str("language") ?: item.str("country"),
        )
    }

    internal fun resetCachesForTests() {
        catalogCache.clear()
        metaCache.clear()
        imdbToTmdb.clear()
        tmdbToImdb.clear()
    }

    private fun rememberIdsLocked(item: JsonObject, normalizedType: String) {
        val imdbId = item.imdbId()?.lowercase() ?: return
        val tmdbId = item.int("moviedb_id")?.takeIf { it > 0 } ?: return
        if (imdbToTmdb.size >= MAX_ID_CACHE) imdbToTmdb.remove(imdbToTmdb.keys.first())
        if (tmdbToImdb.size >= MAX_ID_CACHE) tmdbToImdb.remove(tmdbToImdb.keys.first())
        imdbToTmdb[imdbId] = tmdbId
        tmdbToImdb["$normalizedType|$tmdbId"] = imdbId
    }
}

private fun JsonObject.str(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

private fun JsonObject.int(name: String): Int? =
    (this[name] as? JsonPrimitive)?.intOrNull
        ?: (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull()

private fun JsonObject.array(name: String): List<JsonElement> =
    (this[name] as? JsonArray).orEmpty()

private fun JsonObject.imdbId(): String? =
    (str("imdb_id") ?: str("id"))
        ?.substringBefore(':')
        ?.takeIf { it.startsWith("tt", ignoreCase = true) }

private fun JsonObject.genres(): List<String> =
    (array("genres").ifEmpty { array("genre") })
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        .distinct()

private fun JsonObject.releaseInfo(): String? =
    str("releaseInfo") ?: str("year") ?: str("released")?.take(4)?.takeIf { it.length == 4 }

private fun JsonObject.ratingDouble(): Double? =
    ((this["imdbRating"] as? JsonPrimitive)?.doubleOrNull
        ?: str("imdbRating")?.toDoubleOrNull())
        ?.takeIf { it > 0.0 }

private fun JsonObject.ratingString(): String? =
    ratingDouble()?.let { value ->
        val tenths = round(value * 10.0).toInt()
        "${tenths / 10}.${tenths % 10}"
    }
