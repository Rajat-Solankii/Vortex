package com.rajatsolankii.vortex.features.tmdb

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.features.addons.httpGetText
import com.rajatsolankii.vortex.features.addons.httpGetTextWithHeaders
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.settings.ContentFilterSettings
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.round

data class TmdbWatchProvider(
    val providerId: Int,
    val name: String,
    val logoUrl: String?,
    val displayPriority: Int,
)

/**
 * Direct client for TMDB's public REST API (`https://api.themoviedb.org/3`) authenticated
 * solely with the user's own personal TMDB API key (v3) or Read Access Token (v4).
 * Never routes requests through the Vortex API proxy.
 */
object DirectTmdbApi {
    const val API_KEY_SITE_URL = "https://www.themoviedb.org/settings/api"
    const val API_BASE = "https://api.themoviedb.org/3"
    private const val IMAGE_BASE_LOGO = "https://image.tmdb.org/t/p/w300"
    private const val IMAGE_BASE_POSTER = "https://image.tmdb.org/t/p/w500"
    private const val IMAGE_BASE_BACKDROP = "https://image.tmdb.org/t/p/w780"
    private const val REQUEST_TIMEOUT_MS = 10_000L

    private val log = Logger.withTag("DirectTmdbApi")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val cacheLock = kotlinx.atomicfu.locks.SynchronizedObject()
    private val responseCache = LinkedHashMap<String, List<MetaPreview>>()
    private val providersCache = LinkedHashMap<String, List<TmdbWatchProvider>>()
    private val imdbIdCache = LinkedHashMap<String, String?>()
    private const val MAX_CACHE = 48

    /** Official TMDB watch-provider IDs for the Streaming platforms row. */
    val STREAMING_PROVIDER_IDS: Map<String, Int> = mapOf(
        "netflix" to 8,
        "appletv" to 350,
        "prime" to 9,
        "paramount" to 531,
        "disney" to 337,
        "max" to 1899,
        "hulu" to 15,
    )

    private val MOVIE_GENRE_IDS: Map<String, Int> = mapOf(
        "action" to 28,
        "adventure" to 12,
        "animation" to 16,
        "comedy" to 35,
        "crime" to 80,
        "documentary" to 99,
        "drama" to 18,
        "family" to 10751,
        "fantasy" to 14,
        "history" to 36,
        "horror" to 27,
        "music" to 10402,
        "mystery" to 9648,
        "romance" to 10749,
        "sci-fi" to 878,
        "science fiction" to 878,
        "thriller" to 53,
        "war" to 10752,
        "western" to 37,
    )

    private val TV_GENRE_IDS: Map<String, Int> = mapOf(
        "action" to 10759,
        "adventure" to 10759,
        "action & adventure" to 10759,
        "animation" to 16,
        "comedy" to 35,
        "crime" to 80,
        "documentary" to 99,
        "drama" to 18,
        "family" to 10751,
        "kids" to 10762,
        "fantasy" to 10765,
        "sci-fi" to 10765,
        "science fiction" to 10765,
        "sci-fi & fantasy" to 10765,
        "mystery" to 9648,
        "reality-tv" to 10764,
        "reality" to 10764,
        "talk-show" to 10767,
        "talk" to 10767,
        "war" to 10768,
        "western" to 37,
        "horror" to 9648,
        "thriller" to 9648,
    )

    private val GENRE_NAME_BY_ID: Map<Int, String> = mapOf(
        28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy",
        80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
        14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music",
        9648 to "Mystery", 10749 to "Romance", 878 to "Sci-Fi", 53 to "Thriller",
        10752 to "War", 37 to "Western", 10759 to "Action", 10762 to "Kids",
        10764 to "Reality", 10765 to "Sci-Fi", 10767 to "Talk", 10768 to "War",
    )

    init {
        TmdbSettingsRepository.registerKeyChangeListener {
            clearCaches()
        }
        ContentFilterSettings.registerChangeListener {
            clearCaches()
        }
    }

    fun clearCaches() {
        kotlinx.atomicfu.locks.synchronized(cacheLock) {
            responseCache.clear()
            providersCache.clear()
            imdbIdCache.clear()
        }
    }

    fun personalApiKey(): String = TmdbSettingsRepository.snapshot().apiKey.trim()

    fun hasPersonalKey(): Boolean = personalApiKey().isNotEmpty()

    internal fun isBearerToken(key: String): Boolean {
        val trimmed = key.trim()
        return trimmed.startsWith("eyJ") && trimmed.count { it == '.' } >= 2
    }

    /** Normalizes an IMDb ID to lowercase `tt...` so TMDB and Cinemeta share one canonical key. */
    internal fun canonicalImdbIdOrNull(raw: String?): String? =
        raw?.trim()?.substringBefore(':')?.lowercase()
            ?.takeIf { it.startsWith("tt") && it.length >= 4 && it.drop(2).all(Char::isDigit) }

    /**
     * Maps Stremio catalog `skip` offsets to 1-based TMDB page numbers so partial pages
     * (e.g., 18 items after filtering unmapped entries) advance to page 2 instead of repeating page 1.
     */
    internal fun tmdbPageForSkip(skip: Int): Int =
        if (skip <= 0) 1 else ((skip + 19) / 20) + 1

    internal fun genreIdFor(genreName: String, type: String): Int? {
        val normalized = genreName.trim().lowercase()
        val isSeries = isSeriesType(type)
        return if (isSeries) TV_GENRE_IDS[normalized] else MOVIE_GENRE_IDS[normalized]
    }

    /** Tests a candidate v3 API key or v4 Read Access Token directly against TMDB. */
    suspend fun verifyApiKey(candidate: String): Boolean {
        val trimmed = candidate.trim()
        if (trimmed.length < 16) return false
        val body = requestGet(path = "/configuration", query = emptyMap(), key = trimmed) ?: return false
        return runCatching {
            val obj = json.parseToJsonElement(body) as? JsonObject
            obj?.get("images") is JsonObject
        }.getOrDefault(false)
    }

    /** Fetches TMDB's full list of streaming watch providers (movies + TV merged, deduplicated). */
    suspend fun watchProviders(
        watchRegion: String = "US",
        limit: Int = 36,
    ): List<TmdbWatchProvider> {
        val key = personalApiKey().takeIf { it.isNotEmpty() } ?: return emptyList()
        val cacheKey = "providers|$watchRegion|$limit"
        kotlinx.atomicfu.locks.synchronized(cacheLock) { providersCache[cacheKey] }?.let { return it }
        val query = mapOf("watch_region" to watchRegion, "language" to "en-US")
        val (movieBody, tvBody) = coroutineScope {
            val mDef = async { requestGet("/watch/providers/movie", query, key) }
            val tDef = async { requestGet("/watch/providers/tv", query, key) }
            mDef.await() to tDef.await()
        }
        val parsed = mergeWatchProviders(movieBody, tvBody, watchRegion, limit)
        if (parsed.isNotEmpty()) {
            kotlinx.atomicfu.locks.synchronized(cacheLock) {
                providersCache[cacheKey] = parsed
            }
        }
        return parsed
    }

    internal fun isStandaloneStreamingProvider(name: String): Boolean {
        val n = name.trim().lowercase()
        if (n.isEmpty()) return false
        val blockedSubstrings = listOf(
            "justwatch",
            "amazon channel",
            "prime video channel",
            "apple tv channel",
            "roku premium channel",
            "plex channel",
            "youtube channel",
            "google play",
            "apple tv store",
            "amazon video",
            "microsoft store",
            "spectrum on demand",
            "with ads",
            "fandango",
            "vudu",
            " store",
            "channels",
        )
        return blockedSubstrings.none { it in n }
    }

    internal fun normalizedBrandKey(name: String): String {
        val n = name.trim().lowercase()
            .replace("+", " plus ")
            .replace(Regex("[^a-z0-9 ]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return when {
            n == "netflix" || n.startsWith("netflix ") -> "netflix"
            n.contains("prime video") || n == "amazon prime" -> "prime"
            n.startsWith("apple tv") -> "appletv"
            n.startsWith("disney") -> "disney"
            n == "max" || n == "hbo max" || n.startsWith("hbo max ") -> "max"
            n.startsWith("paramount") -> "paramount"
            n == "hulu" || n.startsWith("hulu ") -> "hulu"
            n.startsWith("crunchyroll") -> "crunchyroll"
            n.startsWith("peacock") -> "peacock"
            n.startsWith("fubotv") || n == "fubo" || n.startsWith("fubo ") -> "fubo"
            n.startsWith("mgm") -> "mgm"
            n.startsWith("starz") -> "starz"
            n.startsWith("amc") -> "amc"
            n.startsWith("shudder") -> "shudder"
            n.startsWith("mubi") -> "mubi"
            n.startsWith("tubi") -> "tubi"
            n.startsWith("pluto") -> "pluto"
            n.startsWith("showtime") -> "showtime"
            n.startsWith("discovery") -> "discovery"
            n.startsWith("britbox") -> "britbox"
            n.startsWith("roku") -> "roku"
            n.startsWith("espn") -> "espn"
            n.startsWith("sling") -> "sling"
            n.startsWith("hallmark") -> "hallmark"
            n.startsWith("criterion") -> "criterion"
            n.startsWith("plex") -> "plex"
            n.startsWith("kanopy") -> "kanopy"
            n.startsWith("hoopla") -> "hoopla"
            n.startsWith("bbc iplayer") -> "bbciplayer"
            n.contains("hotstar") -> "hotstar"
            n.contains("sonyliv") || n.contains("sony liv") -> "sonyliv"
            n.contains("zee5") -> "zee5"
            n.startsWith("adult swim") -> "adultswim"
            n.startsWith("cartoon network") -> "cartoon"
            n.startsWith("syfy") -> "syfy"
            n == "fx" || n.startsWith("fx ") -> "fx"
            else -> n
        }
    }

    internal fun mergeWatchProviders(
        movieJson: String?,
        tvJson: String?,
        watchRegion: String = "US",
        limit: Int = 36,
    ): List<TmdbWatchProvider> {
        val byBrand = LinkedHashMap<String, TmdbWatchProvider>()
        listOfNotNull(movieJson, tvJson).forEach { body ->
            val arr = runCatching {
                (json.parseToJsonElement(body) as? JsonObject)?.get("results") as? JsonArray
            }.getOrNull().orEmpty()
            arr.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val id = obj.int("provider_id") ?: return@forEach
                val name = obj.str("provider_name") ?: return@forEach
                if (!isStandaloneStreamingProvider(name)) return@forEach
                val logoPath = obj.str("logo_path") ?: return@forEach
                val brand = normalizedBrandKey(name)
                val regionPriority = (obj["display_priorities"] as? JsonObject)
                    ?.int(watchRegion)
                    ?: obj.int("display_priority")
                    ?: 999
                val existing = byBrand[brand]
                if (existing == null || regionPriority < existing.displayPriority) {
                    byBrand[brand] = TmdbWatchProvider(
                        providerId = id,
                        name = name,
                        logoUrl = "$IMAGE_BASE_LOGO$logoPath",
                        displayPriority = regionPriority,
                    )
                }
            }
        }
        return byBrand.values
            .sortedWith(compareBy<TmdbWatchProvider> { it.displayPriority }.thenBy { it.name.lowercase() })
            .take(limit)
    }

    suspend fun discoverByProvider(
        providerId: Int,
        type: String,
        watchRegion: String = "US",
        page: Int = 1,
    ): List<MetaPreview> {
        val key = personalApiKey().takeIf { it.isNotEmpty() } ?: return emptyList()
        val mediaType = if (isSeriesType(type)) "tv" else "movie"
        val cacheKey = "provider|$mediaType|$providerId|$watchRegion|$page|${ContentFilterSettings.isHidingAdultContent()}"
        kotlinx.atomicfu.locks.synchronized(cacheLock) { responseCache[cacheKey] }?.let { return it }
        val query = buildMap {
            put("with_watch_providers", providerId.toString())
            put("watch_region", watchRegion)
            put("sort_by", "popularity.desc")
            put("include_adult", (!ContentFilterSettings.isHidingAdultContent()).toString())
            put("page", page.toString())
            put("language", "en-US")
        }
        val items = fetchAndHydrate("/discover/$mediaType", query, mediaType, key)
        storeCache(cacheKey, items)
        return items
    }

    /** Fetches Japanese animation titles on a specific TMDB watch provider. */
    suspend fun discoverAnimeByProvider(
        providerId: Int,
        type: String,
        watchRegion: String = "US",
        page: Int = 1,
    ): List<MetaPreview> {
        val key = personalApiKey().takeIf { it.isNotEmpty() } ?: return emptyList()
        val mediaType = if (isSeriesType(type)) "tv" else "movie"
        val hideAdult = ContentFilterSettings.isHidingAdultContent()
        val cacheKey = "provider_anime|$mediaType|$providerId|$watchRegion|$page|$hideAdult"
        kotlinx.atomicfu.locks.synchronized(cacheLock) { responseCache[cacheKey] }?.let { return it }
        val query = buildMap {
            put("with_watch_providers", providerId.toString())
            put("watch_region", watchRegion)
            put("with_genres", "16")
            put("with_original_language", "ja")
            put("sort_by", "popularity.desc")
            put("include_adult", (!hideAdult).toString())
            put("page", page.toString())
            put("language", "en-US")
        }
        val items = fetchAndHydrate("/discover/$mediaType", query, mediaType, key)
        storeCache(cacheKey, items)
        return items
    }

    suspend fun discoverByGenre(
        genreName: String,
        type: String,
        page: Int = 1,
        sortBy: String = "popularity.desc",
        minVoteCount: Int = 50,
    ): List<MetaPreview> {
        val key = personalApiKey().takeIf { it.isNotEmpty() } ?: return emptyList()
        val genreId = genreIdFor(genreName, type) ?: return emptyList()
        val mediaType = if (isSeriesType(type)) "tv" else "movie"
        val hideAdult = ContentFilterSettings.isHidingAdultContent()
        val cacheKey = "genre|$mediaType|$genreId|$sortBy|$minVoteCount|$page|$hideAdult"
        kotlinx.atomicfu.locks.synchronized(cacheLock) { responseCache[cacheKey] }?.let { return it }
        val query = buildMap {
            put("with_genres", genreId.toString())
            put("sort_by", sortBy)
            put("vote_count.gte", minVoteCount.toString())
            put("include_adult", (!hideAdult).toString())
            put("page", page.toString())
            put("language", "en-US")
        }
        val items = fetchAndHydrate("/discover/$mediaType", query, mediaType, key)
        storeCache(cacheKey, items)
        return items
    }

    suspend fun upcomingMovies(page: Int = 1): List<MetaPreview> {
        val key = personalApiKey().takeIf { it.isNotEmpty() } ?: return emptyList()
        val cacheKey = "upcoming|movie|$page"
        kotlinx.atomicfu.locks.synchronized(cacheLock) { responseCache[cacheKey] }?.let { return it }
        val items = fetchAndHydrate("/movie/upcoming", mapOf("page" to page.toString(), "language" to "en-US"), "movie", key)
        storeCache(cacheKey, items)
        return items
    }

    suspend fun nowPlayingMovies(page: Int = 1): List<MetaPreview> {
        val key = personalApiKey().takeIf { it.isNotEmpty() } ?: return emptyList()
        val cacheKey = "now_playing|movie|$page"
        kotlinx.atomicfu.locks.synchronized(cacheLock) { responseCache[cacheKey] }?.let { return it }
        val items = fetchAndHydrate("/movie/now_playing", mapOf("page" to page.toString(), "language" to "en-US"), "movie", key)
        storeCache(cacheKey, items)
        return items
    }

    suspend fun onTheAirSeries(page: Int = 1): List<MetaPreview> {
        val key = personalApiKey().takeIf { it.isNotEmpty() } ?: return emptyList()
        val cacheKey = "on_the_air|tv|$page"
        kotlinx.atomicfu.locks.synchronized(cacheLock) { responseCache[cacheKey] }?.let { return it }
        val items = fetchAndHydrate("/tv/on_the_air", mapOf("page" to page.toString(), "language" to "en-US"), "tv", key)
        storeCache(cacheKey, items)
        return items
    }

    private suspend fun fetchAndHydrate(
        path: String,
        query: Map<String, String>,
        mediaType: String,
        key: String,
    ): List<MetaPreview> {
        val body = requestGet(path = path, query = query, key = key) ?: return emptyList()
        val rawResults = runCatching {
            (json.parseToJsonElement(body) as? JsonObject)?.get("results") as? JsonArray
        }.getOrNull().orEmpty().mapNotNull { it as? JsonObject }.take(20)
        if (rawResults.isEmpty()) return emptyList()
        val gate = Semaphore(6)
        val previewType = if (mediaType == "tv") "series" else "movie"
        return coroutineScope {
            rawResults.map { obj ->
                async {
                    gate.withPermit {
                        val tmdbId = obj.int("id") ?: return@withPermit null
                        val title = (if (mediaType == "tv") obj.str("name") else obj.str("title"))
                            ?: return@withPermit null
                        val poster = obj.str("poster_path")?.let { "$IMAGE_BASE_POSTER$it" } ?: return@withPermit null
                        val backdrop = obj.str("backdrop_path")?.let { "$IMAGE_BASE_BACKDROP$it" }
                        val releaseRaw = if (mediaType == "tv") obj.str("first_air_date") else obj.str("release_date")
                        val rating = (obj["vote_average"] as? JsonPrimitive)?.doubleOrNull
                            ?.takeIf { it > 0.0 }
                            ?.let { v ->
                                val t = round(v * 10.0).toInt()
                                "${t / 10}.${t % 10}"
                            }
                        val genres = (obj["genre_ids"] as? JsonArray).orEmpty()
                            .mapNotNull { (it as? JsonPrimitive)?.intOrNull?.let(GENRE_NAME_BY_ID::get) }
                            .distinct()
                        // Require a canonical IMDb ID so TMDB items never collide with or fail in Cinemeta meta/progress.
                        val imdbId = resolveImdbId(mediaType, tmdbId, key) ?: return@withPermit null
                        MetaPreview(
                            id = imdbId,
                            type = previewType,
                            name = title,
                            poster = poster,
                            banner = backdrop ?: "https://images.metahub.space/background/medium/$imdbId/img",
                            logo = "https://images.metahub.space/logo/medium/$imdbId/img",
                            description = obj.str("overview"),
                            releaseInfo = releaseRaw?.take(4),
                            rawReleaseDate = releaseRaw?.take(10),
                            imdbRating = rating,
                            genres = genres,
                            language = obj.str("original_language"),
                        )
                    }
                }
            }.awaitAll().filterNotNull().distinctBy { it.id }
        }
    }

    private suspend fun resolveImdbId(mediaType: String, tmdbId: Int, key: String): String? {
        val cacheKey = "$mediaType:$tmdbId"
        kotlinx.atomicfu.locks.synchronized(cacheLock) {
            if (imdbIdCache.containsKey(cacheKey)) return imdbIdCache[cacheKey]
        }
        val body = requestGet(path = "/$mediaType/$tmdbId/external_ids", query = emptyMap(), key = key)
            ?: return null // Do not cache transient network failures as missing IMDb IDs.
        val parsedObj = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return null
        val imdb = canonicalImdbIdOrNull(parsedObj.str("imdb_id"))
        kotlinx.atomicfu.locks.synchronized(cacheLock) {
            if (imdbIdCache.size > 1200) imdbIdCache.remove(imdbIdCache.keys.first())
            imdbIdCache[cacheKey] = imdb
        }
        return imdb
    }

    private suspend fun requestGet(
        path: String,
        query: Map<String, String>,
        key: String,
    ): String? {
        val isBearer = isBearerToken(key)
        val finalQuery = if (isBearer) query else query + ("api_key" to key)
        val queryStr = finalQuery.entries.joinToString("&") { (k, v) -> "$k=${v.encodeParam()}" }
        val url = if (queryStr.isEmpty()) "$API_BASE$path" else "$API_BASE$path?$queryStr"
        return withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
            runCatching {
                if (isBearer) {
                    httpGetTextWithHeaders(url, mapOf("Authorization" to "Bearer $key"))
                } else {
                    httpGetText(url)
                }
            }.onFailure { err ->
                log.w { "Direct TMDB request failed for $path: ${err.message}" }
            }.getOrNull()
        }
    }

    private fun storeCache(key: String, items: List<MetaPreview>) {
        if (items.isEmpty()) return
        kotlinx.atomicfu.locks.synchronized(cacheLock) {
            if (responseCache.size >= MAX_CACHE) {
                responseCache.entries.firstOrNull()?.key?.let(responseCache::remove)
            }
            responseCache[key] = items
        }
    }

    private fun isSeriesType(type: String): Boolean =
        type.trim().lowercase() in setOf("series", "tv", "show", "tvshow")

    private fun String.encodeParam(): String = buildString(length) {
        for (ch in this@encodeParam) {
            when {
                ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.' || ch == ',' -> append(ch)
                ch == ' ' -> append("%20")
                else -> append(ch)
            }
        }
    }

    private fun JsonObject.str(name: String): String? =
        (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

    private fun JsonObject.int(name: String): Int? =
        (this[name] as? JsonPrimitive)?.intOrNull
}
