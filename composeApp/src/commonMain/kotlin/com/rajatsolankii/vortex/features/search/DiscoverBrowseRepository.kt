package com.rajatsolankii.vortex.features.search

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.core.time.CalendarMath
import com.rajatsolankii.vortex.features.home.HomeContentMode
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend
import com.rajatsolankii.vortex.features.manga.MangaOrder
import com.rajatsolankii.vortex.features.vortex.AnilumosAnimeBackend
import com.rajatsolankii.vortex.features.vortex.CinemetaApi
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
 * from Cinemeta v3; Anime comes from AniList, called straight from the device.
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
                when {
                    snapshot.mode.isManga -> mangaPage(snapshot, page)
                    snapshot.mode.isAnime -> animePage(snapshot, page)
                    else -> cinemetaPage(snapshot, page)
                }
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

    /** Searches AniList directly for the Manga section. */
    fun searchManga(query: String) {
        val trimmed = query.trim()
        searchJob?.cancel()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(animeQuery = "", animeResults = emptyList(), animeSearching = false) }
            return
        }
        _state.update { it.copy(animeQuery = trimmed, animeSearching = true) }
        searchJob = scope.launch {
            val results = runCatching {
                MangaDiscoveryBackend.discover(query = trimmed, page = 1, perPage = 30).items.map { it.toMetaPreview() }
            }.getOrDefault(emptyList())
            _state.update {
                if (it.animeQuery == trimmed) it.copy(animeResults = results, animeSearching = false) else it
            }
        }
    }

    private suspend fun mangaPage(state: DiscoverBrowseState, page: Int): List<MetaPreview> {
        val order = when (state.sort) {
            DiscoverSort.Popularity -> MangaOrder.POPULAR
            DiscoverSort.TopRated -> MangaOrder.TOP_RATED
            DiscoverSort.Newest -> MangaOrder.RECENT
        }
        return MangaDiscoveryBackend.discover(
            genre = state.genre,
            order = order,
            page = page,
            perPage = 30,
            year = state.year,
        ).items.map { it.toMetaPreview() }
    }

    /** A random title for "Surprise me": from the current grid, or a random popular page. */
    suspend fun surprise(mode: HomeContentMode): MetaPreview? {
        val current = _state.value.takeIf { it.mode == mode }?.items.orEmpty()
        if (current.size >= 10) return current.random()
        val page = (1..10).random()
        val items = runCatching {
            when {
                mode.isManga -> MangaDiscoveryBackend.discover(order = MangaOrder.POPULAR, page = page, perPage = 24).items.map { it.toMetaPreview() }
                mode.isAnime -> aniListPage(search = null, genre = null, sort = listOf("POPULARITY_DESC"), year = null, page = page)
                else -> cinemetaPage(DiscoverBrowseState(mode = mode), page)
            }
        }.getOrDefault(emptyList())
        return items.randomOrNull()
    }

    // ---- Cinemeta -----------------------------------------------------------------------

    private suspend fun cinemetaPage(state: DiscoverBrowseState, page: Int): List<MetaPreview> {
        val isSeries = state.mode == HomeContentMode.Series
        val type = if (isSeries) "series" else "movie"
        val skip = (page - 1) * CinemetaApi.PAGE_SIZE
        val normalizedGenre = CinemetaApi.normalizeGenre(state.genre, type)
        val (catalogId, genreParam) = when (state.sort) {
            DiscoverSort.Popularity -> "top" to normalizedGenre
            DiscoverSort.TopRated -> "imdbRating" to normalizedGenre
            DiscoverSort.Newest -> "year" to (state.year?.toString() ?: CalendarMath.currentYear().toString())
        }
        val raw = CinemetaApi.catalogOrThrow(type = type, catalogId = catalogId, genre = genreParam, skip = skip)
        val filtered = raw.filter { item ->
            if (CinemetaApi.isLikelyJapaneseAnime(item)) return@filter false
            if (state.sort == DiscoverSort.Newest && normalizedGenre != null) {
                if (CinemetaApi.itemGenres(item).none { it.equals(normalizedGenre, ignoreCase = true) }) {
                    return@filter false
                }
            }
            if (state.sort != DiscoverSort.Newest && state.year != null) {
                val releaseYear = item.str("releaseInfo")?.take(4)?.toIntOrNull()
                    ?: item.str("year")?.take(4)?.toIntOrNull()
                    ?: item.str("released")?.take(4)?.toIntOrNull()
                if (releaseYear != state.year) return@filter false
            }
            true
        }
        val ordered = if (state.sort == DiscoverSort.TopRated) {
            filtered.sortedByDescending { CinemetaApi.itemRatingDouble(it) ?: -1.0 }
        } else {
            filtered
        }
        return ordered.mapNotNull { CinemetaApi.toMetaPreview(it, type) }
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
