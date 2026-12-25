package com.rajatsolankii.vortex.features.catalog

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.format.formatReleaseDateForDisplay
import com.rajatsolankii.vortex.core.network.NetworkCondition
import com.rajatsolankii.vortex.core.network.NetworkStatusRepository
import com.rajatsolankii.vortex.core.ui.NuvioBackButton
import com.rajatsolankii.vortex.core.ui.NuvioCardDepthSurface
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.NuvioNetworkOfflineCard
import com.rajatsolankii.vortex.core.ui.NuvioPosterWatchedOverlay
import com.rajatsolankii.vortex.core.ui.SkeletonPoster
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.nuvioCardDepth
import com.rajatsolankii.vortex.core.ui.nuvioSafeBottomPadding
import com.rajatsolankii.vortex.core.ui.posterCardClickable
import com.rajatsolankii.vortex.core.ui.rememberPosterCardStyleUiState
import com.rajatsolankii.vortex.core.ui.withDuplicateSafeLazyKeys
import com.rajatsolankii.vortex.features.home.HomeCatalogSettingsRepository
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.home.PosterShape
import com.rajatsolankii.vortex.features.home.components.HomeEmptyStateCard
import com.rajatsolankii.vortex.features.home.components.RatingBadge
import com.rajatsolankii.vortex.features.home.stableKey
import com.rajatsolankii.vortex.features.watched.WatchedRepository
import com.rajatsolankii.vortex.features.watching.application.WatchingState
import com.rajatsolankii.vortex.generated.resources.*
import com.rajatsolankii.vortex.navigation.LocalUseNativeNavigation
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource

@Composable
fun CatalogScreen(
    title: String,
    subtitle: String,
    target: CatalogTarget,
    onBack: () -> Unit,
    onPosterClick: ((MetaPreview) -> Unit)? = null,
    onPosterLongClick: ((MetaPreview) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    val uiState by CatalogRepository.uiState.collectAsStateWithLifecycle()
    val homeCatalogSettingsUiState by HomeCatalogSettingsRepository.uiState.collectAsStateWithLifecycle()
    val posterCardStyle = rememberPosterCardStyleUiState()
    val networkStatusUiState by NetworkStatusRepository.uiState.collectAsStateWithLifecycle()
    val watchedUiState by remember {
        WatchedRepository.ensureLoaded()
        WatchedRepository.uiState
    }.collectAsStateWithLifecycle()
    val fullyWatchedSeriesKeys by WatchedRepository.fullyWatchedSeriesKeys.collectAsStateWithLifecycle()
    val initialScrollPosition = remember(
        target,
        homeCatalogSettingsUiState.hideUnreleasedContent,
    ) {
        CatalogRepository.scrollPosition(target = target)
    }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScrollPosition.firstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = initialScrollPosition.firstVisibleItemScrollOffset,
    )
    var observedOfflineState by remember { mutableStateOf(false) }
    var sortOption by rememberSaveable(target.toString()) { mutableStateOf(CatalogSortOption.Featured) }
    var selectedGenre by rememberSaveable(target.toString()) { mutableStateOf<String?>(null) }
    var viewMode by rememberSaveable { mutableStateOf(CatalogViewMode.Grid) }

    val availableGenres = remember(uiState.items) { extractTopCatalogGenres(uiState.items, limit = 8) }
    val activeGenre = selectedGenre?.takeIf { it in availableGenres }
    val displayedItems = remember(uiState.items, activeGenre, sortOption) {
        filterAndSortCatalogItems(uiState.items, activeGenre, sortOption)
    }
    val spotlightItem = remember(displayedItems, activeGenre, sortOption) {
        if (activeGenre == null && sortOption == CatalogSortOption.Featured && displayedItems.size >= 4) {
            displayedItems.firstOrNull()
        } else {
            null
        }
    }
    val feedItems = remember(displayedItems, spotlightItem) {
        if (spotlightItem != null) displayedItems.drop(1) else displayedItems
    }
    val headerBackdrop = remember(uiState.items, spotlightItem) {
        spotlightItem?.banner ?: spotlightItem?.landscapePoster ?: spotlightItem?.poster
            ?: uiState.items.firstOrNull()?.let { it.banner ?: it.landscapePoster ?: it.poster }
    }

    LaunchedEffect(target, homeCatalogSettingsUiState.hideUnreleasedContent) {
        CatalogRepository.load(target = target)
    }

    LaunchedEffect(gridState, target, homeCatalogSettingsUiState.hideUnreleasedContent) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (index, offset) ->
                CatalogRepository.saveScrollPosition(
                    target = target,
                    firstVisibleItemIndex = index,
                    firstVisibleItemScrollOffset = offset,
                )
            }
    }

    LaunchedEffect(gridState, uiState.canLoadMore, uiState.isLoading) {
        snapshotFlow { gridState.layoutInfo }
            .map { layoutInfo ->
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                lastVisible >= layoutInfo.totalItemsCount - 6
            }
            .distinctUntilChanged()
            .filter { it && uiState.canLoadMore && !uiState.isLoading }
            .collect { CatalogRepository.loadMore() }
    }

    LaunchedEffect(networkStatusUiState.condition, target) {
        when (networkStatusUiState.condition) {
            NetworkCondition.NoInternet,
            NetworkCondition.ServersUnreachable,
            -> observedOfflineState = true

            NetworkCondition.Online -> {
                if (!observedOfflineState) return@LaunchedEffect
                observedOfflineState = false
                CatalogRepository.load(target = target, force = true)
            }

            NetworkCondition.Unknown,
            NetworkCondition.Checking,
            -> Unit
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val columns = remember(maxWidth) { catalogGridColumnsForWidth(maxWidth) }
        val isWide = maxWidth >= 600.dp
        val horizontalPadding = if (isWide) 24.dp else 16.dp
        val useNativeNav = LocalUseNativeNavigation.current

        Box(modifier = Modifier.fillMaxSize()) {
            // Subtle ambient header artwork bleeding beneath the top bar
            if (!headerBackdrop.isNullOrBlank()) {
                Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                    AsyncImage(
                        model = headerBackdrop,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to MaterialTheme.colorScheme.background.copy(alpha = 0.42f),
                                    0.45f to MaterialTheme.colorScheme.background.copy(alpha = 0.80f),
                                    1f to MaterialTheme.colorScheme.background,
                                ),
                            ),
                    )
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(if (viewMode == CatalogViewMode.List) 1 else columns),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    top = if (useNativeNav) 8.dp else 0.dp,
                    end = horizontalPadding,
                    bottom = nuvioSafeBottomPadding(32.dp),
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(if (viewMode == CatalogViewMode.List) 12.dp else 16.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "catalog_hero_header") {
                    CatalogShowcaseHeader(
                        title = title,
                        subtitle = subtitle,
                        itemCount = uiState.items.size,
                        canLoadMore = uiState.canLoadMore,
                        useNativeNav = useNativeNav,
                        onBack = onBack,
                    )
                }

                if (uiState.items.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "catalog_controls") {
                        CatalogControlsStrip(
                            sortOption = sortOption,
                            onSortSelected = { sortOption = it },
                            viewMode = viewMode,
                            onToggleViewMode = {
                                viewMode = if (viewMode == CatalogViewMode.Grid) CatalogViewMode.List else CatalogViewMode.Grid
                            },
                            genres = availableGenres,
                            selectedGenre = activeGenre,
                            onGenreSelected = { genre ->
                                selectedGenre = if (selectedGenre == genre) null else genre
                            },
                        )
                    }
                }

                when {
                    uiState.items.isEmpty() && uiState.isLoading -> {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "catalog_spotlight_skeleton") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(if (isWide) 2.4f else 1.55f)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(colors.surfaceCard),
                            )
                        }
                        items(columns * 3) {
                            SkeletonPoster(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = posterCardStyle.cornerRadiusDp.dp,
                                showLabels = !posterCardStyle.hideLabelsEnabled,
                            )
                        }
                    }

                    uiState.items.isEmpty() -> {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "catalog_empty") {
                            CatalogEmptyState(
                                errorMessage = uiState.errorMessage,
                                networkCondition = networkStatusUiState.condition,
                                onRetry = {
                                    NetworkStatusRepository.requestRefresh(force = true)
                                    CatalogRepository.load(target = target, force = true)
                                },
                            )
                        }
                    }

                    displayedItems.isEmpty() -> {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "catalog_filtered_empty") {
                            HomeEmptyStateCard(
                                title = "No matching titles",
                                message = "No loaded titles match $activeGenre. Try another filter or clear it.",
                                actionLabel = "Clear filter",
                                onActionClick = { selectedGenre = null },
                            )
                        }
                    }

                    else -> {
                        if (spotlightItem != null) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "catalog_spotlight_${spotlightItem.stableKey()}") {
                                CatalogSpotlightCard(
                                    item = spotlightItem,
                                    isWide = isWide,
                                    isWatched = WatchingState.isPosterWatched(
                                        watchedKeys = watchedUiState.watchedKeys,
                                        item = spotlightItem,
                                        fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                                    ),
                                    onClick = onPosterClick?.let { { it(spotlightItem) } },
                                    onLongClick = onPosterLongClick?.let { { it(spotlightItem) } },
                                )
                            }
                        }

                        val keyedItems = feedItems.withDuplicateSafeLazyKeys { it.stableKey() }
                        if (viewMode == CatalogViewMode.List) {
                            itemsIndexed(
                                items = keyedItems,
                                key = { _, item -> "list_${item.lazyKey}" },
                            ) { index, keyedItem ->
                                val item = keyedItem.value
                                val rank = if (sortOption == CatalogSortOption.Featured && activeGenre == null) {
                                    index + if (spotlightItem != null) 2 else 1
                                } else {
                                    null
                                }
                                CatalogEditorialRowCard(
                                    item = item,
                                    rank = rank,
                                    isWatched = WatchingState.isPosterWatched(
                                        watchedKeys = watchedUiState.watchedKeys,
                                        item = item,
                                        fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                                    ),
                                    onClick = onPosterClick?.let { { it(item) } },
                                    onLongClick = onPosterLongClick?.let { { it(item) } },
                                )
                            }
                        } else {
                            itemsIndexed(
                                items = keyedItems,
                                key = { _, item -> item.lazyKey },
                            ) { index, keyedItem ->
                                val item = keyedItem.value
                                val rank = if (sortOption == CatalogSortOption.Featured && activeGenre == null) {
                                    (index + if (spotlightItem != null) 2 else 1).takeIf { it <= 20 }
                                } else {
                                    null
                                }
                                CatalogPosterTile(
                                    item = item,
                                    rank = rank,
                                    cornerRadiusDp = posterCardStyle.cornerRadiusDp.coerceAtLeast(14),
                                    hideLabels = posterCardStyle.hideLabelsEnabled,
                                    isWatched = WatchingState.isPosterWatched(
                                        watchedKeys = watchedUiState.watchedKeys,
                                        item = item,
                                        fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                                    ),
                                    onClick = onPosterClick?.let { { it(item) } },
                                    onLongClick = onPosterLongClick?.let { { it(item) } },
                                )
                            }
                        }

                        if (uiState.isLoading) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "catalog_footer") {
                                CatalogLoadingFooter()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogShowcaseHeader(
    title: String,
    subtitle: String,
    itemCount: Int,
    canLoadMore: Boolean,
    useNativeNav: Boolean,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (useNativeNav) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 10.dp))
            .padding(bottom = 10.dp),
    ) {
        if (!useNativeNav) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                NuvioBackButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(40.dp)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                    containerColor = Color.Black.copy(alpha = 0.45f),
                    contentColor = Color.White,
                    iconSize = 22.dp,
                )
                if (itemCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (canLoadMore) "$itemCount+ titles" else "$itemCount titles",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        } else {
            Spacer(Modifier.height(36.dp))
        }

        if (subtitle.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.18f))
                    .border(1.dp, colors.accent.copy(alpha = 0.35f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = subtitle.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.9.sp,
                    color = colors.accent,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        Text(
            text = title,
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CatalogControlsStrip(
    sortOption: CatalogSortOption,
    onSortSelected: (CatalogSortOption) -> Unit,
    viewMode: CatalogViewMode,
    onToggleViewMode: () -> Unit,
    genres: List<String>,
    selectedGenre: String?,
    onGenreSelected: (String?) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(CatalogSortOption.entries, key = { it.name }) { option ->
                    val active = option == sortOption
                    val bg by animateColorAsState(if (active) colors.textPrimary else colors.surfaceCard, label = "sort_bg")
                    val fg by animateColorAsState(if (active) colors.background else colors.textSecondary, label = "sort_fg")
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(bg)
                            .border(1.dp, if (active) Color.Transparent else colors.borderSubtle, CircleShape)
                            .clickable { onSortSelected(option) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = fg,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceCard)
                    .border(1.dp, colors.borderSubtle, CircleShape)
                    .clickable(onClick = onToggleViewMode),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (viewMode == CatalogViewMode.Grid) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                    contentDescription = if (viewMode == CatalogViewMode.Grid) "Switch to list view" else "Switch to grid view",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (genres.size >= 2) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "genre_all") {
                    val active = selectedGenre == null
                    FilterChipPill(
                        label = "All",
                        selected = active,
                        onClick = { onGenreSelected(null) },
                    )
                }
                items(genres, key = { "g_$it" }) { genre ->
                    FilterChipPill(
                        label = genre,
                        selected = genre == selectedGenre,
                        onClick = { onGenreSelected(genre) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    val bg by animateColorAsState(if (selected) colors.accent.copy(alpha = 0.22f) else Color.Transparent, label = "chip_bg")
    val border by animateColorAsState(if (selected) colors.accent else colors.borderSubtle, label = "chip_border")
    val fg by animateColorAsState(if (selected) colors.accent else colors.textSecondary, label = "chip_fg")
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun CatalogSpotlightCard(
    item: MetaPreview,
    isWide: Boolean,
    isWatched: Boolean,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.nuvio.colors
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(if (isWide) 2.35f else 1.48f)
            .clip(shape)
            .background(colors.surfaceCard)
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .nuvioCardDepth(shape = shape, surface = NuvioCardDepthSurface.Posters)
            .posterCardClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                zoomImageUrl = item.banner ?: item.poster,
                zoomCornerRadius = 24.dp,
            ),
    ) {
        AsyncImage(
            model = item.banner ?: item.landscapePoster ?: item.poster,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.16f),
                        0.42f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.94f),
                    ),
                ),
        )
        Row(
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.94f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "#1 SPOTLIGHT",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.7.sp,
                    color = colors.onAccent,
                )
            }
            RatingBadge(item.imdbRating)
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(if (isWide) 0.68f else 1f)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val metaParts = buildList {
                item.releaseInfo?.let { formatReleaseDateForDisplay(it) }?.let(::add)
                item.genres.take(2).takeIf { it.isNotEmpty() }?.let { add(it.joinToString(" · ")) }
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString("  •  "),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item.description?.takeIf(String::isNotBlank)?.let { desc ->
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.76f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp,
                )
            }
        }
        NuvioPosterWatchedOverlay(isWatched = isWatched)
    }
}

@Composable
private fun CatalogPosterTile(
    item: MetaPreview,
    rank: Int?,
    cornerRadiusDp: Int,
    hideLabels: Boolean,
    isWatched: Boolean,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.nuvio.colors
    val shape = RoundedCornerShape(cornerRadiusDp.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(item.posterShape.catalogAspectRatio())
                .clip(shape)
                .background(colors.surfaceCard)
                .border(1.dp, Color.White.copy(alpha = 0.06f), shape)
                .nuvioCardDepth(shape = shape, surface = NuvioCardDepthSurface.Posters)
                .posterCardClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    zoomImageUrl = item.poster,
                    zoomCornerRadius = cornerRadiusDp.dp,
                ),
        ) {
            if (item.poster != null) {
                val platformContext = coil3.compose.LocalPlatformContext.current
                val hasFallback = !item.rawPosterUrl.isNullOrBlank() && item.rawPosterUrl != item.poster
                val imageModel = remember(item.poster, item.rawPosterUrl, platformContext) {
                    if (hasFallback) {
                        coil3.request.ImageRequest.Builder(platformContext)
                            .data(item.poster)
                            .memoryCacheKeyExtras(
                                mapOf(com.rajatsolankii.vortex.core.poster.CustomPosterFallbackInterceptor.FALLBACK_URL_KEY to item.rawPosterUrl!!),
                            )
                            .build()
                    } else {
                        item.poster
                    }
                }
                AsyncImage(
                    model = imageModel,
                    contentDescription = item.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            if (!hideLabels) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(0.52f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))),
                )
            }
            Row(
                modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (rank != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "#$rank",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                        )
                    }
                } else {
                    Spacer(Modifier.size(1.dp))
                }
                item.imdbRating?.takeIf { it.isNotBlank() && it != "0" && it != "0.0" }?.let { rating ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color.Black.copy(alpha = 0.70f))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFC53D),
                            modifier = Modifier.size(10.dp),
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = rating,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            if (!hideLabels) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
            NuvioPosterWatchedOverlay(isWatched = isWatched)
        }
        if (!hideLabels) {
            val detail = listOfNotNull(
                item.releaseInfo?.take(4)?.takeIf(String::isNotBlank),
                item.genres.firstOrNull(),
            ).joinToString(" · ")
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun CatalogEditorialRowCard(
    item: MetaPreview,
    rank: Int?,
    isWatched: Boolean,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.nuvio.colors
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceCard)
            .border(1.dp, colors.borderSubtle, shape)
            .posterCardClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                zoomImageUrl = item.poster,
                zoomCornerRadius = 18.dp,
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(76.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            AsyncImage(
                model = item.poster ?: item.banner,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (rank != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "#$rank",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                    )
                }
            }
            NuvioPosterWatchedOverlay(isWatched = isWatched)
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RatingBadge(item.imdbRating)
                item.releaseInfo?.let { formatReleaseDateForDisplay(it) }?.let { year ->
                    Text(
                        text = year,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                item.genres.firstOrNull()?.let { genre ->
                    Text(
                        text = genre,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            item.description?.takeIf(String::isNotBlank)?.let { desc ->
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp,
                )
            }
        }

        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun CatalogEmptyState(
    errorMessage: String?,
    networkCondition: NetworkCondition,
    onRetry: (() -> Unit)? = null,
) {
    if (
        !errorMessage.isNullOrBlank() &&
        (networkCondition == NetworkCondition.NoInternet || networkCondition == NetworkCondition.ServersUnreachable)
    ) {
        NuvioNetworkOfflineCard(
            condition = networkCondition,
            onRetry = onRetry,
        )
        return
    }

    val loadFailed = !errorMessage.isNullOrBlank()
    HomeEmptyStateCard(
        title = stringResource(
            if (loadFailed) Res.string.catalog_load_failed_title else Res.string.catalog_empty_title,
        ),
        message = errorMessage ?: stringResource(Res.string.catalog_empty_message),
        actionLabel = if (loadFailed) stringResource(Res.string.action_retry) else null,
        onActionClick = if (loadFailed) onRetry else null,
    )
}

@Composable
private fun CatalogLoadingFooter() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        NuvioLoadingIndicator(modifier = Modifier.size(24.dp))
    }
}

private fun PosterShape.catalogAspectRatio(): Float =
    when (this) {
        PosterShape.Poster -> 0.68f
        PosterShape.Square -> 1f
        PosterShape.Landscape -> 1.78f
    }

private fun catalogGridColumnsForWidth(screenWidth: Dp): Int =
    when {
        screenWidth >= 1400.dp -> 7
        screenWidth >= 1200.dp -> 6
        screenWidth >= 1000.dp -> 5
        screenWidth >= 840.dp -> 4
        else -> 3
    }
