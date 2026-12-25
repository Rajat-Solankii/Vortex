package com.rajatsolankii.vortex.features.vortex

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.features.streams.StreamBehaviorHints
import com.rajatsolankii.vortex.features.streams.StreamItem
import com.rajatsolankii.vortex.features.tmdb.TmdbService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Vortex's built-in content source. It speaks the same catalog/meta/stream protocol the
 * rest of the app already understands: movies and series come from Cinemeta v3
 * (`https://v3-cinemeta.strem.io`), anime comes from AniList via [VortexAnimeBackend],
 * and streams are the Vortex / Vortex Anime servers. It is always installed and cannot be
 * removed; it replaces user-installed add-ons.
 */
object VortexBuiltinAddon {
    const val ADDON_ID = "me.watchvortex.builtin"
    const val NAME = "Vortex"
    private const val VIRTUAL_MANIFEST_HOST = "https://vortex-builtin.local"
    val MANIFEST_URL: String
        get() = "${VortexApi.HOST.ifBlank { VIRTUAL_MANIFEST_HOST }}/vortex-builtin/manifest.json"
    private val baseUrl: String
        get() = MANIFEST_URL.removeSuffix("/manifest.json")
    private val log = Logger.withTag("VortexBuiltinAddon")

    const val FOR_YOU_CATALOG_ID = "vortex.for_you"
    const val TOP10_CATALOG_ID = "vortex.top10"
    const val FEATURED_CATALOG_ID = "vortex.featured"
    const val NEW_THIS_YEAR_CATALOG_ID = "vortex.new_this_year"

    private const val TMDB_PAGE_SIZE = 20
    private const val PAGES_PER_REQUEST = 1

    fun handles(url: String): Boolean = url.substringBefore('?').startsWith("$baseUrl/")

    /** Answers a catalog/meta/stream request for the built-in source as Stremio JSON. */
    suspend fun respond(url: String): String {
        val path = url.substringBefore('?').removePrefix("$baseUrl/").removeSuffix(".json")
        if (path == "manifest") return manifest().toString()
        val segments = path.split('/')
        val resource = segments.getOrNull(0).orEmpty()
        val type = segments.getOrNull(1).orEmpty()
        val id = segments.getOrNull(2)?.percentDecode().orEmpty()
        val extra = parseExtra(segments.getOrNull(3))
        return when (resource) {
            "catalog" -> catalog(type, id, extra).toString()
            "meta" -> meta(type, id).toString()
            "stream" -> streams(type, id).toString()
            "subtitles" -> """{"subtitles":[]}"""
            else -> error("Unsupported Vortex resource: $resource")
        }
    }

    // ---- Manifest ---------------------------------------------------------------------

    private data class CatalogDef(
        val type: String,
        val id: String,
        val name: String,
        val path: String,
        val query: Map<String, String> = emptyMap(),
        val supportsGenre: Boolean = false,
        val isSearch: Boolean = false,
    )

    private val currentYear = com.rajatsolankii.vortex.core.time.CalendarMath.currentYear()
    private val thisAnimeSeason = com.rajatsolankii.vortex.core.time.CalendarMath.animeSeason()
    private val nextAnimeSeason = com.rajatsolankii.vortex.core.time.CalendarMath.nextAnimeSeason()

    private fun seasonLabel(season: Pair<String, Int>): String =
        season.first.lowercase().replaceFirstChar { it.uppercase() } + " " + season.second

    private val catalogs = listOf(
        CatalogDef("movie", FOR_YOU_CATALOG_ID, "For You", "taste/for_you"),
        CatalogDef("series", FOR_YOU_CATALOG_ID, "For You", "taste/for_you"),
        CatalogDef("anime", FOR_YOU_CATALOG_ID, "For You", "taste/for_you"),
        CatalogDef("movie", TOP10_CATALOG_ID, "Top 10 Today", "trending/movie/day"),
        CatalogDef("series", TOP10_CATALOG_ID, "Top 10 Today", "trending/tv/day"),
        CatalogDef("movie", "vortex.trending", "Trending", "trending/movie/week"),
        CatalogDef("series", "vortex.trending", "Trending", "trending/tv/week"),
        CatalogDef(
            "movie", FEATURED_CATALOG_ID, "Featured", "discover/movie",
            mapOf(
                "sort_by" to "popularity.desc",
                "vote_average.gte" to "7",
                "vote_count.gte" to "300",
                "primary_release_date.gte" to "${currentYear - 2}-01-01",
            ),
        ),
        CatalogDef("series", FEATURED_CATALOG_ID, "Featured", "tv/on_the_air"),
        CatalogDef(
            "movie", NEW_THIS_YEAR_CATALOG_ID, "New This Year", "discover/movie",
            mapOf("primary_release_year" to currentYear.toString(), "sort_by" to "popularity.desc", "vote_count.gte" to "20"),
        ),
        CatalogDef(
            "series", NEW_THIS_YEAR_CATALOG_ID, "New This Year", "discover/tv",
            mapOf("first_air_date_year" to currentYear.toString(), "sort_by" to "popularity.desc", "vote_count.gte" to "10"),
        ),
        CatalogDef("movie", "vortex.popular", "Popular", "movie/popular", supportsGenre = true),
        CatalogDef("series", "vortex.popular", "Popular", "tv/popular", supportsGenre = true),
        CatalogDef("anime", "vortex.anime_season", "This Season · ${seasonLabel(thisAnimeSeason)}", "vortexanime/season"),
        CatalogDef("anime", "vortex.anime_airing", "New Episodes", "vortexanime/airing"),
        CatalogDef("series", "vortex.anime", "Anime", "vortexanime/trending", supportsGenre = true),
        CatalogDef("movie", "vortex.bollywood", "Bollywood", "discover/movie", mapOf("with_original_language" to "hi", "sort_by" to "popularity.desc")),
        CatalogDef("movie", "vortex.hollywood", "Hollywood", "discover/movie", mapOf("with_original_language" to "en", "sort_by" to "popularity.desc")),
        CatalogDef("series", "vortex.cartoons", "Cartoons", "discover/tv", mapOf("with_genres" to "16,10751", "sort_by" to "popularity.desc")),
        CatalogDef("movie", "vortex.drama", "Drama", "discover/movie", mapOf("with_genres" to "18", "sort_by" to "popularity.desc")),
        CatalogDef("movie", "vortex.now_playing", "Now Playing", "movie/now_playing"),
        CatalogDef("movie", "vortex.top_rated", "Top Rated", "movie/top_rated", supportsGenre = true),
        CatalogDef("series", "vortex.top_rated", "Top Rated", "tv/top_rated", supportsGenre = true),
        CatalogDef("anime", "vortex.anime_popular", "Popular Anime", "vortexanime/popular", supportsGenre = true),
        CatalogDef("anime", "vortex.anime_upcoming", "Coming Next · ${seasonLabel(nextAnimeSeason)}", "vortexanime/upcoming"),
        CatalogDef("anime", "vortex.anime_top_rated", "Top Rated Anime", "vortexanime/top_rated", supportsGenre = true),
        CatalogDef("anime", "vortex.anime_movies", "Anime Movies", "vortexanime/movies"),
        CatalogDef("movie", "vortex.search", "Movies", "search/movie", isSearch = true),
        CatalogDef("series", "vortex.search", "TV Shows", "search/tv", isSearch = true),
        CatalogDef("anime", "vortex.search", "Anime", "vortexanime/search", isSearch = true),
    )

    private fun manifest(): JsonObject = buildJsonObject {
        put("id", ADDON_ID)
        put("name", NAME)
        put("version", "1.0.0")
        put("description", "Movies, TV shows and anime from Vortex & VortexAnime.")
        putJsonArray("types") { add("movie"); add("series"); add("anime") }
        putJsonArray("idPrefixes") { add("tmdb:"); add("tt"); add("anilist:") }
        putJsonArray("resources") { add("catalog"); add("meta"); add("stream") }
        putJsonArray("catalogs") {
            catalogs.forEach { def ->
                addJsonObject {
                    put("type", def.type)
                    put("id", def.id)
                    put("name", def.name)
                    putJsonArray("extra") {
                        if (def.isSearch) {
                            addJsonObject { put("name", "search"); put("isRequired", true) }
                        } else {
                            if (def.supportsGenre) {
                                addJsonObject {
                                    put("name", "genre")
                                    putJsonArray("options") {
                                        if (def.path.startsWith("vortexanime/")) {
                                            VortexAnimeBackend.GENRES.forEach { add(it) }
                                        } else {
                                            CinemetaApi.genresFor(def.type).forEach { add(it) }
                                        }
                                    }
                                }
                            }
                            addJsonObject { put("name", "skip") }
                        }
                    }
                }
            }
        }
    }

    // ---- Catalogs ---------------------------------------------------------------------

    private suspend fun catalog(type: String, id: String, extra: Map<String, String>): JsonObject {
        val def = catalogs.firstOrNull { it.type == type && it.id == id }
            ?: error("Unknown Vortex catalog $type/$id")
        val skip = extra["skip"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val genreName = extra["genre"]
        val search = extra["search"]?.trim().orEmpty()
        if (def.isSearch && search.isBlank()) return buildJsonObject { putJsonArray("metas") {} }
        if (def.id == FOR_YOU_CATALOG_ID) return forYouCatalog(type, skip)
        if (def.path.startsWith("vortexanime/")) {
            return VortexAnimeBackend.catalog(
                catalogId = def.id,
                skip = skip,
                genre = genreName,
                search = search,
            )
        }

        val isTop10 = def.id == TOP10_CATALOG_ID
        if (isTop10 && skip > 0) return buildJsonObject { putJsonArray("metas") {} }

        val cinemetaType = CinemetaApi.normalizeType(type)
        if (genreName != null && !def.isSearch) {
            val hasKey = com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi.hasPersonalKey()
            val tmdbTag = if (hasKey) {
                "t${com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi.personalApiKey().hashCode()}"
            } else {
                "c"
            }
            val sourceKey = "$cinemetaType|${def.id}|${genreName.trim().lowercase()}|$tmdbTag"
            ensureGenreSourceListener()
            val lockedSource = kotlinx.atomicfu.locks.synchronized(genreSourceLock) {
                genreCatalogSources[sourceKey]
            }
            val shouldTryTmdb = when {
                !hasKey -> false
                skip <= 0 -> true
                lockedSource == true -> true
                lockedSource == false -> false
                else -> true
            }
            if (shouldTryTmdb) {
                val tmdbPage = com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi.tmdbPageForSkip(skip)
                val sortBy = if (def.id == "vortex.top_rated") "vote_average.desc" else "popularity.desc"
                val minVotes = if (def.id == "vortex.top_rated") 200 else 50
                val tmdbItems = com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi.discoverByGenre(
                    genreName = genreName,
                    type = cinemetaType,
                    page = tmdbPage,
                    sortBy = sortBy,
                    minVoteCount = minVotes,
                ).distinctBy { it.id.lowercase() }
                if (tmdbItems.isNotEmpty()) {
                    if (skip <= 0) recordGenreSource(sourceKey, true)
                    return buildJsonObject {
                        putJsonArray("metas") {
                            tmdbItems.forEach { item ->
                                add(
                                    buildJsonObject {
                                        put("id", item.id)
                                        if (item.id.startsWith("tt", ignoreCase = true)) {
                                            put("imdb_id", item.id)
                                        }
                                        put("type", cinemetaType)
                                        put("name", item.name)
                                        item.poster?.let { put("poster", it) }
                                        item.banner?.let { put("background", it) }
                                        item.logo?.let { put("logo", it) }
                                        item.description?.let { put("description", it) }
                                        item.releaseInfo?.let { put("releaseInfo", it) }
                                        item.rawReleaseDate?.let { put("released", it) }
                                        item.imdbRating?.let { put("imdbRating", it) }
                                        item.language?.let { put("language", it) }
                                        if (item.genres.isNotEmpty()) {
                                            putJsonArray("genres") {
                                                item.genres.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                } else if (skip > 0 && lockedSource == true) {
                    // Never splice Cinemeta page N+1 onto a TMDB-started catalog.
                    return buildJsonObject { putJsonArray("metas") {} }
                } else if (skip <= 0) {
                    recordGenreSource(sourceKey, false)
                }
            }
        }
        val rawResults = when {
            def.isSearch -> CinemetaApi.catalog(cinemetaType, "top", search = search, skip = skip)
            genreName != null -> {
                val normalizedGenre = CinemetaApi.normalizeGenre(genreName, cinemetaType)
                val catalogId = if (def.id == "vortex.top_rated") "imdbRating" else "top"
                val items = CinemetaApi.catalog(cinemetaType, catalogId, genre = normalizedGenre, skip = skip)
                if (def.id == "vortex.top_rated") {
                    items.sortedByDescending { CinemetaApi.itemRatingDouble(it) ?: -1.0 }
                } else {
                    items
                }
            }
            def.id == TOP10_CATALOG_ID || def.id == "vortex.trending" || def.id == "vortex.popular" ->
                CinemetaApi.catalog(cinemetaType, "top", skip = skip)
            def.id == FEATURED_CATALOG_ID ->
                CinemetaApi.catalog(cinemetaType, "imdbRating", skip = skip)
            def.id == "vortex.top_rated" ->
                CinemetaApi.catalog(cinemetaType, "imdbRating", skip = skip)
                    .sortedByDescending { CinemetaApi.itemRatingDouble(it) ?: -1.0 }
            def.id == NEW_THIS_YEAR_CATALOG_ID || def.id == "vortex.now_playing" ->
                CinemetaApi.catalog(cinemetaType, "year", genre = currentYear.toString(), skip = skip)
            def.id == "vortex.drama" ->
                CinemetaApi.catalog(cinemetaType, "top", genre = "Drama", skip = skip)
            def.id == "vortex.cartoons" ->
                CinemetaApi.catalog(cinemetaType, "top", genre = "Animation", skip = skip)
            def.id == "vortex.bollywood" -> {
                val pools = coroutineScope {
                    listOf(
                        async { CinemetaApi.catalog(cinemetaType, "top", skip = skip) },
                        async { CinemetaApi.catalog(cinemetaType, "imdbRating", skip = skip) },
                    ).awaitAll().flatten()
                }
                pools.filter { CinemetaApi.itemCountry(it)?.contains("India", ignoreCase = true) == true }
            }
            def.id == "vortex.hollywood" -> {
                CinemetaApi.catalog(cinemetaType, "top", skip = skip).filter { item ->
                    val country = CinemetaApi.itemCountry(item) ?: return@filter true
                    country.contains("United States", ignoreCase = true) ||
                        country.contains("USA", ignoreCase = true) ||
                        country.contains("United Kingdom", ignoreCase = true) ||
                        country.contains("Canada", ignoreCase = true) ||
                        !country.contains("India", ignoreCase = true)
                }
            }
            else -> CinemetaApi.catalog(cinemetaType, "top", skip = skip)
        }

        val seen = mutableSetOf<String>()
        val excludeJapaneseAnime = def.id != "vortex.now_playing"
        var added = 0
        return buildJsonObject {
            putJsonArray("metas") {
                rawResults.forEach { item ->
                    if (isTop10 && added >= 10) return@forEach
                    val imdbId = CinemetaApi.itemImdbId(item) ?: return@forEach
                    if (!seen.add(imdbId)) return@forEach
                    if (excludeJapaneseAnime && CinemetaApi.isLikelyJapaneseAnime(item)) return@forEach
                    add(CinemetaApi.previewJson(item, cinemetaType))
                    added++
                }
            }
        }
    }

    private const val FOR_YOU_PAGE_SIZE = 40
    private val genreSourceLock = kotlinx.atomicfu.locks.SynchronizedObject()
    private val genreCatalogSources = LinkedHashMap<String, Boolean>()
    private var genreSourceListenerRegistered = false

    private fun ensureGenreSourceListener() {
        kotlinx.atomicfu.locks.synchronized(genreSourceLock) {
            if (!genreSourceListenerRegistered) {
                genreSourceListenerRegistered = true
                com.rajatsolankii.vortex.features.tmdb.TmdbSettingsRepository.registerKeyChangeListener {
                    kotlinx.atomicfu.locks.synchronized(genreSourceLock) { genreCatalogSources.clear() }
                }
            }
        }
    }

    private fun recordGenreSource(sourceKey: String, isTmdb: Boolean) {
        kotlinx.atomicfu.locks.synchronized(genreSourceLock) {
            if (genreCatalogSources.size > 64) {
                genreCatalogSources.remove(genreCatalogSources.keys.first())
            }
            genreCatalogSources[sourceKey] = isTmdb
        }
    }

    /** For You: titles recommended from the profile's taste picks, or popular when there are none. */
    private suspend fun forYouCatalog(type: String, skip: Int): JsonObject {
        val picks = com.rajatsolankii.vortex.features.taste.TasteRepository.snapshot().picks
        if (type == "anime") {
            if (picks.any { it.type == "anime" }) {
                val ranked = com.rajatsolankii.vortex.features.taste.TasteAnime.recommendedRaw(picks)
                if (ranked.isNotEmpty()) {
                    return buildJsonObject {
                        putJsonArray("metas") {
                            ranked.drop(skip).take(FOR_YOU_PAGE_SIZE).forEach { item ->
                                val id = item.int("id") ?: return@forEach
                                VortexAnimeBackend.rememberAniListSummary(item)
                                add(VortexAnimeBackend.aniListToPreviewJson(item, id))
                            }
                        }
                    }
                }
            }
            return VortexAnimeBackend.catalog(catalogId = "vortex.anime_season", skip = skip)
        }
        val cinemetaType = CinemetaApi.normalizeType(type)
        val ranked = if (picks.any { it.type == cinemetaType }) {
            com.rajatsolankii.vortex.features.taste.TasteTmdb.recommendedCinemeta(cinemetaType, picks)
        } else {
            CinemetaApi.catalog(cinemetaType, "top", skip = skip)
        }
        val slice = if (picks.any { it.type == cinemetaType }) ranked.drop(skip).take(FOR_YOU_PAGE_SIZE) else ranked
        return buildJsonObject {
            putJsonArray("metas") {
                slice.forEach { item ->
                    if (CinemetaApi.itemImdbId(item) == null || CinemetaApi.isLikelyJapaneseAnime(item)) return@forEach
                    add(CinemetaApi.previewJson(item, cinemetaType))
                }
            }
        }
    }

    internal fun isTmdbJapaneseAnime(item: JsonObject): Boolean {
        val genreIds = item.array("genre_ids").mapNotNull { (it as? JsonPrimitive)?.intOrNull }
        if (16 !in genreIds) return false
        val lang = item.string("original_language")?.trim()?.lowercase()
        val countries = item.array("origin_country")
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.uppercase() }
        return lang == "ja" || "JP" in countries
    }

    private fun previewMeta(item: JsonObject, type: String): JsonObject = buildJsonObject {
        val tmdbId = item.int("id")
        put("id", "tmdb:$tmdbId")
        put("type", type)
        put("name", item.string("title") ?: item.string("name") ?: "")
        VortexApi.image(item.string("poster_path"), "w342")?.let { put("poster", it) }
        VortexApi.image(item.string("backdrop_path"), "w780")?.let { put("background", it) }
        item.string("overview")?.takeIf(String::isNotBlank)?.let { put("description", it) }
        val date = item.string("release_date") ?: item.string("first_air_date")
        date?.take(4)?.takeIf { it.length == 4 }?.let { put("releaseInfo", it) }
        date?.takeIf(String::isNotBlank)?.let { put("released", "${it}T00:00:00.000Z") }
        item.rating()?.let { put("imdbRating", it) }
        val genreNames = genresFor(type)
        val genres = item.array("genre_ids").mapNotNull { (it as? JsonPrimitive)?.intOrNull?.let(genreNames::get) }
        if (genres.isNotEmpty()) putJsonArray("genres") { genres.forEach { add(it) } }
    }

    // ---- Meta -------------------------------------------------------------------------

    private suspend fun meta(type: String, id: String): JsonObject {
        if (VortexAnimeBackend.isAnilistId(id)) {
            return VortexAnimeBackend.meta(id)
        }
        val cinemetaType = CinemetaApi.normalizeType(type)
        val base = id.substringBefore(':')
        val imdbId = when {
            base.startsWith("tt", ignoreCase = true) -> base
            base == "tmdb" -> {
                val tmdbId = id.split(':').getOrNull(1)?.toIntOrNull()
                    ?: error("Invalid TMDB id: $id")
                CinemetaApi.cachedImdbIdForTmdbId(tmdbId, cinemetaType)
                    ?: TmdbService.tmdbToImdb(tmdbId, cinemetaType)
                    ?: error("No IMDb match in Cinemeta for $id")
            }
            else -> {
                val tmdbId = base.toIntOrNull() ?: error("Unsupported id: $id")
                CinemetaApi.cachedImdbIdForTmdbId(tmdbId, cinemetaType)
                    ?: TmdbService.tmdbToImdb(tmdbId, cinemetaType)
                    ?: error("No IMDb match in Cinemeta for $id")
            }
        }
        val raw = CinemetaApi.meta(cinemetaType, imdbId)
            ?: error("Cinemeta metadata unavailable for $cinemetaType/$imdbId")
        val similar = CinemetaApi.similarTitles(
            type = cinemetaType,
            excludeImdbId = imdbId,
            genres = CinemetaApi.itemGenres(raw),
            limit = 12,
        )
        return CinemetaApi.normalizeMetaResponse(raw, cinemetaType, requestedId = imdbId, moreLikeThis = similar)
    }

    fun instantStreamsFor(
        type: String?,
        videoId: String?,
        parentMetaId: String?,
        season: Int?,
        episode: Int?,
        embedUrlHint: String? = null,
    ): List<StreamItem> {
        VortexAnimeBackend.parseAnilistTarget(
            videoId = videoId,
            parentMetaId = parentMetaId,
            episode = episode,
        )?.let { target ->
            return VortexAnimeBackend.instantStreamsFor(target.anilistId, target.episode)
        }
        val mediaType = type.orEmpty().ifBlank { if (season != null && episode != null) "series" else "movie" }
        val isSeries = mediaType.equals("series", true) || mediaType.equals("tv", true)
        val directTarget = videoId?.let { VortexServers.targetFromVideoId(it, mediaType) }
            ?: parentMetaId?.let { VortexServers.targetFromVideoId(it, mediaType) }?.let { base ->
                if (isSeries && season != null && episode != null) {
                    base.copy(season = season, episode = episode)
                } else {
                    base
                }
            }
            ?: embedUrlHint?.let(VortexServers::targetForUrl)?.let { base ->
                if (isSeries && season != null && episode != null) {
                    base.copy(season = season, episode = episode)
                } else {
                    base
                }
            }
            ?: return emptyList()
        return VortexServers.sourcesFor(directTarget).map { source ->
            val note = if (source.server.recommendedForAnime) "Direct · Fast HD stream" else "Direct · Reliable mirror"
            StreamItem(
                name = source.server.displayName,
                title = source.server.displayName,
                description = note,
                url = source.url,
                addonName = NAME,
                addonId = ADDON_ID,
                behaviorHints = StreamBehaviorHints(
                    bingeGroup = "vortex-${source.server.name.lowercase()}",
                ),
            )
        }
    }

    // ---- Streams ----------------------------------------------------------------------

    private suspend fun streams(type: String, id: String): JsonObject {
        if (VortexAnimeBackend.isAnilistId(id)) {
            return VortexAnimeBackend.streams(id)
        }
        val parts = id.split(':')
        val tmdbId = resolveTmdbId(id, type) ?: return buildJsonObject { putJsonArray("streams") {} }
        val isSeries = type == "series"
        val episodeParts = if (parts.first() == "tmdb") parts.drop(2) else parts.drop(1)
        val target = VortexEmbedTarget(
            tmdbId = tmdbId,
            isSeries = isSeries,
            season = episodeParts.getOrNull(0)?.toIntOrNull() ?: 1,
            episode = episodeParts.getOrNull(1)?.toIntOrNull() ?: 1,
        )
        return buildJsonObject {
            putJsonArray("streams") {
                VortexServers.sourcesFor(target).forEach { source ->
                    addJsonObject {
                        put("name", source.server.displayName)
                        put("title", source.server.displayName)
                        val note = if (source.server.recommendedForAnime) "Direct extract · best for anime" else "Direct extract · web fallback"
                        put("description", "${source.server.displayName}\n$note")
                        put("url", source.url)
                        putJsonObject("behaviorHints") {
                            put("bingeGroup", "vortex-${source.server.name.lowercase()}")
                        }
                    }
                }
            }
        }
    }

    // ---- Helpers ----------------------------------------------------------------------

    private suspend fun resolveTmdbId(id: String, type: String): Int? {
        val parts = id.split(':')
        return when {
            parts.first() == "tmdb" -> parts.getOrNull(1)?.toIntOrNull()
            parts.first().startsWith("tt", ignoreCase = true) ->
                CinemetaApi.resolveTmdbIdFromImdb(parts.first(), type)
                    ?: TmdbService.ensureTmdbId(parts.first(), type)?.toIntOrNull()
            else -> parts.first().toIntOrNull()
        }
    }

    private fun parseExtra(segment: String?): Map<String, String> =
        segment.orEmpty().split('&').mapNotNull { pair ->
            val key = pair.substringBefore('=', "").takeIf(String::isNotBlank) ?: return@mapNotNull null
            key to pair.substringAfter('=').percentDecode()
        }.toMap()

    private fun genresFor(type: String): Map<Int, String> = TmdbGenres.forType(type)
}

private fun JsonObject.string(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull

private fun JsonObject.double(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull

private fun JsonObject.boolean(name: String): Boolean? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()

private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject

private fun JsonObject.array(name: String): List<JsonElement> = (this[name] as? JsonArray).orEmpty()

private fun JsonObject.rating(): String? =
    double("vote_average")?.takeIf { it > 0 }?.let { value ->
        val tenths = kotlin.math.round(value * 10).toInt()
        "${tenths / 10}.${tenths % 10}"
    }

internal fun String.percentDecode(): String {
    if ('%' !in this && '+' !in this) return this
    val bytes = ArrayList<Byte>(length)
    var index = 0
    while (index < length) {
        val char = this[index]
        when {
            char == '%' && index + 2 <= lastIndex -> {
                val value = substring(index + 1, index + 3).toIntOrNull(16)
                if (value != null) {
                    bytes.add(value.toByte()); index += 3; continue
                }
                bytes.add(char.code.toByte())
            }
            char == '+' -> bytes.add(' '.code.toByte())
            else -> char.toString().encodeToByteArray().forEach(bytes::add)
        }
        index++
    }
    return bytes.toByteArray().decodeToString()
}
