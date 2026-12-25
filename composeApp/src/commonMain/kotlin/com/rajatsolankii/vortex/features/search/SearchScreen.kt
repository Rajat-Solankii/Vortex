package com.rajatsolankii.vortex.features.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rajatsolankii.vortex.core.network.NetworkCondition
import com.rajatsolankii.vortex.core.network.NetworkStatusRepository
import com.rajatsolankii.vortex.core.ui.NuvioInputField
import com.rajatsolankii.vortex.core.ui.NuvioTokens
import com.rajatsolankii.vortex.core.ui.NuvioScreen
import com.rajatsolankii.vortex.core.ui.NuvioNetworkOfflineCard
import com.rajatsolankii.vortex.core.ui.NuvioScreenHeader
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.nuvioConsumePointerEvents
import com.rajatsolankii.vortex.core.ui.withDuplicateSafeLazyKeys
import com.rajatsolankii.vortex.core.ui.ScreenActivityEffect
import com.rajatsolankii.vortex.features.addons.AddonRepository
import com.rajatsolankii.vortex.features.addons.firstEnabledManifestError
import com.rajatsolankii.vortex.features.addons.hasPendingEnabledManifests
import com.rajatsolankii.vortex.features.home.HomeCatalogSettingsRepository
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.home.buildAddonCatalogRefreshSignature
import com.rajatsolankii.vortex.features.home.components.HomeCatalogRowSection
import com.rajatsolankii.vortex.features.home.components.HomeEmptyStateCard
import com.rajatsolankii.vortex.features.home.components.homeSectionHorizontalPaddingForWidth
import com.rajatsolankii.vortex.features.home.components.HomeSkeletonRow
import com.rajatsolankii.vortex.features.home.components.posterGridColumnCountForWidth
import com.rajatsolankii.vortex.features.watched.WatchedRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.rajatsolankii.vortex.features.home.HomeContentModeRepository
import com.rajatsolankii.vortex.generated.resources.discover_search_hint
import com.rajatsolankii.vortex.generated.resources.discover_title
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import com.rajatsolankii.vortex.generated.resources.Res
import com.rajatsolankii.vortex.generated.resources.action_retry
import com.rajatsolankii.vortex.generated.resources.compose_nav_search
import com.rajatsolankii.vortex.generated.resources.home_empty_no_sources_title
import com.rajatsolankii.vortex.generated.resources.search_empty_no_sources_message
import com.rajatsolankii.vortex.generated.resources.compose_search_clear
import com.rajatsolankii.vortex.generated.resources.compose_search_discover_title
import com.rajatsolankii.vortex.generated.resources.compose_search_empty_failed_message
import com.rajatsolankii.vortex.generated.resources.compose_search_empty_failed_title
import com.rajatsolankii.vortex.generated.resources.compose_search_empty_no_results_message
import com.rajatsolankii.vortex.generated.resources.compose_search_empty_no_results_title
import com.rajatsolankii.vortex.generated.resources.compose_search_empty_no_search_catalogs_message
import com.rajatsolankii.vortex.generated.resources.compose_search_empty_no_search_catalogs_title
import com.rajatsolankii.vortex.generated.resources.compose_search_placeholder
import com.rajatsolankii.vortex.generated.resources.compose_search_recent_searches
import com.rajatsolankii.vortex.generated.resources.compose_search_remove_recent_search
import org.jetbrains.compose.resources.stringResource

@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    onPosterClick: ((MetaPreview) -> Unit)? = null,
    onPosterLongClick: ((MetaPreview) -> Unit)? = null,
    onOpenContentFilterSetting: (() -> Unit)? = null,
    searchFocusRequestCount: Int = 0,
    scrollToTopRequests: Flow<Unit> = emptyFlow(),
) {
    val focusRequester = remember { FocusRequester() }
    var isSearchFocused by remember { mutableStateOf(false) }

    ScreenActivityEffect(listState) { screenActive ->
        if (!screenActive) {
            isSearchFocused = false
            listState.stopScroll()
        }
    }

    ScreenActivityEffect(searchFocusRequestCount) { screenActive ->
        if (screenActive && searchFocusRequestCount > 0) {
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(Unit) {
        AddonRepository.initialize()
        WatchedRepository.ensureLoaded()
        SearchHistoryRepository.ensureLoaded()
    }

    val addonsUiState by AddonRepository.uiState.collectAsStateWithLifecycle()
    val uiState by SearchRepository.uiState.collectAsStateWithLifecycle()
    val discoverUiState by SearchRepository.discoverUiState.collectAsStateWithLifecycle()
    val homeCatalogSettingsUiState by remember {
        HomeCatalogSettingsRepository.snapshot()
        HomeCatalogSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val recentSearches by SearchHistoryRepository.uiState.collectAsStateWithLifecycle()
    val watchedUiState by WatchedRepository.uiState.collectAsStateWithLifecycle()
    val fullyWatchedSeriesKeys by WatchedRepository.fullyWatchedSeriesKeys.collectAsStateWithLifecycle()
    val xperienceSettings by remember {
        com.rajatsolankii.vortex.features.xperience.XperienceSettings.ensureLoaded()
        com.rajatsolankii.vortex.features.xperience.XperienceSettings.state
    }.collectAsStateWithLifecycle()
    val networkStatusUiState by NetworkStatusRepository.uiState.collectAsStateWithLifecycle()
    val contentMode by remember {
        HomeContentModeRepository.ensureLoaded()
        HomeContentModeRepository.mode
    }.collectAsStateWithLifecycle()
    val browseState by DiscoverBrowseRepository.state.collectAsStateWithLifecycle()
    val surpriseScope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var lastRequestedQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var observedOfflineState by remember { mutableStateOf(false) }
    val discoverInFocus by remember(query, listState) {
        derivedStateOf {
            query.isBlank() && listState.firstVisibleItemIndex > 0
        }
    }

    ScreenActivityEffect(scrollToTopRequests) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        scrollToTopRequests.collect {
            listState.animateScrollToItem(0)
        }
    }

    val addonRefreshKey = remember(addonsUiState.addons) {
        buildAddonCatalogRefreshSignature(addonsUiState.addons)
    }
    val addonManifestsLoading = addonsUiState.addons.hasPendingEnabledManifests()

    ScreenActivityEffect(contentMode) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        DiscoverBrowseRepository.ensureFor(contentMode)
    }

    ScreenActivityEffect(query, addonRefreshKey, homeCatalogSettingsUiState.hideUnreleasedContent, contentMode) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        val normalizedQuery = query.trim()
        if (normalizedQuery.isBlank()) {
            lastRequestedQuery = null
            SearchRepository.clear()
            DiscoverBrowseRepository.searchAnime("")
        } else if (contentMode.isManga) {
            delay(350)
            lastRequestedQuery = normalizedQuery
            SearchRepository.clear()
            DiscoverBrowseRepository.searchManga(normalizedQuery)
        } else if (contentMode.isAnime) {
            delay(350)
            lastRequestedQuery = normalizedQuery
            SearchRepository.clear()
            DiscoverBrowseRepository.searchAnime(normalizedQuery)
        } else {
            delay(350)
            lastRequestedQuery = normalizedQuery
            DiscoverBrowseRepository.searchAnime("")
            SearchRepository.search(
                query = normalizedQuery,
                addons = addonsUiState.addons,
            )
        }
    }

    ScreenActivityEffect(listState, query, browseState.canLoadMore, browseState.isLoading) { screenActive ->
        if (!screenActive || query.isNotBlank()) return@ScreenActivityEffect

        snapshotFlow { listState.layoutInfo }
            .map { layoutInfo ->
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                lastVisible >= layoutInfo.totalItemsCount - 4
            }
            .distinctUntilChanged()
            .filter { it && browseState.canLoadMore && !browseState.isLoading }
            .collect {
                DiscoverBrowseRepository.loadMore()
            }
    }

    ScreenActivityEffect(
        listState,
        query,
        contentMode,
        browseState.animeCanLoadMore,
        browseState.animeSearching,
        browseState.animeLoadingMore,
    ) { screenActive ->
        if (!screenActive || query.isBlank() || !contentMode.isAnime) return@ScreenActivityEffect

        snapshotFlow { listState.layoutInfo }
            .map { layoutInfo ->
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                lastVisible >= layoutInfo.totalItemsCount - 4
            }
            .distinctUntilChanged()
            .filter { it && browseState.animeCanLoadMore && !browseState.animeSearching && !browseState.animeLoadingMore }
            .collect {
                DiscoverBrowseRepository.loadMoreAnimeSearch()
            }
    }

    ScreenActivityEffect(
        query,
        lastRequestedQuery,
        contentMode,
        uiState.isLoading,
        uiState.sections,
        browseState.animeQuery,
        browseState.animeSearching,
        browseState.animeResults,
        browseState.hiddenAdultMatches,
    ) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        val normalizedQuery = query.trim()
        if (normalizedQuery.isBlank()) return@ScreenActivityEffect
        if (lastRequestedQuery != normalizedQuery) return@ScreenActivityEffect
        val hasResults = if (contentMode.isAnime || contentMode.isManga) {
            !browseState.animeSearching &&
                browseState.animeQuery == normalizedQuery &&
                (browseState.animeResults.isNotEmpty() || browseState.hiddenAdultMatches)
        } else {
            !uiState.isLoading && uiState.sections.isNotEmpty()
        }
        if (!hasResults) return@ScreenActivityEffect
        SearchHistoryRepository.recordSearch(normalizedQuery)
    }

    ScreenActivityEffect(networkStatusUiState.condition, query, addonRefreshKey, contentMode) { screenActive ->
        if (!screenActive) return@ScreenActivityEffect
        when (networkStatusUiState.condition) {
            NetworkCondition.NoInternet,
            NetworkCondition.ServersUnreachable,
            -> {
                observedOfflineState = true
            }

            NetworkCondition.Online -> {
                if (!observedOfflineState) return@ScreenActivityEffect
                observedOfflineState = false

                val normalizedQuery = query.trim()
                if (normalizedQuery.isBlank()) {
                    DiscoverBrowseRepository.retry()
                } else if (contentMode.isManga) {
                    DiscoverBrowseRepository.searchManga(normalizedQuery)
                } else if (contentMode.isAnime) {
                    DiscoverBrowseRepository.searchAnime(normalizedQuery)
                } else {
                    SearchRepository.search(
                        query = normalizedQuery,
                        addons = addonsUiState.addons,
                        forceRefresh = true,
                    )
                }
            }

            NetworkCondition.Unknown,
            NetworkCondition.Checking,
            -> Unit
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        val isCompactLandscape = maxWidth > maxHeight && maxHeight < 600.dp
        val discoverColumns = remember(maxWidth) {
            posterGridColumnCountForWidth(maxWidth)
        }
        val homeSectionPadding = remember(maxWidth) {
            homeSectionHorizontalPaddingForWidth(maxWidth.value)
        }
        val headerTitle = when {
            query.isNotBlank() -> stringResource(Res.string.compose_nav_search)
            discoverInFocus -> stringResource(Res.string.compose_search_discover_title)
            else -> stringResource(Res.string.compose_nav_search)
        }

        NuvioScreen(
            horizontalPadding = 0.dp,
            listState = listState,
            modifier = Modifier.fillMaxSize(),
        ) {
        stickyHeader {
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.background)
                        .nuvioConsumePointerEvents(),
                )
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isCompactLandscape) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.discover_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.nuvio.colors.textPrimary,
                                maxLines = 1,
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                NuvioInputField(
                                    value = query,
                                    onValueChange = { query = it },
                                    placeholder = stringResource(Res.string.discover_search_hint),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                                    shape = RoundedCornerShape(NuvioTokens.Radius.xl),
                                    modifier = Modifier
                                        .focusRequester(focusRequester)
                                        .onFocusChanged { isSearchFocused = it.isFocused },
                                    trailingContent = if (query.isNotBlank()) {
                                        {
                                            IconButton(onClick = { query = "" }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = stringResource(Res.string.compose_search_clear),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                            val colors = MaterialTheme.nuvio.colors
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent)
                                    .clickable {
                                        surpriseScope.launch {
                                            DiscoverBrowseRepository.surprise(contentMode)?.let { onPosterClick?.invoke(it) }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = "Surprise me",
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        DiscoverTitleRow(
                            onSurprise = {
                                surpriseScope.launch {
                                    DiscoverBrowseRepository.surprise(contentMode)?.let { onPosterClick?.invoke(it) }
                                }
                            },
                            modifier = Modifier
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp)
                                .padding(top = 8.dp, bottom = 6.dp),
                        )
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
                        androidx.compose.foundation.layout.Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            NuvioInputField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = stringResource(Res.string.discover_search_hint),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                                shape = RoundedCornerShape(NuvioTokens.Radius.xl),
                                modifier = Modifier
                                    .focusRequester(focusRequester)
                                    .onFocusChanged { isSearchFocused = it.isFocused },
                                trailingContent = if (query.isNotBlank()) {
                                    {
                                        IconButton(onClick = { query = "" }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(Res.string.compose_search_clear),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(14.dp))
                    }
                }
            }
        }

        if (query.isBlank()) {
            if (isSearchFocused && recentSearches.isNotEmpty()) {
                item(key = "recent_searches") {
                    SearchRecentSection(
                        recentSearches = recentSearches,
                        onSearchPress = { recentQuery -> query = recentQuery },
                        onRemoveSearch = SearchHistoryRepository::removeSearch,
                    )
                }
            }
                val filteredBrowseState = browseState.copy(
                    items = com.rajatsolankii.vortex.features.xperience.XperienceFilterEngine.applyFilters(
                        items = browseState.items,
                        settings = xperienceSettings,
                        watchedKeys = watchedUiState.watchedKeys,
                        fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                        allowShuffle = false,
                    ),
                )
                discoverBrowseContent(
                    state = filteredBrowseState,
                    columns = discoverColumns.coerceAtLeast(3),
                    sectionPadding = homeSectionPadding,
                    onModeSelected = HomeContentModeRepository::setMode,
                    onPosterClick = onPosterClick,
                    compactLandscape = isCompactLandscape,
                )
            } else {
                val normalizedQuery = query.trim()
                val isWaitingForSearch = normalizedQuery.isNotBlank() && lastRequestedQuery != normalizedQuery
                val visibleSections = uiState.sections.filterNot { section -> section.target.contentType == "anime" }
                item(key = "search_mode_bar") {
                    DiscoverCategoryBar(
                        mode = contentMode,
                        onModeSelected = HomeContentModeRepository::setMode,
                        sectionPadding = homeSectionPadding,
                        compactLandscape = isCompactLandscape,
                    )
                }
                when {
                    contentMode.isAnime || contentMode.isManga -> {
                        discoverAnimeSearchContent(
                            state = browseState,
                            columns = discoverColumns.coerceAtLeast(3),
                            sectionPadding = homeSectionPadding,
                            onPosterClick = onPosterClick,
                            onOpenContentFilterSetting = onOpenContentFilterSetting,
                        )
                    }

                    isWaitingForSearch -> {
                        items(2) {
                            HomeSkeletonRow(
                                horizontalPadding = homeSectionPadding,
                            )
                        }
                    }

                    (uiState.isLoading || addonManifestsLoading) && visibleSections.isEmpty() -> {
                        items(2) {
                            HomeSkeletonRow(
                                horizontalPadding = homeSectionPadding,
                            )
                        }
                    }

                    visibleSections.isEmpty() -> {
                        item {
                            SearchEmptyStateCard(
                                reason = uiState.emptyStateReason,
                                errorMessage = uiState.errorMessage,
                                networkCondition = networkStatusUiState.condition,
                                onRetry = {
                                    if (normalizedQuery.isNotBlank()) {
                                        NetworkStatusRepository.requestRefresh(force = true)
                                        if (addonsUiState.addons.firstEnabledManifestError() != null) {
                                            AddonRepository.refreshAll()
                                        } else {
                                            SearchRepository.search(
                                                query = normalizedQuery,
                                                addons = addonsUiState.addons,
                                                forceRefresh = true,
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.padding(horizontal = homeSectionPadding),
                            )
                        }
                    }

                    else -> {
                        items(
                            items = visibleSections.withDuplicateSafeLazyKeys { section -> section.key },
                            key = { section -> section.lazyKey },
                        ) { keyedSection ->
                            val section = keyedSection.value
                            HomeCatalogRowSection(
                                section = section,
                                modifier = Modifier.padding(bottom = 12.dp),
                                watchedKeys = watchedUiState.watchedKeys,
                                fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                                onPosterClick = onPosterClick,
                                onPosterLongClick = onPosterLongClick,
                            )
                        }
                        if (uiState.isLoading) {
                            item(key = "search_loading_more") {
                                HomeSkeletonRow(
                                    horizontalPadding = homeSectionPadding,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchEmptyStateCard(
    reason: SearchEmptyStateReason?,
    errorMessage: String?,
    networkCondition: NetworkCondition,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (
        reason == SearchEmptyStateReason.RequestFailed &&
        (networkCondition == NetworkCondition.NoInternet || networkCondition == NetworkCondition.ServersUnreachable)
    ) {
        NuvioNetworkOfflineCard(
            condition = networkCondition,
            modifier = modifier,
            onRetry = onRetry,
        )
        return
    }

    val title: String
    val message: String

    when (reason) {
        SearchEmptyStateReason.NoActiveAddons -> {
            title = stringResource(Res.string.home_empty_no_sources_title)
            message = stringResource(Res.string.search_empty_no_sources_message)
        }

        SearchEmptyStateReason.NoSearchCatalogs -> {
            title = stringResource(Res.string.compose_search_empty_no_search_catalogs_title)
            message = stringResource(Res.string.compose_search_empty_no_search_catalogs_message)
        }

        SearchEmptyStateReason.RequestFailed -> {
            title = stringResource(Res.string.compose_search_empty_failed_title)
            message = errorMessage ?: stringResource(Res.string.compose_search_empty_failed_message)
        }

        SearchEmptyStateReason.NoResults, null -> {
            title = stringResource(Res.string.compose_search_empty_no_results_title)
            message = stringResource(Res.string.compose_search_empty_no_results_message)
        }
    }

    HomeEmptyStateCard(
        modifier = modifier,
        title = title,
        message = message,
        actionLabel = if (reason == SearchEmptyStateReason.RequestFailed) {
            stringResource(Res.string.action_retry)
        } else {
            null
        },
        onActionClick = if (reason == SearchEmptyStateReason.RequestFailed) onRetry else null,
    )
}

@Composable
private fun SearchRecentSection(
    recentSearches: List<String>,
    onSearchPress: (String) -> Unit,
    onRemoveSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(Res.string.compose_search_recent_searches),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(4.dp))
        recentSearches.forEach { recentQuery ->
            SearchRecentRow(
                query = recentQuery,
                onSearchPress = { onSearchPress(recentQuery) },
                onRemovePress = { onRemoveSearch(recentQuery) },
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
internal fun SearchRecentRow(
    query: String,
    onSearchPress: () -> Unit,
    onRemovePress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onSearchPress)
            .padding(vertical = 2.dp)
            .background(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(16.dp),
            )
            .padding(start = 2.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = query,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onRemovePress) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(Res.string.compose_search_remove_recent_search),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
