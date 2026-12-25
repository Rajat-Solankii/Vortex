package com.rajatsolankii.vortex.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajatsolankii.vortex.core.time.CalendarMath
import com.rajatsolankii.vortex.core.ui.NuvioDropdownChip
import com.rajatsolankii.vortex.core.ui.NuvioDropdownOption
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.home.HomeContentMode
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.home.components.ArtworkTile
import com.rajatsolankii.vortex.features.home.components.GenreTile
import com.rajatsolankii.vortex.features.home.components.HomeModeSwitcher
import com.rajatsolankii.vortex.features.home.components.ShowcaseSectionHeader
import com.rajatsolankii.vortex.features.home.homeGenresFor
import com.rajatsolankii.vortex.features.home.stableKey
import com.rajatsolankii.vortex.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** "Discover" title with the Surprise me button. */
@Composable
internal fun DiscoverTitleRow(onSurprise: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.nuvio.colors
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(Res.string.discover_title),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Black,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.accent)
                .clickable(onClick = onSurprise)
                .padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(Res.string.discover_surprise_me),
                color = colors.onAccent,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Centered 4-category switcher with a subtle hint guiding users to pick the right category. */
@Composable
internal fun DiscoverCategoryBar(
    mode: HomeContentMode,
    onModeSelected: (HomeContentMode) -> Unit,
    sectionPadding: Dp,
    compactLandscape: Boolean = false,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = sectionPadding, vertical = if (compactLandscape) 4.dp else 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 4.dp else 8.dp),
    ) {
        HomeModeSwitcher(
            mode = mode,
            onModeSelected = onModeSelected,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = colors.accent.copy(alpha = 0.85f),
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = "Select Movies, Series, Anime, or Manga for more relevant results.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                textAlign = TextAlign.Center,
                maxLines = if (compactLandscape) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Discover body for an empty search box: mode switch, genre tiles, sort and year chips, then a
 * grid of the matching titles with ratings, loading more as it scrolls.
 */
internal fun LazyListScope.discoverBrowseContent(
    state: DiscoverBrowseState,
    columns: Int,
    sectionPadding: Dp,
    onModeSelected: (HomeContentMode) -> Unit,
    onPosterClick: ((MetaPreview) -> Unit)?,
    compactLandscape: Boolean = false,
) {
    val mode = state.mode
    item(key = "discover_mode") {
        DiscoverCategoryBar(
            mode = mode,
            onModeSelected = onModeSelected,
            sectionPadding = sectionPadding,
            compactLandscape = compactLandscape,
        )
    }
    item(key = "discover_genres_${mode.key}") {
        val genres = homeGenresFor(mode)
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(top = if (compactLandscape) 6.dp else 12.dp),
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (compactLandscape) {
                items(genres, key = { it }) { genre ->
                    GenreTile(
                        genre = genre,
                        selected = genre == state.genre,
                        onClick = { DiscoverBrowseRepository.selectGenre(genre) },
                    )
                }
            } else {
                items(genres.chunked(2), key = { it.joinToString("|") }) { pair ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { genre ->
                            GenreTile(
                                genre = genre,
                                selected = genre == state.genre,
                                onClick = { DiscoverBrowseRepository.selectGenre(genre) },
                            )
                        }
                    }
                }
            }
        }
    }
    item(key = "discover_filters") {
        DiscoverFilterChips(state = state, modifier = Modifier.padding(horizontal = sectionPadding, vertical = 14.dp))
    }
    item(key = "discover_grid_title_${mode.key}") {
        val title = state.genre ?: stringResource(
            when (mode) {
                HomeContentMode.Movies -> Res.string.discover_popular_movies
                HomeContentMode.Series -> Res.string.discover_popular_series
                HomeContentMode.Anime -> Res.string.discover_popular_anime
                HomeContentMode.Manga -> Res.string.discover_popular_manga
            },
        )
        ShowcaseSectionHeader(
            title = title,
            icon = Icons.Rounded.FilterList,
            modifier = Modifier.padding(horizontal = sectionPadding).padding(top = 4.dp, bottom = 12.dp),
        )
    }
    discoverPosterGrid(
        keyPrefix = "discover_${mode.key}",
        items = state.items,
        columns = columns,
        sectionPadding = sectionPadding,
        onPosterClick = onPosterClick,
    )
    when {
        state.isLoading -> item(key = "discover_loading") {
            Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { NuvioLoadingIndicator() }
        }
        state.failed -> item(key = "discover_failed") {
            Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Res.string.taste_load_failed), color = MaterialTheme.nuvio.colors.textSecondary)
                TextButton(onClick = DiscoverBrowseRepository::retry) {
                    Text(stringResource(Res.string.action_retry), color = MaterialTheme.nuvio.colors.accent)
                }
            }
        }
        state.items.isEmpty() -> item(key = "discover_empty") {
            Text(
                stringResource(Res.string.taste_no_results),
                color = MaterialTheme.nuvio.colors.textMuted,
                modifier = Modifier.fillMaxWidth().padding(28.dp),
            )
        }
    }
}

/** AniList search results for the Anime / Manga section. */
internal fun LazyListScope.discoverAnimeSearchContent(
    state: DiscoverBrowseState,
    columns: Int,
    sectionPadding: Dp,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onOpenContentFilterSetting: (() -> Unit)? = null,
) {
    if (state.animeSearching && state.animeResults.isEmpty()) {
        item(key = "anime_search_loading") {
            Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { NuvioLoadingIndicator() }
        }
        return
    }
    if (state.hiddenAdultMatches) {
        item(key = "anime_search_hidden_adult_notice") {
            val colors = MaterialTheme.nuvio.colors
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sectionPadding, vertical = 12.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                    .background(colors.surfaceCard)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Some matching titles are hidden. Try turning off the Hide adult content setting.",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                if (onOpenContentFilterSetting != null) {
                    TextButton(onClick = onOpenContentFilterSetting) {
                        Text(
                            text = "Open Hide adult content setting",
                            color = colors.accent,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
    if (state.animeResults.isEmpty()) {
        if (!state.hiddenAdultMatches) {
            item(key = "anime_search_empty") {
                Text(
                    stringResource(Res.string.taste_no_results),
                    color = MaterialTheme.nuvio.colors.textMuted,
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                )
            }
        }
        return
    }
    discoverPosterGrid(
        keyPrefix = "anime_search",
        items = state.animeResults,
        columns = columns,
        sectionPadding = sectionPadding,
        onPosterClick = onPosterClick,
    )
    if (state.animeLoadingMore) {
        item(key = "anime_search_loading_more") {
            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { NuvioLoadingIndicator() }
        }
    }
}

private fun LazyListScope.discoverPosterGrid(
    keyPrefix: String,
    items: List<MetaPreview>,
    columns: Int,
    sectionPadding: Dp,
    onPosterClick: ((MetaPreview) -> Unit)?,
) {
    val rows = items.distinctBy { it.stableKey() }.chunked(columns)
    rows.forEachIndexed { index, rowItems ->
        item(key = "${keyPrefix}_row_${index}_${rowItems.first().stableKey()}") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = sectionPadding).padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowItems.forEach { item ->
                    Column(modifier = Modifier.weight(1f)) {
                        ArtworkTile(
                            item = item,
                            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                            showTitle = true,
                            showRating = true,
                            onClick = { onPosterClick?.invoke(it) },
                        )
                        val meta = listOfNotNull(item.releaseInfo?.take(4), item.genres.firstOrNull()?.uppercase())
                            .joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Spacer(Modifier.height(5.dp))
                            Text(
                                meta,
                                color = MaterialTheme.nuvio.colors.textSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                letterSpacing = 1.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DiscoverFilterChips(state: DiscoverBrowseState, modifier: Modifier = Modifier) {
    val sortLabels = mapOf(
        DiscoverSort.Popularity to stringResource(Res.string.discover_sort_popularity),
        DiscoverSort.TopRated to stringResource(Res.string.discover_sort_rating),
        DiscoverSort.Newest to stringResource(Res.string.discover_sort_newest),
    )
    val anyYear = stringResource(Res.string.discover_any_year)
    val currentYear = CalendarMath.currentYear()
    val years = (currentYear + 1 downTo currentYear - 30).toList()
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NuvioDropdownChip(
            title = sortLabels.getValue(state.sort),
            label = sortLabels.getValue(state.sort),
            selectedKey = state.sort.name,
            options = DiscoverSort.entries.map { NuvioDropdownOption(it.name, sortLabels.getValue(it)) },
            onSelected = { option -> DiscoverBrowseRepository.selectSort(DiscoverSort.valueOf(option.key)) },
        )
        NuvioDropdownChip(
            title = anyYear,
            label = state.year?.toString() ?: anyYear,
            selectedKey = state.year?.toString() ?: "",
            options = listOf(NuvioDropdownOption("", anyYear)) + years.map { NuvioDropdownOption(it.toString(), it.toString()) },
            onSelected = { option -> DiscoverBrowseRepository.selectYear(option.key.toIntOrNull()) },
        )
    }
}
