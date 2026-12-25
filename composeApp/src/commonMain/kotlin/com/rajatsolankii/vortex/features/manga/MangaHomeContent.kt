package com.rajatsolankii.vortex.features.manga

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.DisintegratingContainer
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.home.components.HomeSkeletonRow
import com.rajatsolankii.vortex.features.taste.TasteRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class MangaHomeState(
    val kind: MangaKind = MangaKind.ALL,
    val selectedGenre: String? = null,
    val hero: List<MangaTitle> = emptyList(),
    val trending: List<MangaTitle> = emptyList(),
    val popular: List<MangaTitle> = emptyList(),
    val manhwa: List<MangaTitle> = emptyList(),
    val manhua: List<MangaTitle> = emptyList(),
    val recent: List<MangaTitle> = emptyList(),
    val topRated: List<MangaTitle> = emptyList(),
    val forYou: List<MangaTitle> = emptyList(),
    val genreItems: List<MangaTitle> = emptyList(),
    val isLoading: Boolean = true,
    val genreLoading: Boolean = false,
    val failed: Boolean = false,
)

/**
 * adaptive Manga Home feed rendered inside HomeScreen when `homeMode == Manga`.
 * Supports Manga / Manhwa / Manhua filtering, hero carousel, Continue Reading rail,
 * curated shelves, Taste-based For You picks, and dynamic genre browsing.
 */
/** In-memory cache so switching back to Manga Home renders immediately without refetching. */
private object MangaHomeCache {
    private val entries = LinkedHashMap<String, MangaHomeState>()
    fun get(key: String): MangaHomeState? = entries[key]
    fun put(key: String, state: MangaHomeState) {
        if (entries.size >= 8) entries.remove(entries.keys.first())
        entries[key] = state
    }
}

@Composable
internal fun rememberMangaHomeState(kind: MangaKind, selectedGenre: String?): MangaHomeState {
    val taste by remember {
        TasteRepository.ensureLoaded()
        TasteRepository.taste
    }.collectAsState()
    val hideAdult by remember {
        com.rajatsolankii.vortex.features.settings.ContentFilterSettings.ensureLoaded()
        com.rajatsolankii.vortex.features.settings.ContentFilterSettings.hideAdultContent
    }.collectAsState()
    val cacheKey = "${hideAdult}|${kind.name}|${taste.picksSignature}"
    var state by remember(cacheKey) {
        mutableStateOf(MangaHomeCache.get(cacheKey)?.copy(selectedGenre = selectedGenre) ?: MangaHomeState(kind = kind, selectedGenre = selectedGenre))
    }

    LaunchedEffect(cacheKey) {
        MangaHomeCache.get(cacheKey)?.let { cached ->
            state = cached.copy(selectedGenre = selectedGenre, genreItems = state.genreItems)
            return@LaunchedEffect
        }
        state = state.copy(kind = kind, isLoading = state.hero.isEmpty() && state.trending.isEmpty(), failed = false)
        val loaded = runCatching {
            coroutineScope {
                val trendingDeferred = async { MangaDiscoveryBackend.discover(kind = kind, order = MangaOrder.TRENDING, perPage = 16).items }
                val popularDeferred = async { MangaDiscoveryBackend.discover(kind = kind, order = MangaOrder.POPULAR, perPage = 18).items }
                val recentDeferred = async { MangaDiscoveryBackend.discover(kind = kind, order = MangaOrder.RECENT, perPage = 18).items }
                val topDeferred = async { MangaDiscoveryBackend.discover(kind = kind, order = MangaOrder.TOP_RATED, perPage = 18).items }
                val manhwaDeferred = async {
                    if (kind == MangaKind.ALL) MangaDiscoveryBackend.discover(kind = MangaKind.MANHWA, order = MangaOrder.POPULAR, perPage = 16).items
                    else emptyList()
                }
                val manhuaDeferred = async {
                    if (kind == MangaKind.ALL) MangaDiscoveryBackend.discover(kind = MangaKind.MANHUA, order = MangaOrder.POPULAR, perPage = 16).items
                    else emptyList()
                }
                val forYouDeferred = async {
                    if (taste.picksOf("manga").isNotEmpty()) MangaDiscoveryBackend.tasteRecommendations(taste.picks, 16)
                    else emptyList()
                }
                val trending = trendingDeferred.await()
                val popular = popularDeferred.await()
                val hero = (trending.filter { it.bannerUrl != null || it.largeCoverUrl != null } + popular)
                    .distinctBy { it.stableId }
                    .take(8)
                MangaHomeState(
                    kind = kind,
                    selectedGenre = selectedGenre,
                    hero = hero,
                    trending = trending,
                    popular = popular,
                    manhwa = manhwaDeferred.await(),
                    manhua = manhuaDeferred.await(),
                    recent = recentDeferred.await(),
                    topRated = topDeferred.await(),
                    forYou = forYouDeferred.await(),
                    genreItems = state.genreItems,
                    isLoading = false,
                    failed = trending.isEmpty() && popular.isEmpty(),
                )
            }
        }.getOrElse {
            state.copy(kind = kind, isLoading = false, failed = state.trending.isEmpty())
        }
        if (!loaded.failed) MangaHomeCache.put(cacheKey, loaded)
        state = loaded.copy(selectedGenre = selectedGenre)
    }

    LaunchedEffect(kind, selectedGenre) {
        if (selectedGenre == null) {
            state = state.copy(selectedGenre = null, genreItems = emptyList(), genreLoading = false)
            return@LaunchedEffect
        }
        state = state.copy(selectedGenre = selectedGenre, genreLoading = true)
        val items = runCatching {
            MangaDiscoveryBackend.discover(kind = kind, order = MangaOrder.POPULAR, genre = selectedGenre, perPage = 18).items
        }.getOrDefault(emptyList())
        state = state.copy(genreItems = items, genreLoading = false)
    }

    return state
}

internal fun LazyListScope.mangaHomeItems(
    state: MangaHomeState,
    savedEntries: List<MangaSavedEntry>,
    sectionPadding: Dp,
    topInset: Dp,
    isCompactLandscape: Boolean,
    onSelectKind: (MangaKind) -> Unit,
    onSelectGenre: (String?) -> Unit,
    onOpenManga: (MangaTitle) -> Unit,
    onResumeReading: (MangaSavedEntry) -> Unit,
    onRetry: () -> Unit,
) {
    val heroItems = state.hero
    if (heroItems.isNotEmpty()) {
        item(key = "manga_hero_${state.kind.name}", contentType = "manga_hero") {
            MangaHeroCarousel(
                items = heroItems,
                topInset = topInset,
                isCompactLandscape = isCompactLandscape,
                onOpen = onOpenManga,
            )
        }
    } else {
        item(key = "manga_top_space", contentType = "spacer") {
            Spacer(Modifier.height(topInset + 10.dp))
        }
    }

    item(key = "manga_kind_pills", contentType = "manga_pills") {
        val kinds = listOf(MangaKind.ALL, MangaKind.MANGA, MangaKind.MANHWA, MangaKind.MANHUA)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = sectionPadding, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            kinds.forEach { k ->
                val selected = k == state.kind
                val bg by animateColorAsState(if (selected) Color.White else Color.White.copy(alpha = 0.08f), label = "mk_bg")
                val fg by animateColorAsState(if (selected) Color.Black else Color.White.copy(alpha = 0.85f), label = "mk_fg")
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .border(1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.12f), CircleShape)
                        .clickable { onSelectKind(k) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = k.label,
                        color = fg,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }

    if (savedEntries.isNotEmpty()) {
        item(key = "manga_continue_reading") {
            MangaContinueReadingRail(
                entries = savedEntries,
                sectionPadding = sectionPadding,
                onResume = onResumeReading,
                onOpenDetails = { entry ->
                    onOpenManga(
                        MangaTitle(
                            sourceId = MangaDiscoveryBackend.SOURCE_ID,
                            id = entry.mangaId.removePrefix(ANILIST_MANGA_PREFIX),
                            title = entry.title,
                            coverUrl = entry.coverUrl,
                            kind = entry.kind,
                        ),
                    )
                },
            )
        }
    }

    if (state.isLoading && state.trending.isEmpty()) {
        items(3, key = { "manga_skel_$it" }) {
            HomeSkeletonRow(horizontalPadding = sectionPadding)
        }
        return
    }

    if (state.failed && state.trending.isEmpty()) {
        item(key = "manga_error") {
            val colors = MaterialTheme.nuvio.colors
            Column(
                modifier = Modifier.fillMaxWidth().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(36.dp),
                )
                Text("Couldn't load manga catalog", color = colors.textPrimary, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onRetry) { Text("Retry", color = colors.accent) }
            }
        }
        return
    }

    item(key = "manga_genres") {
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(MangaDiscoveryBackend.GENRES, key = { it }) { genre ->
                val selected = state.selectedGenre == genre
                Surface(
                    onClick = { onSelectGenre(if (selected) null else genre) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.nuvio.colors.accent else MaterialTheme.nuvio.colors.surfaceCard,
                ) {
                    Text(
                        text = genre,
                        color = if (selected) MaterialTheme.nuvio.colors.onAccent else MaterialTheme.nuvio.colors.textPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }

    if (state.selectedGenre != null) {
        if (state.genreLoading) {
            item(key = "manga_genre_loading") {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    NuvioLoadingIndicator()
                }
            }
        } else if (state.genreItems.isNotEmpty()) {
            item(key = "manga_genre_rail_${state.selectedGenre}") {
                MangaShelfRail(
                    title = "${state.selectedGenre} ${state.kind.label.takeIf { state.kind != MangaKind.ALL } ?: "Manga"}",
                    icon = Icons.Rounded.AutoAwesome,
                    items = state.genreItems,
                    sectionPadding = sectionPadding,
                    onClick = onOpenManga,
                )
            }
        }
    }

    if (state.forYou.isNotEmpty()) {
        item(key = "manga_for_you", contentType = "manga_rail") {
            MangaShelfRail(
                title = "For You",
                icon = Icons.Rounded.AutoAwesome,
                items = state.forYou,
                sectionPadding = sectionPadding,
                onClick = onOpenManga,
            )
        }
    }

    if (state.trending.isNotEmpty()) {
        item(key = "manga_trending", contentType = "manga_rail") {
            MangaShelfRail(
                title = "Trending Now",
                icon = Icons.Rounded.TrendingUp,
                items = state.trending,
                sectionPadding = sectionPadding,
                onClick = onOpenManga,
            )
        }
    }

    if (state.manhwa.isNotEmpty()) {
        item(key = "manga_manhwa", contentType = "manga_rail") {
            MangaShelfRail(
                title = "Popular Manhwa",
                icon = Icons.Rounded.LocalFireDepartment,
                items = state.manhwa,
                sectionPadding = sectionPadding,
                onClick = onOpenManga,
            )
        }
    }

    if (state.popular.isNotEmpty()) {
        item(key = "manga_popular", contentType = "manga_rail") {
            MangaShelfRail(
                title = "Popular ${if (state.kind == MangaKind.ALL) "Manga" else state.kind.label}",
                icon = Icons.Rounded.Bolt,
                items = state.popular,
                sectionPadding = sectionPadding,
                onClick = onOpenManga,
            )
        }
    }

    if (state.manhua.isNotEmpty()) {
        item(key = "manga_manhua", contentType = "manga_rail") {
            MangaShelfRail(
                title = "Popular Manhua",
                icon = Icons.Rounded.AutoAwesome,
                items = state.manhua,
                sectionPadding = sectionPadding,
                onClick = onOpenManga,
            )
        }
    }

    if (state.recent.isNotEmpty()) {
        item(key = "manga_recent", contentType = "manga_rail") {
            MangaShelfRail(
                title = "Recently Updated",
                icon = Icons.Rounded.Schedule,
                items = state.recent,
                sectionPadding = sectionPadding,
                onClick = onOpenManga,
            )
        }
    }

    if (state.topRated.isNotEmpty()) {
        item(key = "manga_top_rated", contentType = "manga_rail") {
            MangaShelfRail(
                title = "Top Rated",
                icon = Icons.Rounded.Star,
                items = state.topRated,
                sectionPadding = sectionPadding,
                onClick = onOpenManga,
            )
        }
    }

    item(key = "manga_bottom_spacer") {
        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun MangaHeroCarousel(
    items: List<MangaTitle>,
    topInset: Dp,
    isCompactLandscape: Boolean,
    onOpen: (MangaTitle) -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { items.size })
    val colors = MaterialTheme.nuvio.colors
    val height = if (isCompactLandscape) 260.dp else 430.dp
    Box(modifier = Modifier.fillMaxWidth().height(height)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val item = items[page]
            val imageUrl = if (isCompactLandscape) item.bannerUrl ?: item.bestCover else item.bestCover
            Box(modifier = Modifier.fillMaxSize().clickable { onOpen(item) }) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.52f),
                            0.35f to Color.Transparent,
                            0.65f to colors.background.copy(alpha = 0.72f),
                            1f to colors.background,
                        ),
                    ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                        .padding(top = topInset * 0.2f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (item.kind != MangaKind.OTHER && item.kind != MangaKind.ALL) {
                            BadgePill(item.kind.label.uppercase(), Color.White.copy(alpha = 0.16f), Color.White)
                        }
                        item.scoreLabel?.let {
                            BadgePill("★ $it", Color(0xFFFFC107).copy(alpha = 0.22f), Color(0xFFFFD54F))
                        }
                        item.year?.let {
                            BadgePill(it.toString(), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.9f))
                        }
                    }
                    Text(
                        text = item.title,
                        style = if (isCompactLandscape) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.genres.isNotEmpty()) {
                        Text(
                            text = item.genres.take(3).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Button(
                        onClick = { onOpen(item) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Read Now", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (items.size > 1) {
            Row(
                modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                repeat(items.size) { index ->
                    val active = pagerState.currentPage == index
                    Box(
                        modifier = Modifier
                            .height(5.dp)
                            .width(if (active) 16.dp else 5.dp)
                            .clip(CircleShape)
                            .background(if (active) Color.White else Color.White.copy(alpha = 0.35f)),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MangaContinueReadingRail(
    entries: List<MangaSavedEntry>,
    sectionPadding: Dp,
    onResume: (MangaSavedEntry) -> Unit,
    onOpenDetails: (MangaSavedEntry) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    var pendingRemove by remember { mutableStateOf<MangaSavedEntry?>(null) }
    var disintegratingIds by remember { mutableStateOf(emptySet<String>()) }

    pendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            containerColor = colors.surfaceCard,
            title = { Text("Remove from Continue Reading?", color = colors.textPrimary) },
            text = {
                Text(
                    "\"${target.title}\" will be hidden from Continue Reading. Your bookmark and chapter history will be kept.",
                    color = colors.textSecondary,
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        disintegratingIds = disintegratingIds + target.mangaId
                        pendingRemove = null
                    },
                ) {
                    Text("Remove", color = colors.accent, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = sectionPadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
            Text(
                text = "Continue Reading",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(entries, key = { it.mangaId }) { entry ->
                val isDisintegrating = entry.mangaId in disintegratingIds
                DisintegratingContainer(
                    disintegrating = isDisintegrating,
                    onDisintegrated = {
                        MangaReadingStore.hideFromContinue(entry.mangaId)
                        disintegratingIds = disintegratingIds - entry.mangaId
                    },
                    modifier = Modifier.animateItem(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceCard,
                        modifier = Modifier
                            .width(244.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .combinedClickable(
                                enabled = !isDisintegrating,
                                onClick = { onResume(entry) },
                                onLongClick = { pendingRemove = entry },
                            ),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(10.dp).padding(end = 22.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AsyncImage(
                                    model = entry.coverUrl,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(54.dp)
                                        .aspectRatio(0.68f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = !isDisintegrating) { onOpenDetails(entry) },
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    entry.readLabel?.let {
                                        Text(it, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                    }
                                    if (entry.progressFraction > 0f) {
                                        LinearProgressIndicator(
                                            progress = { entry.progressFraction },
                                            color = colors.accent,
                                            trackColor = Color.White.copy(alpha = 0.14f),
                                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .clickable(enabled = !isDisintegrating) { pendingRemove = entry },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove from Continue Reading",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(14.dp),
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
internal fun MangaShelfRail(
    title: String,
    icon: ImageVector?,
    items: List<MangaTitle>,
    sectionPadding: Dp,
    onClick: (MangaTitle) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = sectionPadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
            )
        }
        LazyRow(
            state = rememberLazyListState(),
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.stableId }) { item ->
                MangaPosterCard(item = item, onClick = { onClick(item) })
            }
        }
    }
}

@Composable
internal fun MangaPosterCard(
    item: MangaTitle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(126.dp),
) {
    val colors = MaterialTheme.nuvio.colors
    Column(
        modifier = modifier.clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.69f)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceCard),
        ) {
            AsyncImage(
                model = item.bestCover,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            item.scoreLabel?.let { score ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "★ $score",
                        color = Color(0xFFFFD54F),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (item.kind == MangaKind.MANHWA || item.kind == MangaKind.MANHUA) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = item.kind.label.uppercase(),
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun BadgePill(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text = text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
