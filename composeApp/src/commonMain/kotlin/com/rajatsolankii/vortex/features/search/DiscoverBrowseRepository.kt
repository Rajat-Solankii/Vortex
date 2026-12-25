package com.rajatsolankii.vortex.features.search

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.core.time.CalendarMath
import com.rajatsolankii.vortex.features.home.HomeContentMode
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.vortex.AnilumosAnimeBackend
import com.rajatsolankii.vortex.features.vortex.TmdbGenres
import com.rajatsolankii.vortex.features.vortex.VortexApi
import com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.round

enum class DiscoverSort { Popularity, TopRated, Newest }

data class DiscoverBrowseState(
    val mode: HomeContentMode = HomeContentMode.Movies,
    val genre: String? = null,
    val sort: DiscoverSort = DiscoverSort.Popularity,
    val year: Int? = null,
    val items: List<MetaPreview> = emptyList(),
    val isLoading: Boolean = false,
    val canLoadMore: Boolean = true,
    val failed: Boolean = false,
    /** AniList search results while the Anime section has a query. */
    val animeQuery: String = "",
    val animeResults: List<MetaPreview> = emptyList(),
    val animeSearching: Boolean = false,
)

/**
 * Backs the Discover page: a filterable grid for the current Home mode. Movies and Series come
 * from TMDB; Anime comes from AniList, called straight from the device.
 */
object DiscoverBrowseRepository {
    private val log = Logger.withTag("DiscoverBrowse")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(DiscoverBrowseState())
    val state: StateFlow<DiscoverBrowseState> = _state.asStateFlow()
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var nextPage = 1
    private val animePageCache = LinkedHashMap<String, List<MetaPreview>>()
    private val maxAnimeCacheEntries = 24

    fun ensureFor(mode: HomeContentMode) {
        val current = _state.value
        if (current.mode == mode && (current.items.isNotEmpty() || current.isLoading)) return
        _state.value = DiscoverBrowseState(mode = mode)
        reload()
    }

    fun selectGenre(genre: String?) {
        val normalized = if (_state.value.genre == genre) null else genre
        _state.update { it.copy(genre = normalized) }
        reload()
    }

    fun selectSort(sort: DiscoverSort) {
        if (_state.value.sort == sort) return
        _state.update { it.copy(sort = sort) }
        reload()
    }

    fun selectYear(year: Int?) {
        if (_state.value.year == year) return
        _state.update { it.copy(year = year) }
        reload()
    }

    fun retry() = reload()

    fun loadMore() {
        val current = _state.value
        if (current.isLoading || !current.canLoadMore) return
        loadPage(append = true)
    }

    private fun reload() {
        nextPage = 1
        _state.update { it.copy(items = emptyList(), canLoadMore = true, failed = false) }
        loadPage(append = false)
    }

    private fun loadPage(append: Boolean) {
        loadJob?.cancel()
        val snapshot = _state.value
        val page = nextPage
        _state.update { it.copy(isLoading = true, failed = false) }
        loadJob = scope.launch {
            val result = runCatching {
                if (snapshot.mode.isAnime) animePage(snapshot, page) else tmdbPage(snapshot, page)
            }.onFailure { log.w { "Discover page $page failed: ${it.message}" } }
            val items = result.getOrNull()
            if (items == null) {
                _state.update { it.copy(isLoading = false, failed = !append) }
                return@launch
            }
            nextPage = page + 1
            _state.update { state ->
                val merged = if (append) (state.items + items).distinctBy { it.id } else items
                state.copy(items = merged, isLoading = false, canLoadMore = items.isNotEmpty() && page < 30)
            }
        }
    }

    /** Searches AniList directly for the Anime section. */
    fun searchAnime(query: String) {
        val trimmed = query.trim()
        searchJob?.cancel()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(animeQuery = "", animeResults = emptyList(), animeSearching = false) }
            return
        }
        _state.update { it.copy(animeQuery = trimmed, animeSearching = true) }
        searchJob = scope.launch {
            val results = runCatching {
                aniListPage(search = trimmed, genre = null, sort = listOf("SEARCH_MATCH"), year = null, page = 1)
            }.getOrDefault(emptyList())
            _state.update {
                if (it.animeQuery == trimmed) it.copy(animeResults = results, animeSearching = false) else it
            }
        }
    }

    /** A random title for "Surprise me": from the current grid, or a random popular page. */
    suspend fun surprise(mode: HomeContentMode): MetaPreview? {
        val current = _state.value.takeIf { it.mode == mode }?.items.orEmpty()
        if (current.size >= 10) return current.random()
        val page = (1..10).random()
        val items = runCatching {
            if (mode.isAnime) {
                aniListPage(search = null, genre = null, sort = listOf("POPULARITY_DESC"), year = null, page = page)
            } else {
                tmdbPage(DiscoverBrowseState(mode = mode), page)
            }
        }.getOrDefault(emptyList())
        return items.randomOrNull()
    }

    // ---- TMDB ---------------------------------------------------------------------------

    private suspend fun tmdbPage(state: DiscoverBrowseState, page: Int): List<MetaPreview> {
        val isSeries = state.mode == HomeContentMode.Series
        val type = if (isSeries) "series" else "movie"
        val query = buildMap {
            put("page", page.toString())
            put("include_adult", "false")
            put(
                "sort_by",
                when (state.sort) {
                    DiscoverSort.Popularity -> "popularity.desc"
                    DiscoverSort.TopRated -> "vote_average.desc"
                    DiscoverSort.Newest -> if (isSeries) "first_air_date.desc" else "primary_release_date.desc"
                },
            )
            when (state.sort) {
                DiscoverSort.TopRated -> put("vote_count.gte", "300")
                DiscoverSort.Newest -> {
                    put("vote_count.gte", "20")
                    val today = CalendarMath.today().isoString()
                    put(if (isSeries) "first_air_date.lte" else "primary_release_date.lte", today)
                }
                DiscoverSort.Popularity -> put("vote_count.gte", "20")
            }
            state.genre?.let { TmdbGenres.idFor(type, it) }?.let { put("with_genres", it.toString()) }
            state.year?.let { put(if (isSeries) "first_air_date_year" else "primary_release_year", it.toString()) }
        }
        val response = VortexApi.tmdb(if (isSeries) "discover/tv" else "discover/movie", query)
        val genreNames = TmdbGenres.forType(type)
        return (response["results"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            if (VortexBuiltinAddon.isTmdbJapaneseAnime(item)) return@mapNotNull null
            val id = item.int("id") ?: return@mapNotNull null
            val poster = VortexApi.image(item.str("poster_path"), "w342") ?: return@mapNotNull null
            val date = item.str("release_date") ?: item.str("first_air_date")
            MetaPreview(
                id = "tmdb:$id",
                type = type,
                name = item.str("title") ?: item.str("name") ?: return@mapNotNull null,
                poster = poster,
                banner = VortexApi.image(item.str("backdrop_path"), "w780"),
                description = item.str("overview"),
                releaseInfo = date?.take(4),
                rawReleaseDate = date,
                imdbRating = item.double("vote_average")?.takeIf { it > 0 }?.let { formatRating(it) },
                genres = (item["genre_ids"] as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.intOrNull?.let(genreNames::get) },
            )
        }
    }

    // ---- AniList ------------------------------------------------------------------------

    private suspend fun animePage(state: DiscoverBrowseState, page: Int): List<MetaPreview> {
        val sort = when (state.sort) {
            DiscoverSort.Popularity -> listOf("POPULARITY_DESC")
            DiscoverSort.TopRated -> listOf("SCORE_DESC", "POPULARITY_DESC")
            DiscoverSort.Newest -> listOf("START_DATE_DESC", "POPULARITY_DESC")
        }
        val cacheKey = "${state.genre.orEmpty()}|${state.sort.name}|${state.year ?: ""}|$page"
        animePageCache[cacheKey]?.let { return it }
        val loaded = aniListPage(
            search = null,
            genre = state.genre,
            sort = sort,
            year = state.year,
            page = page,
            onlyReleased = state.sort == DiscoverSort.Newest,
        )
        val ranked = if (state.genre != null && state.sort == DiscoverSort.Popularity) {
            val wanted = state.genre
            loaded.sortedBy { item ->
                when {
                    item.genres.firstOrNull().equals(wanted, ignoreCase = true) -> 0
                    item.genres.take(2).any { it.equals(wanted, ignoreCase = true) } -> 1
                    else -> 2
                }
            }
        } else {
            loaded
        }
        if (ranked.isNotEmpty()) {
            if (animePageCache.size >= maxAnimeCacheEntries) {
                animePageCache.remove(animePageCache.keys.first())
            }
            animePageCache[cacheKey] = ranked
        }
        return ranked
    }

    private suspend fun aniListPage(
        search: String?,
        genre: String?,
        sort: List<String>,
        year: Int?,
        page: Int,
        onlyReleased: Boolean = false,
    ): List<MetaPreview> {
        val gql = """
            query (${'$'}page: Int, ${'$'}search: String, ${'$'}genres: [String], ${'$'}sort: [MediaSort], ${'$'}seasonYear: Int, ${'$'}statusNot: MediaStatus) {
              Page(page: ${'$'}page, perPage: 30) {
                media(type: ANIME, search: ${'$'}search, genre_in: ${'$'}genres, sort: ${'$'}sort, seasonYear: ${'$'}seasonYear, status_not: ${'$'}statusNot, isAdult: false) {
                  id
                  format
                  episodes
                  title { romaji english userPreferred }
                  coverImage { extraLarge large }
                  bannerImage
                  seasonYear
                  startDate { year month day }
                  averageScore
                  genres
                  description(asHtml: false)
                }
              }
            }
        """.trimIndent()
        val variables = buildJsonObject {
            put("page", page)
            search?.let { put("search", it) }
            genre?.let { putJsonArray("genres") { add(it) } }
            putJsonArray("sort") { sort.forEach { add(it) } }
            year?.let { put("seasonYear", it) }
            if (onlyReleased) put("statusNot", "NOT_YET_RELEASED")
        }
        val root = AnilumosAnimeBackend.postAniList(gql, variables) ?: error("AniList unavailable")
        val media = ((root["data"] as? JsonObject)?.get("Page") as? JsonObject)?.get("media") as? JsonArray
        return media.orEmpty().mapNotNull { element -> (element as? JsonObject)?.toAnimePreview() }
    }

    private fun JsonObject.toAnimePreview(): MetaPreview? {
        val id = int("id") ?: return null
        val format = str("format")?.uppercase()
        val episodes = int("episodes")
        val title = this["title"] as? JsonObject
        val name = title?.str("english") ?: title?.str("userPreferred") ?: title?.str("romaji") ?: return null
        val cover = this["coverImage"] as? JsonObject
        val start = this["startDate"] as? JsonObject
        val year = int("seasonYear") ?: start?.int("year")
        return MetaPreview(
            id = "anilist:$id",
            type = if (format == "MOVIE" && (episodes == null || episodes <= 1)) "movie" else "series",
            name = name,
            poster = cover?.str("large") ?: cover?.str("extraLarge"),
            banner = str("bannerImage"),
            description = str("description")?.replace(Regex("<[^>]*>"), ""),
            releaseInfo = year?.toString(),
            imdbRating = int("averageScore")?.takeIf { it > 0 }?.let { formatRating(it / 10.0) },
            genres = (this["genres"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
        )
    }

    private fun formatRating(value: Double): String {
        val tenths = round(value * 10).toInt()
        return "${tenths / 10}.${tenths % 10}"
    }
}

private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull
private fun JsonObject.double(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull
