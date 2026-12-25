package com.rajatsolankii.vortex.features.manga

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.LocalPlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.PlatformBackHandler
import com.rajatsolankii.vortex.core.ui.nuvio
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * AniLumos-inspired Manga Reader supporting:
 * - Webtoon (seamless continuous vertical scroll), Vertical paged, Manga RTL, and Page LTR
 * - Pinch/double-tap zoom with bounded pan
 * - Tap zones (sides / top-bottom / controls only)
 * - Auto-hiding glass HUD with page slider, page bookmarking, chapter switcher, prev/next chapter
 * - Reader settings sheet (mode, scale, background, grayscale/invert/warmth, padding, gap, tap zones)
 * - Per-profile automatic progress saving
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MangaReaderScreen(
    mangaId: String,
    mangaTitle: String,
    coverUrl: String?,
    sourceId: String,
    sourceMangaId: String,
    initialChapterId: String,
    initialChapterNumber: String?,
    initialPage: Int,
    onBack: () -> Unit,
) {
    PlatformBackHandler(enabled = true) { onBack() }
    val colors = MaterialTheme.nuvio.colors
    val scope = rememberCoroutineScope()
    val prefs by remember {
        MangaReadingStore.ensureLoaded()
        MangaReadingStore.prefs
    }.collectAsState()
    val allEntries by MangaReadingStore.entries.collectAsState()
    val saved = allEntries[mangaId]
    val source = remember(sourceId) { MangaProviderRegistry.byId(sourceId) ?: MangaDexSource }

    var activeChapterId by remember(initialChapterId) { mutableStateOf(initialChapterId) }
    var activeChapterNumber by remember(initialChapterId) { mutableStateOf(initialChapterNumber) }
    var chapters by remember(sourceId, sourceMangaId) { mutableStateOf<List<MangaChapter>>(emptyList()) }
    var pages by remember(activeChapterId) { mutableStateOf<List<MangaPage>>(emptyList()) }
    var loading by remember(activeChapterId) { mutableStateOf(true) }
    var failed by remember(activeChapterId) { mutableStateOf(false) }
    var retryKey by remember(activeChapterId) { mutableIntStateOf(0) }

    var currentPage by remember(activeChapterId) { mutableIntStateOf(initialPage.coerceAtLeast(0)) }
    var chromeVisible by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }

    val colorFilter = remember(prefs.grayscale, prefs.invertColors, prefs.warmth) {
        buildReaderColorFilter(prefs.grayscale, prefs.invertColors, prefs.warmth)
    }
    val readerBg = Color(prefs.background.argb)
    val isLightBg = prefs.background == MangaReaderBackground.LIGHT || prefs.background == MangaReaderBackground.SEPIA
    val badgeBg = if (isLightBg) Color.Black.copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.72f)

    // Load chapter list (ascending order so index+1 is next chapter!)
    LaunchedEffect(sourceId, sourceMangaId) {
        val loaded = runCatching { source.chapters(sourceMangaId, prefs.preferredLanguage) }.getOrDefault(emptyList())
        chapters = loaded.sortedBy { it.sortNumber }
    }

    // Load pages for current chapter
    LaunchedEffect(sourceId, activeChapterId, retryKey) {
        loading = true
        failed = false
        val fetched = runCatching { source.pages(activeChapterId) }.getOrDefault(emptyList())
        pages = fetched
        loading = false
        failed = fetched.isEmpty()
        if (fetched.isNotEmpty()) {
            val clamped = currentPage.coerceIn(0, fetched.lastIndex)
            currentPage = clamped
            MangaReadingStore.recordProgress(
                mangaId = mangaId,
                title = mangaTitle,
                coverUrl = coverUrl,
                sourceId = sourceId,
                sourceMangaId = sourceMangaId,
                chapterId = activeChapterId,
                chapterNumber = activeChapterNumber,
                page = clamped,
                pageCount = fetched.size,
            )
        }
    }

    // Save reading progress on page change
    LaunchedEffect(currentPage, pages.size, activeChapterId) {
        if (pages.isEmpty()) return@LaunchedEffect
        MangaReadingStore.recordProgress(
            mangaId = mangaId,
            title = mangaTitle,
            coverUrl = coverUrl,
            sourceId = sourceId,
            sourceMangaId = sourceMangaId,
            chapterId = activeChapterId,
            chapterNumber = activeChapterNumber,
            page = currentPage.coerceIn(0, pages.lastIndex),
            pageCount = pages.size,
        )
    }

    val currentChapterIndex = remember(chapters, activeChapterId) {
        chapters.indexOfFirst { it.id == activeChapterId }
    }
    val prevChapter = if (currentChapterIndex > 0) chapters[currentChapterIndex - 1] else null
    val nextChapter = if (currentChapterIndex in 0 until chapters.lastIndex) chapters[currentChapterIndex + 1] else null

    val switchToChapter: (MangaChapter) -> Unit = { target ->
        activeChapterId = target.id
        activeChapterNumber = target.chapterNumber
        currentPage = 0
        showChapters = false
    }

    val listState = rememberLazyListState()
    val horizontalPagerState = rememberPagerState(initialPage = currentPage, pageCount = { pages.size.coerceAtLeast(1) })
    val verticalPagerState = rememberPagerState(initialPage = currentPage, pageCount = { pages.size.coerceAtLeast(1) })

    // Sync Webtoon visible index -> currentPage
    if (prefs.mode == MangaReadingMode.WEBTOON && pages.isNotEmpty()) {
        val visibleIdx by remember { derivedStateOf { listState.firstVisibleItemIndex } }
        LaunchedEffect(visibleIdx) {
            currentPage = visibleIdx.coerceIn(0, pages.lastIndex)
        }
    }
    if ((prefs.mode == MangaReadingMode.RTL || prefs.mode == MangaReadingMode.LTR) && pages.isNotEmpty()) {
        LaunchedEffect(horizontalPagerState.currentPage) {
            currentPage = horizontalPagerState.currentPage.coerceIn(0, pages.lastIndex)
        }
    }
    if (prefs.mode == MangaReadingMode.VERTICAL_PAGED && pages.isNotEmpty()) {
        LaunchedEffect(verticalPagerState.currentPage) {
            currentPage = verticalPagerState.currentPage.coerceIn(0, pages.lastIndex)
        }
    }

    val jumpToPage: (Int) -> Unit = { target ->
        if (pages.isNotEmpty()) {
            val clamped = target.coerceIn(0, pages.lastIndex)
            currentPage = clamped
            scope.launch {
                when (prefs.mode) {
                    MangaReadingMode.WEBTOON -> listState.scrollToItem(clamped)
                    MangaReadingMode.VERTICAL_PAGED -> verticalPagerState.animateScrollToPage(clamped)
                    MangaReadingMode.RTL, MangaReadingMode.LTR -> horizontalPagerState.animateScrollToPage(clamped)
                }
            }
        }
    }

    val handleTap: (Float, Float) -> Unit = { nx, ny ->
        val isRtl = prefs.mode == MangaReadingMode.RTL
        val delta = when (prefs.tapZones) {
            MangaTapZones.OFF -> 0
            MangaTapZones.SIDES -> when {
                nx < 0.28f -> if (isRtl) 1 else -1
                nx > 0.72f -> if (isRtl) -1 else 1
                else -> 0
            }
            MangaTapZones.TOP_BOTTOM -> when {
                ny < 0.25f -> -1
                ny > 0.75f -> 1
                else -> 0
            }
        }
        if (delta == 0) {
            chromeVisible = !chromeVisible
        } else {
            val next = currentPage + delta
            if (next in pages.indices) jumpToPage(next)
            else if (delta > 0 && nextChapter != null) switchToChapter(nextChapter)
            else if (delta < 0 && prevChapter != null) switchToChapter(prevChapter)
        }
    }

    val isBookmarkedPage = MangaReadingStore.isPageBookmarked(mangaId, activeChapterId, currentPage)

    Box(modifier = Modifier.fillMaxSize().background(readerBg)) {
        when {
            loading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NuvioLoadingIndicator()
                    Text(
                        text = "Loading ${activeChapterNumber?.let { "Chapter $it" } ?: "pages"}…",
                        color = if (isLightBg) Color.Black.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            failed || pages.isEmpty() -> {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Couldn't load pages from ${source.displayName}",
                        color = if (isLightBg) Color.Black else Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(onClick = { retryKey++ }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Retry")
                    }
                    TextButton(onClick = onBack) { Text("Back to chapters") }
                }
            }

            prefs.mode == MangaReadingMode.WEBTOON -> {
                LaunchedEffect(pages.size) {
                    if (initialPage > 0 && initialPage in pages.indices && listState.firstVisibleItemIndex == 0) {
                        listState.scrollToItem(initialPage)
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = prefs.sidePaddingDp.dp,
                        end = prefs.sidePaddingDp.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(prefs.pageGapDp.dp),
                ) {
                    itemsIndexed(pages, key = { _, p -> "${activeChapterId}_${p.index}" }) { _, page ->
                        ReaderPageImage(
                            page = page,
                            contentScale = if (prefs.scale == MangaReaderScale.FIT_WIDTH) ContentScale.FillWidth else prefs.scale.toContentScale(),
                            colorFilter = colorFilter,
                            fillViewportHeight = false,
                            onTap = handleTap,
                        )
                    }
                    if (nextChapter != null) {
                        item(key = "next_chapter_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp, horizontal = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Surface(
                                    onClick = { switchToChapter(nextChapter) },
                                    shape = CircleShape,
                                    color = colors.accent,
                                ) {
                                    Text(
                                        text = "Next: ${nextChapter.displayLabel}",
                                        color = colors.onAccent,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            prefs.mode == MangaReadingMode.VERTICAL_PAGED -> {
                VerticalPager(
                    state = verticalPagerState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = prefs.sidePaddingDp.dp),
                    beyondViewportPageCount = 1,
                ) { pageIdx ->
                    ReaderPageImage(
                        page = pages[pageIdx],
                        contentScale = prefs.scale.toContentScale(),
                        colorFilter = colorFilter,
                        fillViewportHeight = true,
                        onTap = handleTap,
                    )
                }
            }

            else -> {
                HorizontalPager(
                    state = horizontalPagerState,
                    reverseLayout = prefs.mode == MangaReadingMode.RTL,
                    modifier = Modifier.fillMaxSize().padding(horizontal = prefs.sidePaddingDp.dp),
                    beyondViewportPageCount = 1,
                ) { pageIdx ->
                    ReaderPageImage(
                        page = pages[pageIdx],
                        contentScale = prefs.scale.toContentScale(),
                        colorFilter = colorFilter,
                        fillViewportHeight = true,
                        onTap = handleTap,
                    )
                }
            }
        }

        // Subtle floating page number indicator when chrome is hidden
        if (!chromeVisible && prefs.showPageNumber && pages.isNotEmpty() && !loading) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp)
                    .clip(CircleShape)
                    .background(badgeBg)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "${currentPage + 1} / ${pages.size}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Top HUD
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.88f),
                            1f to Color.Transparent,
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mangaTitle,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(
                            activeChapterNumber?.let { "Chapter $it" } ?: "Reading",
                            source.displayName,
                        ).joinToString(" · "),
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = { MangaReadingStore.togglePageBookmark(mangaId, activeChapterId, currentPage) }) {
                    Icon(
                        if (isBookmarkedPage) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "Bookmark page",
                        tint = if (isBookmarkedPage) colors.accent else Color.White,
                    )
                }
                if (chapters.isNotEmpty()) {
                    IconButton(onClick = { showChapters = true }) {
                        Icon(Icons.AutoMirrored.Rounded.List, contentDescription = "Chapters", tint = Color.White)
                    }
                }
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Reader settings", tint = Color.White)
                }
            }
        }

        // Bottom HUD
        AnimatedVisibility(
            visible = chromeVisible && pages.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.9f),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        enabled = prevChapter != null,
                        onClick = { prevChapter?.let(switchToChapter) },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Previous chapter",
                            tint = if (prevChapter != null) Color.White else Color.White.copy(alpha = 0.3f),
                        )
                    }
                    Slider(
                        value = currentPage.toFloat(),
                        onValueChange = { jumpToPage(it.roundToInt()) },
                        valueRange = 0f..(pages.lastIndex.coerceAtLeast(1)).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${currentPage + 1}/${pages.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(
                        enabled = nextChapter != null,
                        onClick = { nextChapter?.let(switchToChapter) },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Next chapter",
                            tint = if (nextChapter != null) Color.White else Color.White.copy(alpha = 0.3f),
                        )
                    }
                }
            }
        }
    }

    if (showChapters) {
        ModalBottomSheet(
            onDismissRequest = { showChapters = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surfaceCard,
        ) {
            Text(
                text = "Chapters (${chapters.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(chapters.reversed(), key = { it.id }) { ch ->
                    val current = ch.id == activeChapterId
                    val isRead = MangaReadingStore.isChapterRead(saved, ch)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { switchToChapter(ch) }
                            .background(if (current) colors.accent.copy(alpha = 0.14f) else Color.Transparent)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = ch.displayLabel,
                            color = if (current) colors.accent else if (isRead) colors.textMuted else colors.textPrimary,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isRead) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showSettings) {
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surfaceCard,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Reader Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.textPrimary)

                SettingChoiceRow("Reading mode", MangaReadingMode.entries, prefs.mode, { it.label }) { m ->
                    MangaReadingStore.updatePrefs { it.copy(mode = m) }
                }
                SettingChoiceRow("Image scale", MangaReaderScale.entries, prefs.scale, { it.label }) { s ->
                    MangaReadingStore.updatePrefs { it.copy(scale = s) }
                }
                SettingChoiceRow("Background", MangaReaderBackground.entries, prefs.background, { it.label }) { b ->
                    MangaReadingStore.updatePrefs { it.copy(background = b) }
                }
                SettingChoiceRow("Tap zones", MangaTapZones.entries, prefs.tapZones, { it.label }) { t ->
                    MangaReadingStore.updatePrefs { it.copy(tapZones = t) }
                }

                SettingSlider("Warmth / eye comfort", prefs.warmth, 0f..1f) { v ->
                    MangaReadingStore.updatePrefs { it.copy(warmth = v) }
                }
                SettingSlider("Side padding (${prefs.sidePaddingDp.roundToInt()} dp)", prefs.sidePaddingDp, 0f..32f) { v ->
                    MangaReadingStore.updatePrefs { it.copy(sidePaddingDp = v) }
                }
                SettingSlider("Page gap (${prefs.pageGapDp.roundToInt()} dp)", prefs.pageGapDp, 0f..24f) { v ->
                    MangaReadingStore.updatePrefs { it.copy(pageGapDp = v) }
                }

                SettingSwitch("Show page number", prefs.showPageNumber) { v ->
                    MangaReadingStore.updatePrefs { it.copy(showPageNumber = v) }
                }
                SettingSwitch("Grayscale", prefs.grayscale) { v ->
                    MangaReadingStore.updatePrefs { it.copy(grayscale = v) }
                }
                SettingSwitch("Invert colors", prefs.invertColors) { v ->
                    MangaReadingStore.updatePrefs { it.copy(invertColors = v) }
                }
            }
        }
    }
}

@Composable
private fun ReaderPageImage(
    page: MangaPage,
    contentScale: ContentScale,
    colorFilter: ColorFilter?,
    fillViewportHeight: Boolean,
    onTap: (Float, Float) -> Unit,
) {
    val context = LocalPlatformContext.current
    var zoom by remember(page.imageUrl) { mutableFloatStateOf(1f) }
    var pan by remember(page.imageUrl) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    val request = remember(page.imageUrl, page.headers) {
        val headersBuilder = NetworkHeaders.Builder()
        page.headers.forEach { (k, v) -> headersBuilder.set(k, v) }
        ImageRequest.Builder(context)
            .data(page.imageUrl)
            .httpHeaders(headersBuilder.build())
            .crossfade(false)
            .build()
    }

    val gestureMod = Modifier
        .onSizeChanged { size = it }
        .pointerInput(page.imageUrl) {
            detectTapGestures(
                onDoubleTap = {
                    if (zoom > 1.05f) {
                        zoom = 1f
                        pan = Offset.Zero
                    } else {
                        zoom = 2.2f
                    }
                },
                onTap = { pos ->
                    val nx = if (size.width > 0) pos.x / size.width else 0.5f
                    val ny = if (size.height > 0) pos.y / size.height else 0.5f
                    onTap(nx, ny)
                },
            )
        }
        .then(
            if (fillViewportHeight || zoom > 1.05f) {
                Modifier.pointerInput(page.imageUrl, zoom) {
                    detectTransformGestures { _, panChange, zoomChange, _ ->
                        val nextZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                        zoom = nextZoom
                        if (nextZoom <= 1.01f) {
                            pan = Offset.Zero
                        } else {
                            val maxX = size.width * (nextZoom - 1f) / 2f
                            val maxY = size.height * (nextZoom - 1f) / 2f
                            pan = Offset(
                                x = (pan.x + panChange.x).coerceIn(-maxX, maxX),
                                y = (pan.y + panChange.y).coerceIn(-maxY, maxY),
                            )
                        }
                    }
                }
            } else {
                Modifier
            },
        )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (fillViewportHeight) Modifier.fillMaxSize() else Modifier)
            .then(gestureMod),
        contentAlignment = Alignment.Center,
    ) {
        SubcomposeAsyncImage(
            model = request,
            contentDescription = "Page ${page.index + 1}",
            contentScale = contentScale,
            colorFilter = colorFilter,
            loading = {
                Box(
                    modifier = Modifier.fillMaxWidth().height(if (fillViewportHeight) 360.dp else 420.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    NuvioLoadingIndicator()
                }
            },
            error = {
                Box(
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Page ${page.index + 1} failed", color = Color.White.copy(alpha = 0.6f))
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillViewportHeight) Modifier.fillMaxSize() else Modifier)
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                },
        )
    }
}

private fun MangaReaderScale.toContentScale(): ContentScale = when (this) {
    MangaReaderScale.FIT_WIDTH -> ContentScale.FillWidth
    MangaReaderScale.FIT_SCREEN -> ContentScale.Fit
    MangaReaderScale.FIT_HEIGHT -> ContentScale.FillHeight
    MangaReaderScale.ORIGINAL -> ContentScale.None
}

private fun buildReaderColorFilter(grayscale: Boolean, invert: Boolean, warm: Float): ColorFilter? {
    if (!grayscale && !invert && warm <= 0.01f) return null
    val matrix = ColorMatrix()
    if (grayscale) matrix.setToSaturation(0f)
    if (warm > 0.01f) {
        matrix.timesAssign(
            ColorMatrix(
                floatArrayOf(
                    1f, 0f, 0f, 0f, 0f,
                    0f, 1f - warm * 0.14f, 0f, 0f, 0f,
                    0f, 0f, 1f - warm * 0.38f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    if (invert) {
        matrix.timesAssign(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    return ColorFilter.colorMatrix(matrix)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> SettingChoiceRow(
    label: String,
    options: List<T>,
    selected: T,
    name: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.nuvio.colors.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(name(option), fontSize = 12.sp) },
                )
            }
        }
    }
}

@Composable
private fun SettingSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.nuvio.colors.textSecondary)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.nuvio.colors.textPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
