package com.rajatsolankii.vortex.features.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FiberNew
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.nuvio
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rajatsolankii.vortex.features.catalog.CatalogTarget
import com.rajatsolankii.vortex.features.catalog.fetchCatalogPage
import com.rajatsolankii.vortex.features.home.components.GenreChipRow
import com.rajatsolankii.vortex.features.home.components.HomeFeaturedSection
import com.rajatsolankii.vortex.features.home.components.HomeGenreTiles
import com.rajatsolankii.vortex.features.home.components.HomeGridSection
import com.rajatsolankii.vortex.features.home.components.HomeMosaicSection
import com.rajatsolankii.vortex.features.home.components.HomeTop10Section
import com.rajatsolankii.vortex.features.home.components.PosterRatingRow
import com.rajatsolankii.vortex.features.home.components.ShowcaseSectionHeader
import com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend
import com.rajatsolankii.vortex.features.settings.ContentFilterSettings
import com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi
import com.rajatsolankii.vortex.features.tmdb.TmdbSettingsRepository
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import com.rajatsolankii.vortex.features.vortex.CinemetaApi
import com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon
import com.rajatsolankii.vortex.generated.resources.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.stringResource

/** Genres offered as tiles and chips for a Home mode. */
internal fun homeGenresFor(mode: HomeContentMode): List<String> = when (mode) {
    HomeContentMode.Movies -> CinemetaApi.MOVIE_GENRES
    HomeContentMode.Series -> CinemetaApi.SERIES_GENRES
    HomeContentMode.Anime -> {
        if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()) {
            VortexAnimeBackend.GENRES.filterNot { it == "Ecchi" }
        } else {
            VortexAnimeBackend.GENRES
        }
    }
    HomeContentMode.Manga -> MangaDiscoveryBackend.GENRES
}

/** A catalog section that opens the full list of [genre] for [mode]. */
internal fun homeGenreSection(mode: HomeContentMode, genre: String): HomeCatalogSection {
    val contentType = mode.catalogType
    val catalogId = if (mode.isAnime) "vortex.anime_popular" else "vortex.popular"
    return HomeCatalogSection(
        key = "genre:${mode.key}:$genre",
        title = genre,
        subtitle = VortexBuiltinAddon.NAME,
        addonName = VortexBuiltinAddon.NAME,
        target = CatalogTarget.Addon(
            manifestUrl = VortexBuiltinAddon.MANIFEST_URL,
            contentType = contentType,
            catalogId = catalogId,
            genre = genre,
            supportsPagination = true,
        ),
        items = emptyList(),
        hasMore = true,
    )
}

/** In-memory cache of genre rows so scrolling Home does not refetch them. */
internal object HomeGenreRowCache {
    private val log = Logger.withTag("HomeGenreRow")
    private val lock = Mutex()
    private val syncLock = kotlinx.atomicfu.locks.SynchronizedObject()
    private val cache = LinkedHashMap<String, List<MetaPreview>>()

    init {
        TmdbSettingsRepository.registerKeyChangeListener {
            kotlinx.atomicfu.locks.synchronized(syncLock) { cache.clear() }
        }
        ContentFilterSettings.registerChangeListener {
            kotlinx.atomicfu.locks.synchronized(syncLock) { cache.clear() }
        }
    }

    private fun cacheKey(mode: HomeContentMode, genre: String): String {
        val tmdbTag = if (!mode.isAnime && !mode.isManga && DirectTmdbApi.hasPersonalKey()) {
            "t${DirectTmdbApi.personalApiKey().hashCode()}"
        } else {
            "c"
        }
        return "${mode.key}|$genre|$tmdbTag|${ContentFilterSettings.isHidingAdultContent()}"
    }

    fun peek(mode: HomeContentMode, genre: String): List<MetaPreview>? =
        kotlinx.atomicfu.locks.synchronized(syncLock) { cache[cacheKey(mode, genre)] }

    suspend fun items(mode: HomeContentMode, genre: String): List<MetaPreview> {
        val key = cacheKey(mode, genre)
        lock.withLock {
            kotlinx.atomicfu.locks.synchronized(syncLock) { cache[key] }
        }?.let { return it }
        val tmdbItems = if (!mode.isAnime && !mode.isManga && DirectTmdbApi.hasPersonalKey()) {
            runCatching {
                DirectTmdbApi.discoverByGenre(genre, mode.catalogType).take(18)
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                log.w { "Direct TMDB genre row failed for $key: ${err.message}" }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val items = (if (tmdbItems.isNotEmpty()) {
            tmdbItems
        } else {
            val section = homeGenreSection(mode, genre)
            val target = section.target as CatalogTarget.Addon
            runCatching {
                fetchCatalogPage(
                    manifestUrl = target.manifestUrl,
                    type = target.contentType,
                    catalogId = target.catalogId,
                    genre = genre,
                    maxItems = 18,
                ).items
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                log.w { "Genre row failed for $key: ${err.message}" }
            }.getOrDefault(emptyList())
        }).distinctBy { it.id.lowercase() }
        if (items.isNotEmpty()) {
            lock.withLock {
                kotlinx.atomicfu.locks.synchronized(syncLock) {
                    if (cache.size > 40) cache.remove(cache.keys.first())
                    cache[key] = items
                }
            }
        }
        return items
    }
}

internal fun LazyListScope.homeGenreTilesItem(
    mode: HomeContentMode,
    sectionPadding: Dp,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
) {
    item(key = "home_genre_tiles_${mode.key}", contentType = "genre_tiles") {
        Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 22.dp)) {
            HomeGenreTiles(
                genres = homeGenresFor(mode),
                sectionPadding = sectionPadding,
                onGenreClick = { genre -> onCatalogClick?.invoke(homeGenreSection(mode, genre)) },
            )
        }
    }
}

/**
 * Draws a Home row in its showcase style when its catalog has one (For You mosaic,
 * Top 10, Featured cards, grids). Returns false for rows that keep the standard shelf.
 */
@Composable
internal fun HomeShowcaseRow(
    section: HomeCatalogSection,
    sectionPadding: Dp,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
): Boolean {
    val catalogId = section.catalogIdOrNull() ?: return false
    val click: (MetaPreview) -> Unit = { onPosterClick?.invoke(it) }
    val showMore: (() -> Unit)? = onCatalogClick?.let { open -> { open(section) } }
    val bottom = Modifier.padding(bottom = 26.dp)
    when (catalogId) {
        VortexBuiltinAddon.FOR_YOU_CATALOG_ID -> HomeMosaicSection(
            section = section,
            sectionPadding = sectionPadding,
            title = section.modeTitle(),
            subtitle = stringResource(Res.string.home_for_you_subtitle),
            icon = Icons.Rounded.AutoAwesome,
            onPosterClick = click,
            onShowMore = showMore,
            modifier = bottom,
        )
        "vortex.anime_popular" -> HomeMosaicSection(
            section = section,
            sectionPadding = sectionPadding,
            title = section.modeTitle(),
            subtitle = null,
            icon = Icons.Rounded.EmojiEvents,
            onPosterClick = click,
            onShowMore = showMore,
            modifier = bottom,
        )
        VortexBuiltinAddon.TOP10_CATALOG_ID, "vortex.anime" -> HomeTop10Section(
            section = section,
            sectionPadding = sectionPadding,
            title = section.modeTitle(),
            onPosterClick = click,
            modifier = bottom,
        )
        VortexBuiltinAddon.FEATURED_CATALOG_ID, "vortex.anime_season" -> HomeFeaturedSection(
            section = section,
            sectionPadding = sectionPadding,
            title = section.modeTitle(),
            icon = if (catalogId == "vortex.anime_season") Icons.Rounded.CalendarMonth else Icons.Rounded.Star,
            onPosterClick = click,
            modifier = bottom,
        )
        VortexBuiltinAddon.NEW_THIS_YEAR_CATALOG_ID, "vortex.anime_airing" -> HomeGridSection(
            section = section,
            sectionPadding = sectionPadding,
            title = section.modeTitle(),
            icon = if (catalogId == "vortex.anime_airing") Icons.Rounded.NewReleases else Icons.Rounded.FiberNew,
            onPosterClick = click,
            onShowMore = showMore,
            modifier = bottom,
        )
        "vortex.anime_movies" -> HomeGridSection(
            section = section,
            sectionPadding = sectionPadding,
            title = section.modeTitle(),
            icon = Icons.Rounded.LocalMovies,
            onPosterClick = click,
            onShowMore = showMore,
            modifier = bottom,
            rows = 1,
        )
        "vortex.trending" -> HomeGridSection(
            section = section,
            sectionPadding = sectionPadding,
            title = section.modeTitle(),
            icon = Icons.Rounded.TrendingUp,
            onPosterClick = click,
            onShowMore = showMore,
            modifier = bottom,
        )
        else -> return false
    }
    return true
}

/** "Browse by genre": genre chips with the selected genre's titles below. */
internal fun LazyListScope.homeBrowseByGenreItem(
    mode: HomeContentMode,
    preferredGenres: List<String>,
    sectionPadding: Dp,
    onPosterClick: ((MetaPreview) -> Unit)?,
    listState: LazyListState? = null,
) {
    item(key = "home_browse_genre_${mode.key}", contentType = "browse_genre") {
        val genres = (preferredGenres + homeGenresFor(mode)).distinct()
        val tmdbState by remember { TmdbSettingsRepository.uiState }.collectAsStateWithLifecycle()
        var selected by rememberSaveable(mode) { mutableStateOf(genres.firstOrNull()) }
        var retryKey by rememberSaveable(mode) { mutableIntStateOf(0) }
        val activeGenre = selected?.takeIf { it in genres } ?: genres.firstOrNull()
        val cached = activeGenre?.let { HomeGenreRowCache.peek(mode, it) }
        val items by produceState<List<MetaPreview>?>(cached, mode, activeGenre, retryKey, tmdbState.apiKey) {
            val g = activeGenre ?: run { value = emptyList(); return@produceState }
            if (retryKey == 0) {
                HomeGenreRowCache.peek(mode, g)?.let {
                    value = it
                    return@produceState
                }
            }
            if (listState != null && listState.isScrollInProgress) {
                snapshotFlow { listState.isScrollInProgress }.first { !it }
            }
            value = HomeGenreRowCache.items(mode, g)
        }
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 26.dp)) {
            ShowcaseSectionHeader(
                title = stringResource(Res.string.home_browse_by_genre),
                icon = Icons.Rounded.Category,
                modifier = Modifier.padding(horizontal = sectionPadding),
            )
            Spacer(Modifier.height(12.dp))
            GenreChipRow(
                genres = genres,
                selected = activeGenre,
                sectionPadding = sectionPadding,
                onSelect = {
                    selected = it
                    retryKey = 0
                },
            )
            Spacer(Modifier.height(12.dp))
            val loaded = items
            when {
                loaded == null -> Box(
                    modifier = Modifier.fillMaxWidth().height(210.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    NuvioLoadingIndicator()
                }
                loaded.isEmpty() -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .padding(horizontal = sectionPadding)
                        .clickable { retryKey++ },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(Res.string.taste_load_failed),
                        color = MaterialTheme.nuvio.colors.textSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { retryKey++ }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(Res.string.action_retry))
                    }
                }
                else -> PosterRatingRow(
                    items = loaded,
                    sectionPadding = sectionPadding,
                    onPosterClick = { onPosterClick?.invoke(it) },
                )
            }
        }
    }
}

/** The viewer's own genre rows (Settings → Customize genre rows, or taste-picked anime genres). */
internal fun LazyListScope.homeGenreRowItems(
    mode: HomeContentMode,
    genres: List<String>,
    sectionPadding: Dp,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
    listState: LazyListState? = null,
) {
    if (genres.isEmpty()) return
    genres.forEach { genre ->
        item(key = "home_genre_row_${mode.key}_$genre", contentType = "genre_row") {
            val tmdbState by remember { TmdbSettingsRepository.uiState }.collectAsStateWithLifecycle()
            val cached = HomeGenreRowCache.peek(mode, genre)
            val items by produceState<List<MetaPreview>?>(cached, mode, genre, tmdbState.apiKey) {
                if (cached != null) return@produceState
                if (listState != null && listState.isScrollInProgress) {
                    snapshotFlow { listState.isScrollInProgress }.first { !it }
                }
                value = HomeGenreRowCache.items(mode, genre)
            }
            val loaded = items ?: return@item
            if (loaded.isEmpty()) return@item
            val section = homeGenreSection(mode, genre).copy(items = loaded)
            com.rajatsolankii.vortex.features.home.components.HomeCatalogRowSection(
                section = section,
                modifier = Modifier.padding(bottom = 12.dp),
                sectionPadding = sectionPadding,
                onViewAllClick = onCatalogClick?.let { open -> { open(homeGenreSection(mode, genre)) } },
                onPosterClick = onPosterClick,
            )
        }
    }
}
