package com.rajatsolankii.vortex.features.mood

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.features.details.NextAiringEpisode
import com.rajatsolankii.vortex.features.details.formatNextAiringEpisode
import com.rajatsolankii.vortex.features.home.HomeContentMode
import com.rajatsolankii.vortex.features.home.HomeContentModeRepository
import com.rajatsolankii.vortex.features.library.LibraryRepository
import com.rajatsolankii.vortex.features.taste.TasteAnime
import com.rajatsolankii.vortex.features.taste.TasteRepository
import com.rajatsolankii.vortex.features.taste.TasteTmdb
import com.rajatsolankii.vortex.features.vortex.AnilumosAnimeBackend
import com.rajatsolankii.vortex.features.vortex.VortexApi
import com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon
import com.rajatsolankii.vortex.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.math.round

data class MoodDiscoveryUiState(
    val mode: HomeContentMode = HomeContentMode.Anime,
    val selectedSource: MoodSource = MoodSource.ANYTHING,
    val sources: List<MoodSource> = listOf(MoodSource.ANYTHING) + MoodSource.MOODS,
    val current: MoodDiscoveryCard? = null,
    val upNext: MoodDiscoveryCard? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val canUndo: Boolean = false,
)

/**
 * State & deck manager for AniLumos-style random swipe discovery across Movies, Series, and Anime.
 *
 * Designed for low data usage:
 * - Fetches 1 page at a time (20 TMDB or 25 AniList items).
 * - Uses `w342` TMDB posters & `large` AniList covers.
 * - Preloads only `upNext`'s poster (handled by the screen).
 * - "My List" reads straight from the in-memory `LibraryRepository` with zero network requests.
 */
object MoodDiscoveryRepository {
    private val log = Logger.withTag("MoodDiscovery")
    private val _uiState = MutableStateFlow(MoodDiscoveryUiState())
    val uiState: StateFlow<MoodDiscoveryUiState> = _uiState.asStateFlow()

    private var activeDeck: MoodDiscoveryDeck? = null
    private var activeDeckKey: String? = null
    private val undoStack = ArrayDeque<MoodDiscoveryCard>()
    private var lastSyncedHomeMode: HomeContentMode? = null
    private var lastTasteSignature: String? = null
    private const val MAX_UNDO = 12

    fun onTasteChanged() {
        lastTasteSignature = null
        activeDeck = null
        activeDeckKey = null
        undoStack.clear()
        _uiState.update { it.copy(current = null, upNext = null, canUndo = false) }
    }

    suspend fun ensureStarted() {
        HomeContentModeRepository.ensureLoaded()
        TasteRepository.ensureLoaded()
        val homeMode = HomeContentModeRepository.mode.value
        val tasteSig = TasteRepository.snapshot().picksSignature
        val currentState = _uiState.value
        val shouldSync = lastSyncedHomeMode != homeMode || lastTasteSignature != tasteSig
        if (shouldSync) {
            lastSyncedHomeMode = homeMode
            lastTasteSignature = tasteSig
            selectMode(homeMode)
            return
        }
        val availableSources = buildSources(currentState.mode)
        _uiState.update { it.copy(sources = availableSources) }
        if (currentState.current == null && !currentState.isLoading) {
            loadDeck(currentState.mode, currentState.selectedSource)
        }
    }

    suspend fun syncWithHomeMode(homeMode: HomeContentMode) {
        if (lastSyncedHomeMode == homeMode && _uiState.value.mode == homeMode && _uiState.value.current != null) return
        lastSyncedHomeMode = homeMode
        selectMode(homeMode)
    }

    suspend fun selectMode(mode: HomeContentMode) {
        val sources = buildSources(mode)
        val source = _uiState.value.selectedSource.takeIf { s -> sources.any { it.key == s.key } }
            ?: MoodSource.ANYTHING
        undoStack.clear()
        _uiState.update {
            it.copy(
                mode = mode,
                sources = sources,
                selectedSource = source,
                canUndo = false,
            )
        }
        loadDeck(mode, source)
    }

    suspend fun selectSource(source: MoodSource) {
        val mode = _uiState.value.mode
        undoStack.clear()
        _uiState.update {
            it.copy(
                selectedSource = source,
                canUndo = false,
            )
        }
        loadDeck(mode, source)
    }

    suspend fun skip() {
        val deck = activeDeck ?: run {
            loadDeck(_uiState.value.mode, _uiState.value.selectedSource)
            return
        }
        val previous = _uiState.value.current
        if (previous != null) {
            if (undoStack.size >= MAX_UNDO) undoStack.removeFirst()
            undoStack.addLast(previous)
        }
        _uiState.update { it.copy(isLoading = true, errorMessage = null, canUndo = undoStack.isNotEmpty()) }
        try {
            val next = deck.draw()
            if (next == null) {
                _uiState.update {
                    it.copy(
                        current = null,
                        upNext = null,
                        isLoading = false,
                        errorMessage = if (it.selectedSource.isMyList) {
                            "No titles in My List for this category yet."
                        } else {
                            "No suggestions found. Tap to retry."
                        },
                    )
                }
                return
            }
            val peek = deck.peekOrRefill()
            _uiState.update {
                it.copy(
                    current = next,
                    upNext = peek,
                    isLoading = false,
                    errorMessage = null,
                    canUndo = undoStack.isNotEmpty(),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            log.w { "Deck draw failed: ${err.message}" }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = "Couldn't load suggestions. Tap to retry.",
                )
            }
        }
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        _uiState.update {
            it.copy(
                upNext = it.current,
                current = previous,
                errorMessage = null,
                canUndo = undoStack.isNotEmpty(),
            )
        }
    }

    suspend fun retry() {
        loadDeck(_uiState.value.mode, _uiState.value.selectedSource)
    }

    private fun buildSources(mode: HomeContentMode): List<MoodSource> {
        val hasTasteForMode = TasteRepository.snapshot().picksOf(mode.catalogType).isNotEmpty()
        val hasLibraryForMode = libraryItemsFor(mode).isNotEmpty()
        return buildList {
            add(MoodSource.ANYTHING)
            if (hasTasteForMode) add(MoodSource.FOR_YOU)
            if (hasLibraryForMode) add(MoodSource.MY_LIST)
            addAll(MoodSource.MOODS)
        }
    }

    private fun libraryItemsFor(mode: HomeContentMode): List<MoodDiscoveryCard> {
        val items = LibraryRepository.uiState.value.items
        return items.filter { item ->
            val isAnime = AnilumosAnimeBackend.isAnilistId(item.id) ||
                item.mediaCategory.equals("anime", ignoreCase = true)
            when (mode) {
                HomeContentMode.Anime -> isAnime
                HomeContentMode.Series -> !isAnime && (item.type == "series" || item.type == "tv")
                HomeContentMode.Movies -> !isAnime && item.type == "movie"
            }
        }.map { item ->
            MoodDiscoveryCard(
                id = item.id,
                type = item.type,
                title = item.name,
                poster = item.poster,
                banner = item.banner,
                year = item.releaseInfo,
                rating = item.imdbRating,
                genres = item.genres,
                description = item.description,
                isAnime = AnilumosAnimeBackend.isAnilistId(item.id),
            )
        }
    }

    private fun watchedMetaIds(): Set<String> = runCatching {
        WatchProgressRepository.uiState.value.entries
            .map { it.parentMetaId }
            .toSet()
    }.getOrDefault(emptySet())

    private suspend fun loadDeck(mode: HomeContentMode, source: MoodSource) {
        val key = "${mode.key}:${source.key}"
        activeDeckKey = key
        val taste = TasteRepository.snapshot()
        lastTasteSignature = taste.picksSignature
        val modePicks = taste.picksOf(mode.catalogType)
        val hasTaste = modePicks.isNotEmpty()
        val pickedIds = modePicks.map { pick ->
            if (mode.isAnime) "anilist:${pick.tmdbId}" else "tmdb:${pick.tmdbId}"
        }.toSet()
        val watched = if (source.isMyList) emptySet() else watchedMetaIds()
        val excluded = if (source.isMyList) emptySet() else watched + pickedIds
        val deck = when {
            source.isMyList -> {
                val saved = libraryItemsFor(mode)
                MoodDiscoveryDeck(
                    fetchPage = { page -> if (page == 1) saved else emptyList() },
                    pageCount = 1,
                    skip = { false },
                )
            }
            source.isForYou -> {
                MoodDiscoveryDeck(
                    fetchPage = { page ->
                        if (page == 1) fetchTasteCards(mode, source = MoodSource.FOR_YOU, excludedIds = pickedIds)
                        else emptyList()
                    },
                    pageCount = 1,
                    skip = { it.id in excluded },
                )
            }
            mode.isAnime -> {
                MoodDiscoveryDeck(
                    fetchPage = { page ->
                        if (page == 1 && hasTaste) {
                            val tasteCards = fetchTasteCards(mode, source = source, excludedIds = pickedIds)
                            if (source.isAnything && tasteCards.size >= 10) {
                                tasteCards
                            } else {
                                val fallback = fetchAnimePage(source, 1)
                                blendTasteCards(tasteCards, fallback, pickedIds)
                            }
                        } else {
                            fetchAnimePage(source, page)
                        }
                    },
                    pageCount = if (source.isMood) 10 else 20,
                    skip = { it.id in excluded },
                    sparsePages = source.isMood,
                    prioritizeFirstPage = hasTaste,
                )
            }
            else -> {
                val isSeries = mode == HomeContentMode.Series
                MoodDiscoveryDeck(
                    fetchPage = { page ->
                        if (page == 1 && hasTaste) {
                            val tasteCards = fetchTasteCards(mode, source = source, excludedIds = pickedIds)
                            if (source.isAnything && tasteCards.size >= 10) {
                                tasteCards
                            } else {
                                val fallback = fetchTmdbPage(isSeries, source, 1)
                                blendTasteCards(tasteCards, fallback, pickedIds)
                            }
                        } else {
                            fetchTmdbPage(isSeries, source, page)
                        }
                    },
                    pageCount = if (source.isMood) 10 else 18,
                    skip = { it.id in excluded },
                    sparsePages = source.isMood,
                    prioritizeFirstPage = hasTaste,
                )
            }
        }
        activeDeck = deck
        _uiState.update {
            it.copy(
                mode = mode,
                selectedSource = source,
                sources = buildSources(mode),
                current = null,
                upNext = null,
                isLoading = true,
                errorMessage = null,
            )
        }
        try {
            val first = deck.draw()
            if (activeDeckKey != key) return
            if (first == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (source.isMyList) {
                            "No titles in My List for this category yet."
                        } else {
                            "No suggestions found. Tap to retry."
                        },
                    )
                }
                return
            }
            val next = deck.peekOrRefill()
            if (activeDeckKey != key) return
            _uiState.update {
                it.copy(
                    current = first,
                    upNext = next,
                    isLoading = false,
                    errorMessage = null,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            if (activeDeckKey != key) return
            log.w { "Deck load failed for $key: ${err.message}" }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = "Couldn't load suggestions. Tap to retry.",
                )
            }
        }
    }

    private suspend fun fetchTasteCards(
        mode: HomeContentMode,
        source: MoodSource,
        excludedIds: Set<String>,
    ): List<MoodDiscoveryCard> {
        val picks = TasteRepository.snapshot().picks
        return if (mode.isAnime) {
            val moodGenre = source.anilistGenre
            TasteAnime.recommendedRaw(picks)
                .mapNotNull { m -> aniListMediaToCard(m, moodGenre) }
                .filterNot { it.id in excludedIds }
        } else {
            val isSeries = mode == HomeContentMode.Series
            val type = if (isSeries) "series" else "movie"
            val wantedGenreId = if (isSeries) source.tmdbTvGenreId else source.tmdbMovieGenreId
            val excludedGenreIds = if (source.isMood) {
                MoodPolicy.excludedTmdbGenres(source.key, isSeries)
                    ?.split(',')
                    ?.mapNotNull(String::toIntOrNull)
                    ?.toSet()
                    .orEmpty()
            } else {
                emptySet()
            }
            TasteTmdb.recommendedRaw(type, picks)
                .mapNotNull { obj ->
                    val genreIds = (obj["genre_ids"] as? JsonArray).orEmpty()
                        .mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                    if (wantedGenreId != null && wantedGenreId !in genreIds) return@mapNotNull null
                    if (excludedGenreIds.isNotEmpty() && genreIds.any { it in excludedGenreIds }) return@mapNotNull null
                    tmdbJsonToCard(obj, isSeries)
                }
                .filterNot { it.id in excludedIds }
        }
    }

    private suspend fun fetchAnimePage(source: MoodSource, page: Int): List<MoodDiscoveryCard> {
        val moodGenre = source.anilistGenre
        val excludedGenres = moodGenre?.let(MoodPolicy::excludedAnilistGenres).orEmpty()
        val gql = """
            query (${'$'}page: Int, ${'$'}genreIn: [String], ${'$'}genreNotIn: [String]) {
              Page(page: ${'$'}page, perPage: 25) {
                media(
                  type: ANIME,
                  isAdult: false,
                  sort: [POPULARITY_DESC],
                  averageScore_greater: 60,
                  genre_in: ${'$'}genreIn,
                  genre_not_in: ${'$'}genreNotIn,
                  status_in: [FINISHED, RELEASING]
                ) {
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
                }
              }
            }
        """.trimIndent()
        val variables = buildJsonObject {
            put("page", page)
            if (moodGenre != null) {
                put("genreIn", buildJsonArray { add(JsonPrimitive(moodGenre)) })
            }
            if (excludedGenres.isNotEmpty()) {
                put("genreNotIn", buildJsonArray { excludedGenres.forEach { add(JsonPrimitive(it)) } })
            }
        }
        val root = AnilumosAnimeBackend.postAniList(gql, variables) ?: return emptyList()
        val mediaList = (root["data"] as? JsonObject)
            ?.get("Page")?.let { it as? JsonObject }
            ?.get("media") as? JsonArray
            ?: return emptyList()

        return mediaList.mapNotNull { el ->
            val m = el as? JsonObject ?: return@mapNotNull null
            aniListMediaToCard(m, moodGenre)
        }
    }

    private fun aniListMediaToCard(m: JsonObject, moodGenre: String?): MoodDiscoveryCard? {
        val id = m.int("id")?.takeIf { it > 0 } ?: return null
        val genres = (m["genres"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val status = m.str("status")
        if (moodGenre != null && !MoodPolicy.matchesAnime(genres, status, moodGenre)) {
            return null
        }
        val titleObj = m["title"] as? JsonObject
        val title = titleObj?.str("english")
            ?: titleObj?.str("romaji")
            ?: titleObj?.str("userPreferred")
            ?: return null
        val poster = (m["coverImage"] as? JsonObject)?.str("large") ?: return null
        val format = m.str("format")?.uppercase()
        val isMovie = format == "MOVIE" && (m.int("episodes") ?: 1) <= 1
        val score = m.int("averageScore")?.takeIf { it > 0 }?.let { formatRating(it / 10.0) }
        val nextAirObj = m["nextAiringEpisode"] as? JsonObject
        val nextAirText = if (nextAirObj != null) {
            val ep = nextAirObj.int("episode")
            val at = nextAirObj.long("airingAt")
            if (ep != null && at != null) formatNextAiringEpisode(NextAiringEpisode(ep, at)) else null
        } else null

        return MoodDiscoveryCard(
            id = "anilist:$id",
            type = if (isMovie) "movie" else "series",
            title = title,
            poster = poster,
            banner = m.str("bannerImage") ?: poster,
            year = m.int("seasonYear")?.toString(),
            rating = score,
            genres = genres,
            description = cleanDescription(m.str("description")),
            nextAiringText = nextAirText,
            isAnime = true,
        )
    }

    private suspend fun fetchTmdbPage(isSeries: Boolean, source: MoodSource, page: Int): List<MoodDiscoveryCard> {
        val genreId = if (isSeries) source.tmdbTvGenreId else source.tmdbMovieGenreId
        val without = if (source.isMood) MoodPolicy.excludedTmdbGenres(source.key, isSeries) else null
        val params = buildMap {
            put("page", page.toString())
            put("include_adult", "false")
            put("sort_by", "popularity.desc")
            put("vote_count.gte", if (isSeries) "100" else "200")
            put("vote_average.gte", "6.2")
            if (genreId != null) put("with_genres", genreId.toString())
            if (without != null) put("without_genres", without)
        }
        val endpoint = if (isSeries) "discover/tv" else "discover/movie"
        val results = VortexApi.tmdb(endpoint, params)["results"] as? JsonArray ?: return emptyList()
        return results.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            tmdbJsonToCard(obj, isSeries)
        }
    }

    private fun tmdbJsonToCard(obj: JsonObject, isSeries: Boolean): MoodDiscoveryCard? {
        if (VortexBuiltinAddon.isTmdbJapaneseAnime(obj)) return null
        val id = obj.int("id")?.takeIf { it > 0 } ?: return null
        val title = (if (isSeries) obj.str("name") else obj.str("title")) ?: return null
        val poster = VortexApi.image(obj.str("poster_path"), "w342") ?: return null
        val date = if (isSeries) obj.str("first_air_date") else obj.str("release_date")
        val rating = obj.dbl("vote_average")?.takeIf { it > 0.0 }?.let(::formatRating)
        val genreIds = (obj["genre_ids"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.intOrNull }
        val genreMap = com.rajatsolankii.vortex.features.vortex.TmdbGenres.forType(if (isSeries) "series" else "movie")
        val genreNames = genreIds.mapNotNull { genreMap[it] }
        return MoodDiscoveryCard(
            id = "tmdb:$id",
            type = if (isSeries) "series" else "movie",
            title = title,
            poster = poster,
            banner = VortexApi.image(obj.str("backdrop_path"), "w780") ?: poster,
            year = date?.take(4),
            rating = rating,
            genres = genreNames,
            description = obj.str("overview"),
            isAnime = false,
        )
    }

    internal fun blendTasteCards(
        tasteCards: List<MoodDiscoveryCard>,
        fallbackCards: List<MoodDiscoveryCard>,
        excludedIds: Set<String> = emptySet(),
    ): List<MoodDiscoveryCard> {
        val seen = HashSet<String>(excludedIds)
        return buildList {
            tasteCards.forEach { card ->
                if (seen.add(card.id)) add(card)
            }
            fallbackCards.forEach { card ->
                if (seen.add(card.id)) add(card)
            }
        }
    }

    private fun cleanDescription(raw: String?): String? = raw
        ?.replace("<br>", "\n", ignoreCase = true)
        ?.replace("<br/>", "\n", ignoreCase = true)
        ?.replace(HTML_TAGS, "")
        ?.replace("&amp;", "&")
        ?.replace("&quot;", "\"")
        ?.replace("&#039;", "'")
        ?.trim()
        ?.takeIf(String::isNotEmpty)

    private fun formatRating(value: Double): String {
        val tenths = round(value * 10.0).toInt()
        return "${tenths / 10}.${tenths % 10}"
    }

    private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
    private fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.dbl(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.long(name: String): Long? = (this[name] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()

    private val HTML_TAGS = Regex("<[^>]+>")
}
