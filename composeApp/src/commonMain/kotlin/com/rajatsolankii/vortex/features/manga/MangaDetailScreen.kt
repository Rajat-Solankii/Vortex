package com.rajatsolankii.vortex.features.manga

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.PlatformBackHandler
import com.rajatsolankii.vortex.core.ui.nuvio

private enum class MangaDetailTab(val label: String) {
    OVERVIEW("Details"),
    CHAPTERS("Chapters"),
    PROVIDERS("Providers"),
}

/**
 * AniLumos-inspired Manga Details screen with hero banner, bookmarking,
 * `Details | Chapters | Providers` tabs, parallel multi-provider matching,
 * chapter search/sort/read tracking, and Related/Recommended rails.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MangaDetailScreen(
    mangaId: String,
    initialTitle: String?,
    initialCoverUrl: String?,
    onBack: () -> Unit,
    onOpenManga: (MangaTitle) -> Unit,
    onOpenReader: (
        mangaId: String,
        mangaTitle: String,
        coverUrl: String?,
        sourceId: String,
        sourceMangaId: String,
        chapterId: String,
        chapterNumber: String?,
        initialPage: Int,
    ) -> Unit,
) {
    PlatformBackHandler(enabled = true) { onBack() }
    val colors = MaterialTheme.nuvio.colors
    val uriHandler = LocalUriHandler.current
    val allEntries by remember {
        MangaReadingStore.ensureLoaded()
        MangaReadingStore.entries
    }.collectAsState()
    val saved = allEntries[mangaId]

    var details by remember(mangaId) {
        mutableStateOf(
            MangaTitle(
                sourceId = MangaDiscoveryBackend.SOURCE_ID,
                id = mangaId.removePrefix(ANILIST_MANGA_PREFIX),
                title = initialTitle.orEmpty().ifBlank { "Manga" },
                coverUrl = initialCoverUrl,
                largeCoverUrl = initialCoverUrl,
            ),
        )
    }
    var detailsLoaded by remember(mangaId) { mutableStateOf(false) }
    var activeTab by remember(mangaId) { mutableStateOf(MangaDetailTab.CHAPTERS) }
    var expandedDesc by remember(mangaId) { mutableStateOf(false) }

    var matches by remember(mangaId) { mutableStateOf<List<MangaTitleMatch>>(emptyList()) }
    var checkingProviders by remember(mangaId) { mutableStateOf(true) }
    var providerRefreshKey by remember(mangaId) { mutableStateOf(0) }

    var activeSourceId by remember(mangaId) { mutableStateOf<String?>(saved?.lastSourceId) }
    var activeSourceMangaId by remember(mangaId) { mutableStateOf<String?>(saved?.lastSourceMangaId) }
    var activeLanguage by remember(mangaId) { mutableStateOf(MangaReadingStore.prefs.value.preferredLanguage) }

    var chapters by remember(mangaId) { mutableStateOf<List<MangaChapter>>(emptyList()) }
    var chaptersLoading by remember(mangaId) { mutableStateOf(false) }
    var chapterQuery by remember(mangaId) { mutableStateOf("") }
    var sortAscending by remember(mangaId) { mutableStateOf(false) }

    LaunchedEffect(mangaId) {
        val loaded = runCatching { MangaDiscoveryBackend.details(mangaId) }.getOrNull()
        if (loaded != null) {
            details = loaded
        }
        detailsLoaded = true
    }

    LaunchedEffect(mangaId, detailsLoaded, providerRefreshKey) {
        if (!detailsLoaded) return@LaunchedEffect
        checkingProviders = true
        val found = runCatching {
            MangaProviderRegistry.findMatches(details, forceRefresh = providerRefreshKey > 0)
        }.getOrDefault(emptyList())
        matches = found
        checkingProviders = false
        val linked = MangaReadingStore.linkedSource(mangaId)
        val picked = when {
            activeSourceId != null && activeSourceMangaId != null -> null
            linked != null -> found.firstOrNull { it.sourceId == linked.first }
            else -> found.firstOrNull()
        }
        if (picked != null) {
            activeSourceId = picked.sourceId
            activeSourceMangaId = picked.title.id
            MangaReadingStore.rememberSource(mangaId, picked.sourceId, picked.title.id)
        } else if (activeSourceId == null && found.isNotEmpty()) {
            activeSourceId = found.first().sourceId
            activeSourceMangaId = found.first().title.id
        }
    }

    LaunchedEffect(activeSourceId, activeSourceMangaId, activeLanguage) {
        val srcId = activeSourceId ?: return@LaunchedEffect
        val srcMangaId = activeSourceMangaId ?: return@LaunchedEffect
        val source = MangaProviderRegistry.byId(srcId) ?: return@LaunchedEffect
        chaptersLoading = true
        chapters = runCatching { source.chapters(srcMangaId, activeLanguage) }.getOrDefault(emptyList())
        chaptersLoading = false
    }

    val filteredChapters = remember(chapters, chapterQuery, sortAscending) {
        val q = chapterQuery.trim()
        val matching = if (q.isEmpty()) chapters else chapters.filter {
            it.displayLabel.contains(q, ignoreCase = true) ||
                it.chapterNumber.orEmpty().contains(q, ignoreCase = true)
        }
        if (sortAscending) matching.sortedBy { it.sortNumber } else matching.sortedByDescending { it.sortNumber }
    }

    val openChapter: (MangaChapter, Int) -> Unit = { ch, startPage ->
        val srcId = activeSourceId ?: ch.sourceId
        val srcMangaId = activeSourceMangaId ?: ch.mangaId
        MangaReadingStore.rememberSource(mangaId, srcId, srcMangaId)
        onOpenReader(
            mangaId,
            details.title,
            details.bestCover,
            srcId,
            srcMangaId,
            ch.id,
            ch.chapterNumber,
            startPage,
        )
    }

    val primaryChapter = remember(chapters, saved?.lastChapterId) {
        val last = saved?.lastChapterId?.let { id -> chapters.firstOrNull { it.id == id } }
        last ?: chapters.minByOrNull { it.sortNumber }
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 48.dp),
        ) {
            item(key = "hero") {
                Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                    AsyncImage(
                        model = details.bannerUrl ?: details.bestCover,
                        contentDescription = details.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.55f),
                                0.4f to Color.Black.copy(alpha = 0.35f),
                                0.85f to colors.background.copy(alpha = 0.92f),
                                1f to colors.background,
                            ),
                        ),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.5f),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.padding(10.dp).size(22.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Surface(
                            onClick = { MangaReadingStore.toggleBookmark(details) },
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.5f),
                        ) {
                            Icon(
                                if (saved?.bookmarked == true) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = "Bookmark",
                                tint = if (saved?.bookmarked == true) colors.accent else Color.White,
                                modifier = Modifier.padding(10.dp).size(22.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        AsyncImage(
                            model = details.bestCover,
                            contentDescription = details.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(104.dp)
                                .aspectRatio(0.68f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceCard),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (details.kind != MangaKind.OTHER && details.kind != MangaKind.ALL) {
                                    BadgePill(details.kind.label.uppercase(), colors.accent.copy(alpha = 0.25f), colors.accent)
                                }
                                details.scoreLabel?.let {
                                    BadgePill("★ $it", Color(0xFFFFC107).copy(alpha = 0.2f), Color(0xFFFFD54F))
                                }
                            }
                            Text(
                                text = details.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val metaLine = listOfNotNull(
                                mangaStatusDisplay(details.status).takeIf(String::isNotBlank),
                                details.year?.toString(),
                                details.knownChapterCount?.let { "$it ch" } ?: chapters.takeIf { it.isNotEmpty() }?.let { "${it.size} ch" },
                            ).joinToString(" · ")
                            if (metaLine.isNotBlank()) {
                                Text(metaLine, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.78f))
                            }
                            if (details.authors.isNotEmpty()) {
                                Text(
                                    details.authors.joinToString(", "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.65f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "actions") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val ctaLabel = when {
                        saved?.hasProgress == true -> "Continue ${saved.lastChapterNumber?.let { "Ch. $it" }.orEmpty()}".trim()
                        primaryChapter != null -> "Read ${primaryChapter.chapterNumber?.let { "Ch. $it" } ?: "Now"}"
                        checkingProviders -> "Finding chapters…"
                        else -> "No chapters yet"
                    }
                    Button(
                        onClick = {
                            if (primaryChapter != null) {
                                val startPage = if (saved?.lastChapterId == primaryChapter.id) saved.lastPage else 0
                                openChapter(primaryChapter, startPage)
                            } else if (saved?.hasProgress == true && saved.lastSourceId != null && saved.lastSourceMangaId != null && saved.lastChapterId != null) {
                                onOpenReader(
                                    mangaId,
                                    details.title,
                                    details.bestCover,
                                    saved.lastSourceId,
                                    saved.lastSourceMangaId,
                                    saved.lastChapterId,
                                    saved.lastChapterNumber,
                                    saved.lastPage,
                                )
                            } else {
                                activeTab = MangaDetailTab.PROVIDERS
                            }
                        },
                        enabled = primaryChapter != null || saved?.hasProgress == true || !checkingProviders,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(ctaLabel, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { MangaReadingStore.toggleBookmark(details) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.height(46.dp),
                    ) {
                        Icon(
                            if (saved?.bookmarked == true) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = null,
                            tint = if (saved?.bookmarked == true) colors.accent else colors.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (saved?.bookmarked == true) "Saved" else "Save", color = colors.textPrimary)
                    }
                }
            }

            item(key = "tabs") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceCard)
                        .padding(4.dp),
                ) {
                    MangaDetailTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        val bg by animateColorAsState(if (selected) Color.White else Color.Transparent, label = "md_tab_bg")
                        val fg by animateColorAsState(if (selected) Color.Black else colors.textSecondary, label = "md_tab_fg")
                        val label = when (tab) {
                            MangaDetailTab.CHAPTERS -> if (chapters.isNotEmpty()) "Chapters (${chapters.size})" else tab.label
                            MangaDetailTab.PROVIDERS -> if (matches.isNotEmpty()) "Providers (${matches.size})" else tab.label
                            else -> tab.label
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(bg)
                                .clickable { activeTab = tab }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }

            when (activeTab) {
                MangaDetailTab.OVERVIEW -> {
                    if (details.description.isNotBlank()) {
                        item(key = "desc") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .clickable { expandedDesc = !expandedDesc },
                            ) {
                                Text(
                                    text = details.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    maxLines = if (expandedDesc) Int.MAX_VALUE else 5,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (expandedDesc) "Show less" else "Read more",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.accent,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                    if (details.genres.isNotEmpty()) {
                        item(key = "genres") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                details.genres.forEach { g ->
                                    Surface(
                                        shape = CircleShape,
                                        color = colors.surfaceCard,
                                    ) {
                                        Text(
                                            g,
                                            color = colors.textPrimary,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (details.officialLinks.isNotEmpty()) {
                        item(key = "links") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                details.officialLinks.forEach { link ->
                                    OutlinedButton(
                                        onClick = { runCatching { uriHandler.openUri(link.url) } },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(link.label, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                    if (details.related.isNotEmpty()) {
                        item(key = "related") {
                            MangaShelfRail(
                                title = "Related",
                                icon = null,
                                items = details.related,
                                sectionPadding = 16.dp,
                                onClick = onOpenManga,
                            )
                        }
                    }
                    if (details.recommendations.isNotEmpty()) {
                        item(key = "recommendations") {
                            MangaShelfRail(
                                title = "More Like This",
                                icon = null,
                                items = details.recommendations,
                                sectionPadding = 16.dp,
                                onClick = onOpenManga,
                            )
                        }
                    }
                }

                MangaDetailTab.CHAPTERS -> {
                    item(key = "chapter_controls") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (matches.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    matches.forEach { m ->
                                        FilterChip(
                                            selected = m.sourceId == activeSourceId,
                                            onClick = {
                                                activeSourceId = m.sourceId
                                                activeSourceMangaId = m.title.id
                                                MangaReadingStore.rememberSource(mangaId, m.sourceId, m.title.id)
                                            },
                                            label = { Text("${m.sourceName} (${m.chapterCount})") },
                                        )
                                    }
                                }
                            }
                            if (activeSourceId == MangaDexSource.id) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    listOf("en" to "English", "es" to "Español", "fr" to "Français", "pt-br" to "PT-BR").forEach { (code, name) ->
                                        FilterChip(
                                            selected = activeLanguage == code,
                                            onClick = {
                                                activeLanguage = code
                                                MangaReadingStore.updatePrefs { it.copy(preferredLanguage = code) }
                                            },
                                            label = { Text(name) },
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = chapterQuery,
                                    onValueChange = { chapterQuery = it },
                                    singleLine = true,
                                    placeholder = { Text("Filter chapters…") },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    onClick = { sortAscending = !sortAscending },
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surfaceCard,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(Icons.Rounded.SwapVert, contentDescription = "Sort", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                                        Text(if (sortAscending) "Asc" else "Desc", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    if (checkingProviders || chaptersLoading) {
                        item(key = "ch_loading") {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                NuvioLoadingIndicator()
                            }
                        }
                    } else if (filteredChapters.isEmpty()) {
                        item(key = "ch_empty") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    if (matches.isEmpty()) "No chapters found on active sources." else "No matching chapters.",
                                    color = colors.textSecondary,
                                )
                                TextButton(onClick = { providerRefreshKey++ }) {
                                    Text("Retry providers", color = colors.accent)
                                }
                            }
                        }
                    } else {
                        items(filteredChapters, key = { "${it.sourceId}:${it.id}" }) { ch ->
                            val isRead = MangaReadingStore.isChapterRead(saved, ch)
                            val isBookmarked = MangaReadingStore.isChapterBookmarked(saved, ch)
                            val isLast = saved?.lastChapterId == ch.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { openChapter(ch, if (isLast) saved?.lastPage ?: 0 else 0) }
                                    .background(if (isLast) colors.accent.copy(alpha = 0.08f) else Color.Transparent)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = ch.displayLabel,
                                        color = if (isRead) colors.textMuted else colors.textPrimary,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = listOfNotNull(
                                        if (isLast && saved?.lastPageCount ?: 0 > 0) "Page ${(saved?.lastPage ?: 0) + 1}/${saved?.lastPageCount}" else null,
                                        ch.scanlationGroups.firstOrNull(),
                                        ch.publishedAt,
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(sub, color = colors.textMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                IconButton(onClick = { MangaReadingStore.toggleChapterBookmark(mangaId, details.title, details.bestCover, ch) }) {
                                    Icon(
                                        if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = "Bookmark chapter",
                                        tint = if (isBookmarked) colors.accent else colors.textMuted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(onClick = { MangaReadingStore.toggleChapterRead(mangaId, details.title, details.bestCover, ch) }) {
                                    Icon(
                                        if (isRead) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                                        contentDescription = "Toggle read",
                                        tint = if (isRead) colors.accent else colors.textMuted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                MangaDetailTab.PROVIDERS -> {
                    item(key = "prov_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (checkingProviders) "Checking providers…" else "${matches.size} available",
                                color = colors.textSecondary,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { providerRefreshKey++ }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Refresh")
                            }
                        }
                        if (checkingProviders) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                        }
                    }
                    items(MangaProviderRegistry.all, key = { it.id }) { source ->
                        val match = matches.firstOrNull { it.sourceId == source.id }
                        val selected = activeSourceId == source.id
                        Surface(
                            onClick = {
                                if (match != null) {
                                    activeSourceId = match.sourceId
                                    activeSourceMangaId = match.title.id
                                    MangaReadingStore.rememberSource(mangaId, match.sourceId, match.title.id)
                                    activeTab = MangaDetailTab.CHAPTERS
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) colors.accent.copy(alpha = 0.14f) else colors.surfaceCard,
                            border = BorderStroke(1.dp, if (selected) colors.accent else Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(colors.accent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(source.displayName.take(1), color = colors.accent, fontWeight = FontWeight.Black)
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(source.displayName, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                                        BadgePill(source.badge, Color.White.copy(alpha = 0.1f), Color.White.copy(alpha = 0.85f))
                                    }
                                    Text(
                                        text = when {
                                            match != null -> "${match.chapterCount} chapters · ${match.title.title}"
                                            checkingProviders -> "Searching…"
                                            else -> "Not found on this source"
                                        },
                                        color = colors.textSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.textMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}
