package com.rajatsolankii.vortex.features.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import com.rajatsolankii.vortex.features.streams.BestServerRanker
import com.rajatsolankii.vortex.features.streams.RankedStreamOption
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.rajatsolankii.vortex.features.vortex.CinemetaApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.features.details.MetaCompany
import com.rajatsolankii.vortex.features.details.MetaPerson
import com.rajatsolankii.vortex.features.details.MetaTrailer
import androidx.compose.ui.platform.LocalUriHandler
import com.rajatsolankii.vortex.core.i18n.localizedEpisodeTitle
import com.rajatsolankii.vortex.core.ui.AppIconResource
import com.rajatsolankii.vortex.core.ui.NuvioCardDepthSurface
import com.rajatsolankii.vortex.core.ui.NuvioTokens
import com.rajatsolankii.vortex.core.ui.appIconPainter
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.nuvioCardDepth
import com.rajatsolankii.vortex.features.details.MetaVideo
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.home.components.HomePosterCard
import com.rajatsolankii.vortex.features.streams.StreamItem
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import com.rajatsolankii.vortex.features.vortex.VortexServers
import com.rajatsolankii.vortex.features.watching.application.WatchingState
import com.rajatsolankii.vortex.features.watchprogress.WatchProgressEntry
import com.rajatsolankii.vortex.features.watchprogress.buildPlaybackVideoId
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

private val GENERIC_SERVER_LABELS = setOf("vortex", "vortex anime", "vortexanime", "stream", "")

internal fun StreamItem.displayServerLabel(): String {
    val rawName = name?.trim().orEmpty()
    val rawTitle = title?.trim().orEmpty()
    if (rawName.lowercase() !in GENERIC_SERVER_LABELS) return rawName
    if (rawTitle.lowercase() !in GENERIC_SERVER_LABELS) return rawTitle
    return addonName.trim().ifBlank { "Server" }
}

internal fun resolveSelectedServerIndex(
    allServers: List<StreamItem>,
    activeSourceUrl: String,
    activeVortexEmbedUrl: String?,
    activeStreamTitle: String,
): Int {
    if (allServers.isEmpty()) return -1
    if (activeSourceUrl.isNotBlank()) {
        val exactSourceIdx = allServers.indexOfFirst { stream ->
            val urlCandidate = stream.playableDirectUrl ?: stream.externalUrl
            urlCandidate != null && urlCandidate == activeSourceUrl
        }
        if (exactSourceIdx >= 0) return exactSourceIdx
    }
    if (!activeVortexEmbedUrl.isNullOrBlank()) {
        val exactEmbedIdx = allServers.indexOfFirst { stream ->
            val urlCandidate = stream.playableDirectUrl ?: stream.externalUrl
            urlCandidate != null && urlCandidate.equals(activeVortexEmbedUrl, ignoreCase = true)
        }
        if (exactEmbedIdx >= 0) return exactEmbedIdx
    }
    val urlDerivedLabel = VortexAnimeBackend.displayNameForStreamUrl(activeVortexEmbedUrl ?: activeSourceUrl)
        ?: VortexServers.serverFor(activeVortexEmbedUrl ?: activeSourceUrl)?.displayName
    if (!urlDerivedLabel.isNullOrBlank()) {
        val serverIdx = allServers.indexOfFirst { stream ->
            stream.displayServerLabel().equals(urlDerivedLabel, ignoreCase = true)
        }
        if (serverIdx >= 0) return serverIdx
    }
    val cleanedTitle = activeStreamTitle.trim()
    if (cleanedTitle.lowercase() !in GENERIC_SERVER_LABELS) {
        val titleIdx = allServers.indexOfFirst { stream ->
            stream.displayServerLabel().equals(cleanedTitle, ignoreCase = true)
        }
        if (titleIdx >= 0) return titleIdx
    }
    return -1
}

@Composable
internal fun VideoQualityChipRow(
    selected: VideoQualityOption,
    onSelect: (VideoQualityOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(VideoQualityOption.entries, key = { it.key }) { option ->
            val active = option == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(NuvioTokens.Radius.full))
                    .background(
                        if (active) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
                    )
                    .border(
                        0.75.dp,
                        if (active) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f),
                        RoundedCornerShape(NuvioTokens.Radius.full),
                    )
                    .clickable { if (!active) onSelect(option) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = option.label,
                    color = if (active) Color.White else Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
internal fun AnimeAudioBucketToggle(
    dubSelected: Boolean,
    subCount: Int,
    dubCount: Int,
    onSelectDub: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(NuvioTokens.Radius.full))
            .background(Color.White.copy(alpha = 0.08f))
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(NuvioTokens.Radius.full))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(
            false to "SUB ($subCount)",
            true to "DUB ($dubCount)",
        ).forEach { (isDub, label) ->
            val active = dubSelected == isDub
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(NuvioTokens.Radius.full))
                    .background(if (active) Color.White else Color.Transparent)
                    .clickable { if (!active) onSelectDub(isDub) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) Color.Black else Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun Modifier.nuvioGlassSurface(
    shape: Shape,
    @Suppress("UNUSED_PARAMETER") hazeState: HazeState?,
    fillColor: Color,
    borderColor: Color,
    borderWidth: Dp = 0.75.dp,
): Modifier = this
    .clip(shape)
    // Use a single-pass specular frosted glass fill instead of 15+ per-item RenderEffect blurs
    // inside scrolling portrait lists so playback + scrolling stays smooth with low GPU load.
    .background(
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.08f),
                Color.Transparent,
            ),
        ),
    )
    .background(fillColor)
    .border(borderWidth, borderColor, shape)

@Composable
internal fun PlayerPortraitCompanion(
    title: String,
    overview: String?,
    genres: List<String>,
    /** Title logo (the stylised "3D" wordmark); plain [title] text is the fallback. */
    logoUrl: String? = null,
    trailers: List<MetaTrailer> = emptyList(),
    cast: List<MetaPerson> = emptyList(),
    networks: List<MetaCompany> = emptyList(),
    isSeries: Boolean,
    activeSeasonNumber: Int?,
    activeEpisodeNumber: Int?,
    activeEpisodeTitle: String?,
    activeServerLabel: String,
    isExtractingStream: Boolean,
    isLocalPlayback: Boolean = false,
    allServers: List<StreamItem>,
    isSourcesLoading: Boolean,
    activeSourceUrl: String,
    activeVortexEmbedUrl: String?,
    activeStreamTitle: String,
    episodes: List<MetaVideo>,
    parentMetaType: String,
    parentMetaId: String,
    progressByVideoId: Map<String, WatchProgressEntry>,
    watchedKeys: Set<String>,
    blurUnwatchedEpisodes: Boolean,
    recommendations: List<MetaPreview>,
    isMetaLoading: Boolean,
    onServerSelected: (StreamItem) -> Unit,
    onReloadServers: () -> Unit,
    onEpisodeSelected: (MetaVideo) -> Unit,
    onOpenAllEpisodes: () -> Unit,
    onRecommendationClick: (MetaPreview) -> Unit,
    onShare: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onOpenSourcesPanel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val glassHazeState = rememberHazeState()
    var descriptionExpanded by remember { mutableStateOf(false) }

    val groupedEpisodes = remember(episodes) {
        episodes
            .filter {
                (it.season != null || it.episode != null) &&
                    com.rajatsolankii.vortex.features.player.skip.PlayerNextEpisodeRules.hasEpisodeAired(it.released)
            }
            .groupBy { it.season?.coerceAtLeast(0) ?: 0 }
    }
    val availableSeasons = remember(groupedEpisodes) {
        groupedEpisodes.keys.filter { it > 0 }.sorted() + groupedEpisodes.keys.filter { it == 0 }
    }
    var selectedSeason by remember(activeSeasonNumber, availableSeasons) {
        mutableIntStateOf(
            when {
                activeSeasonNumber != null && activeSeasonNumber in availableSeasons -> activeSeasonNumber
                availableSeasons.isNotEmpty() -> availableSeasons.first()
                else -> 1
            },
        )
    }
    val seasonEpisodes = remember(groupedEpisodes, selectedSeason) {
        (groupedEpisodes[selectedSeason] ?: emptyList()).sortedBy { it.episode ?: 0 }
    }

    val initialEpisodeIndex = remember(seasonEpisodes, selectedSeason, activeSeasonNumber, activeEpisodeNumber) {
        if (selectedSeason == activeSeasonNumber && activeEpisodeNumber != null) {
            seasonEpisodes.indexOfFirst { it.season == activeSeasonNumber && it.episode == activeEpisodeNumber }
                .coerceAtLeast(0)
        } else {
            0
        }
    }
    val episodeRowState = rememberLazyListState(initialFirstVisibleItemIndex = initialEpisodeIndex)
    var positionedEpisodeSeason by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(selectedSeason, seasonEpisodes, activeSeasonNumber, activeEpisodeNumber) {
        if (seasonEpisodes.isEmpty()) return@LaunchedEffect
        val activeIdx = if (selectedSeason == activeSeasonNumber && activeEpisodeNumber != null) {
            seasonEpisodes.indexOfFirst { it.season == activeSeasonNumber && it.episode == activeEpisodeNumber }
        } else {
            -1
        }
        if (activeIdx >= 0) {
            val isJump = positionedEpisodeSeason != selectedSeason ||
                kotlin.math.abs(episodeRowState.firstVisibleItemIndex - activeIdx) > 3
            if (isJump) {
                episodeRowState.scrollToItem(activeIdx)
            } else if (episodeRowState.firstVisibleItemIndex != activeIdx) {
                episodeRowState.animateScrollToItem(activeIdx)
            }
            positionedEpisodeSeason = selectedSeason
        }
    }

    Box(
        modifier = modifier.background(tokens.colors.background),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            // Subtle hairline glow separating the video frame from the companion sheet
            item(key = "top_divider") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.16f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }

            // 1. Now Playing Header, Status Pills & Quick Actions (compact, editorial left-aligned)
            item(key = "header") {
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)
                        .animateContentSize(
                            animationSpec = tween(
                                durationMillis = NuvioTokens.Motion.normalMillis,
                                easing = NuvioTokens.Motion.standard,
                            ),
                        ),
                ) {
                    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!logoUrl.isNullOrBlank() && !logoFailed) {
                            AsyncImage(
                                model = logoUrl,
                                contentDescription = title,
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.Center,
                                onError = { logoFailed = true },
                                modifier = Modifier
                                    .fillMaxWidth(0.56f)
                                    .height(42.dp),
                            )
                        } else {
                            Text(
                                text = title,
                                color = tokens.colors.textPrimary,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (isSeries && activeSeasonNumber != null && activeEpisodeNumber != null) {
                            Box(
                                modifier = Modifier.nuvioGlassSurface(
                                    shape = RoundedCornerShape(NuvioTokens.Radius.full),
                                    hazeState = glassHazeState,
                                    fillColor = tokens.colors.accent.copy(alpha = 0.22f),
                                    borderColor = tokens.colors.accent.copy(alpha = 0.48f),
                                    borderWidth = tokens.borders.hairline,
                                ).padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "S$activeSeasonNumber E$activeEpisodeNumber",
                                    color = tokens.colors.accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.nuvioGlassSurface(
                                shape = RoundedCornerShape(NuvioTokens.Radius.full),
                                hazeState = glassHazeState,
                                fillColor = Color(0xFF1C1C1E).copy(alpha = 0.62f),
                                borderColor = Color.White.copy(alpha = 0.14f),
                                borderWidth = tokens.borders.hairline,
                            ).padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isLocalPlayback) tokens.colors.success else tokens.colors.accent),
                            )
                            Text(
                                text = activeServerLabel,
                                color = tokens.colors.textPrimary.copy(alpha = 0.9f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        if (onDownload != null && !isLocalPlayback) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .nuvioGlassSurface(
                                        shape = CircleShape,
                                        hazeState = glassHazeState,
                                        fillColor = Color.White.copy(alpha = 0.08f),
                                        borderColor = Color.White.copy(alpha = 0.14f),
                                    )
                                    .clickable(onClick = onDownload),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download",
                                    tint = tokens.colors.textPrimary,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                        if (onShare != null) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .nuvioGlassSurface(
                                        shape = CircleShape,
                                        hazeState = glassHazeState,
                                        fillColor = Color.White.copy(alpha = 0.08f),
                                        borderColor = Color.White.copy(alpha = 0.14f),
                                    )
                                    .clickable(onClick = onShare),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "Share",
                                    tint = tokens.colors.textPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    val secondaryLine = when {
                        isSeries && !activeEpisodeTitle.isNullOrBlank() -> activeEpisodeTitle
                        genres.isNotEmpty() -> genres.take(3).joinToString(" · ")
                        else -> null
                    }
                    if (!secondaryLine.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = secondaryLine,
                            color = tokens.colors.textSecondary,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (!overview.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Column(modifier = Modifier.clickable { descriptionExpanded = !descriptionExpanded }) {
                            Text(
                                text = overview,
                                color = tokens.colors.textSecondary.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 18.sp,
                                maxLines = if (descriptionExpanded) 10 else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (overview.length > 100) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (descriptionExpanded) "Show less" else "Read more",
                                    color = tokens.colors.accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            // Clean divider before Servers
            item(key = "header_divider") {
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(0.75.dp)
                        .background(Color.White.copy(alpha = 0.07f)),
                )
                Spacer(Modifier.height(14.dp))
            }

            // 3. All Servers Strip (with clean adaptive SUB / DUB toggle for anime & provider/quality ordering)
            item(key = "servers_section") {
                val cleanServers = remember(allServers) {
                    allServers.filterNot { stream ->
                        com.rajatsolankii.vortex.features.addons.PenguPlaySource.isPromoStream(stream.addonId, stream)
                    }
                }
                val isAnimeServers = remember(cleanServers) {
                    com.rajatsolankii.vortex.features.vortex.VortexAnimeServerRegistry.hasAnimeStreams(cleanServers)
                }
                val initialDub = remember(activeVortexEmbedUrl, activeSourceUrl) {
                    val activeSpec = com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend.parseStreamUrl(
                        activeVortexEmbedUrl ?: activeSourceUrl,
                    )
                    activeSpec?.audio.equals("dub", ignoreCase = true)
                }
                var dubSelected by remember(parentMetaId, activeSeasonNumber, activeEpisodeNumber) {
                    mutableStateOf(initialDub)
                }
                var selectedAddonFilter by remember(parentMetaId, activeSeasonNumber, activeEpisodeNumber) {
                    mutableStateOf<String?>(null)
                }
                // Hidden by default; tap the Servers header to expand via dropdown.
                var serversExpanded by rememberSaveable(parentMetaId, activeSeasonNumber, activeEpisodeNumber) {
                    mutableStateOf(false)
                }
                val selectedQuality by VideoQualitySettings.quality.collectAsState()
                LaunchedEffect(Unit) { VideoQualitySettings.ensureLoaded() }
                val providerTabs = remember(cleanServers) {
                    cleanServers
                        .groupBy { it.addonId }
                        .map { (addonId, list) ->
                            val label = list.firstOrNull()?.addonName?.takeIf { it.isNotBlank() } ?: addonId
                            addonId to label
                        }
                }
                val rankedVisible = remember(cleanServers, isAnimeServers, dubSelected, selectedQuality, selectedAddonFilter, isSeries) {
                    val byAddon = if (selectedAddonFilter != null && cleanServers.any { it.addonId == selectedAddonFilter }) {
                        cleanServers.filter { it.addonId == selectedAddonFilter }
                    } else {
                        cleanServers
                    }
                    if (isAnimeServers) {
                        val bucketed = com.rajatsolankii.vortex.features.vortex.VortexAnimeServerRegistry.filterByAudioBucket(
                            byAddon,
                            dubSelected = dubSelected,
                        )
                        val animeSorted = com.rajatsolankii.vortex.features.vortex.VortexAnimeServerRegistry.sortByQuality(
                            bucketed,
                            selectedQuality,
                        )
                        val (animeList, externalList) = animeSorted.partition {
                            com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend.isAnimeStreamUrl(it.playableDirectUrl)
                        }
                        val animeRanked = animeList.mapIndexed { idx, stream ->
                            BestServerRanker.rank(
                                streams = listOf(stream),
                                preferredQuality = selectedQuality,
                                isEpisode = isSeries,
                            ).first().copy(originalIndex = idx, isBestMatch = idx == 0)
                        }
                        val externalRanked = BestServerRanker.rank(
                            streams = externalList,
                            preferredQuality = selectedQuality,
                            isEpisode = isSeries,
                        ).map { it.copy(isBestMatch = animeRanked.isEmpty() && it.isBestMatch) }
                        animeRanked + externalRanked
                    } else {
                        val filteredByQuality = filterStreamsByExactQuality(
                            streams = byAddon,
                            quality = selectedQuality,
                        )
                        BestServerRanker.rank(
                            streams = filteredByQuality,
                            preferredQuality = selectedQuality,
                            isEpisode = isSeries,
                        )
                    }
                }
                val visibleServers = remember(rankedVisible) { rankedVisible.map { it.stream } }
                val bestOption = remember(rankedVisible) { rankedVisible.firstOrNull { it.isBestMatch } }
                val selectedServerIndex = remember(
                    visibleServers,
                    activeSourceUrl,
                    activeVortexEmbedUrl,
                    activeStreamTitle,
                ) {
                    resolveSelectedServerIndex(
                        allServers = visibleServers,
                        activeSourceUrl = activeSourceUrl,
                        activeVortexEmbedUrl = activeVortexEmbedUrl,
                        activeStreamTitle = activeStreamTitle,
                    )
                }
                val subCount = remember(cleanServers, isAnimeServers) {
                    if (isAnimeServers) com.rajatsolankii.vortex.features.vortex.VortexAnimeServerRegistry.filterByAudioBucket(cleanServers, false).size else 0
                }
                val dubCount = remember(cleanServers, isAnimeServers) {
                    if (isAnimeServers) com.rajatsolankii.vortex.features.vortex.VortexAnimeServerRegistry.filterByAudioBucket(cleanServers, true).size else 0
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { serversExpanded = !serversExpanded }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(16.dp)
                            .clip(CircleShape)
                            .background(tokens.colors.accent),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Servers",
                        color = tokens.colors.textPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    )
                    Spacer(Modifier.width(8.dp))
                    if (isAnimeServers && serversExpanded) {
                        AnimeAudioBucketToggle(
                            dubSelected = dubSelected,
                            subCount = subCount,
                            dubCount = dubCount,
                            onSelectDub = { dubSelected = it },
                        )
                    } else {
                        Text(
                            text = when {
                                visibleServers.isNotEmpty() -> {
                                    val summary = bestOption?.serverName?.let { "$it · ${visibleServers.size}" }
                                        ?: "${visibleServers.size} servers"
                                    summary
                                }
                                isLocalPlayback && !isSourcesLoading -> "Playing offline"
                                else -> "Searching..."
                            },
                            color = tokens.colors.textMuted,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (isSourcesLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = tokens.colors.textPrimary,
                        )
                        Spacer(Modifier.width(6.dp))
                    } else if (serversExpanded) {
                        IconButton(
                            onClick = onReloadServers,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reload servers",
                                tint = tokens.colors.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Icon(
                        imageVector = if (serversExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (serversExpanded) "Hide servers" else "Show servers",
                        tint = tokens.colors.textSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                AnimatedVisibility(
                    visible = serversExpanded,
                    enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
                ) {
                    Column {
                        Spacer(Modifier.height(10.dp))

                        if (bestOption != null && selectedServerIndex != 0 && !isLocalPlayback) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFFF59E0B))
                                    .clickable { onServerSelected(bestOption.stream) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color(0xFF141006),
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Play best for this device",
                                        color = Color(0xFF141006),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            bestOption.qualityLabel,
                                            bestOption.codecLabel,
                                            bestOption.sizeLabel,
                                            bestOption.serverName,
                                        ).joinToString(" · "),
                                        color = Color(0xFF141006).copy(alpha = 0.80f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }

                        if (providerTabs.size > 1) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                item(key = "provider_all") {
                                    val active = selectedAddonFilter == null
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(NuvioTokens.Radius.full))
                                            .background(if (active) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                                            .border(
                                                0.75.dp,
                                                if (active) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f),
                                                RoundedCornerShape(NuvioTokens.Radius.full),
                                            )
                                            .clickable { selectedAddonFilter = null }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "All (${cleanServers.size})",
                                            color = if (active) Color.White else Color.White.copy(alpha = 0.72f),
                                            fontSize = 11.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                                items(providerTabs, key = { it.first }) { (addonId, addonLabel) ->
                                    val active = selectedAddonFilter == addonId
                                    val count = cleanServers.count { it.addonId == addonId }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(NuvioTokens.Radius.full))
                                            .background(if (active) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                                            .border(
                                                0.75.dp,
                                                if (active) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f),
                                                RoundedCornerShape(NuvioTokens.Radius.full),
                                            )
                                            .clickable { selectedAddonFilter = if (active) null else addonId }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "$addonLabel ($count)",
                                            color = if (active) Color.White else Color.White.copy(alpha = 0.72f),
                                            fontSize = 11.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        if (rankedVisible.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .nuvioGlassSurface(
                                        shape = RoundedCornerShape(NuvioTokens.Radius.lg),
                                        hazeState = glassHazeState,
                                        fillColor = Color(0xFF1C1C1E).copy(alpha = 0.52f),
                                        borderColor = Color.White.copy(alpha = 0.12f),
                                    )
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                Text(
                                    text = when {
                                        isSourcesLoading -> "Fetching servers..."
                                        isLocalPlayback -> "Playing downloaded file offline. Tap Refresh to browse online servers."
                                        selectedQuality != VideoQualityOption.AUTO -> "No ${selectedQuality.label} servers confirmed for this title."
                                        else -> "No servers reported yet — tap Refresh to retry."
                                    },
                                    color = tokens.colors.textSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                itemsIndexed(
                                    items = rankedVisible,
                                    key = { idx, item ->
                                        "${item.stream.addonId}:${item.stream.playableDirectUrl ?: item.stream.externalUrl ?: item.serverName}#$idx"
                                    },
                                ) { idx, ranked ->
                                    val stream = ranked.stream
                                    val isSelected = idx == selectedServerIndex
                                    val chipStream = if (com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend.isAnimeStreamUrl(stream.playableDirectUrl)) {
                                        val compact = com.rajatsolankii.vortex.features.vortex.VortexAnimeServerRegistry.compactLabelFor(stream)
                                        stream.copy(name = compact, title = compact)
                                    } else {
                                        stream
                                    }
                                    ServerChipCard(
                                        stream = chipStream,
                                        ranked = ranked,
                                        isSelected = isSelected,
                                        isExtracting = isSelected && isExtractingStream,
                                        hazeState = glassHazeState,
                                        onClick = { onServerSelected(stream) },
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            // 4. Seasons, then that season's episodes
            if ((isSeries || episodes.isNotEmpty()) && availableSeasons.size > 1) {
                item(key = "seasons_section") {
                    CompanionSectionHeader(title = "Seasons", count = "${availableSeasons.size} seasons")
                    Spacer(Modifier.height(10.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(availableSeasons, key = { it }) { season ->
                                val selected = season == selectedSeason
                                val chipFill by animateColorAsState(
                                    targetValue = if (selected) {
                                        Color.White.copy(alpha = 0.16f)
                                    } else {
                                        Color(0xFF1C1C1E).copy(alpha = 0.48f)
                                    },
                                    animationSpec = tween(
                                        durationMillis = NuvioTokens.Motion.normalMillis,
                                        easing = NuvioTokens.Motion.standard,
                                    ),
                                    label = "seasonFill",
                                )
                                val chipBorder by animateColorAsState(
                                    targetValue = if (selected) {
                                        Color.White.copy(alpha = 0.42f)
                                    } else {
                                        Color.White.copy(alpha = 0.12f)
                                    },
                                    animationSpec = tween(
                                        durationMillis = NuvioTokens.Motion.normalMillis,
                                        easing = NuvioTokens.Motion.standard,
                                    ),
                                    label = "seasonBorder",
                                )
                                Box(
                                    modifier = Modifier
                                        .nuvioGlassSurface(
                                            shape = RoundedCornerShape(NuvioTokens.Radius.full),
                                            hazeState = glassHazeState,
                                            fillColor = chipFill,
                                            borderColor = chipBorder,
                                        )
                                        .clickable { selectedSeason = season }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = if (season == 0) "Specials" else "Season $season",
                                        color = if (selected) tokens.colors.textPrimary else tokens.colors.textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    Spacer(Modifier.height(20.dp))
                }
            }
            if (isSeries || episodes.isNotEmpty()) {
                item(key = "episodes_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .clip(CircleShape)
                                .background(tokens.colors.accent),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Episodes",
                            color = tokens.colors.textPrimary,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        )
                        if (seasonEpisodes.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${seasonEpisodes.size}",
                                color = tokens.colors.textMuted,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Row(
                            modifier = Modifier
                                .nuvioGlassSurface(
                                    shape = RoundedCornerShape(NuvioTokens.Radius.full),
                                    hazeState = glassHazeState,
                                    fillColor = Color(0xFF1C1C1E).copy(alpha = 0.56f),
                                    borderColor = Color.White.copy(alpha = 0.14f),
                                )
                                .clickable(onClick = onOpenAllEpisodes)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.List,
                                contentDescription = null,
                                tint = tokens.colors.textPrimary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Full list",
                                color = tokens.colors.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                }

                item(key = "episodes_carousel") {
                    if (seasonEpisodes.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .nuvioGlassSurface(
                                    shape = RoundedCornerShape(NuvioTokens.Radius.lg),
                                    hazeState = glassHazeState,
                                    fillColor = Color(0xFF1C1C1E).copy(alpha = 0.52f),
                                    borderColor = Color.White.copy(alpha = 0.12f),
                                )
                                .padding(14.dp),
                        ) {
                            Text(
                                text = if (isMetaLoading) "Loading episodes..." else "No episodes available for this season.",
                                color = tokens.colors.textSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    } else {
                        LazyRow(
                            state = episodeRowState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            itemsIndexed(
                                items = seasonEpisodes,
                                key = { idx, ep -> "${ep.season}:${ep.episode}:${ep.id}#$idx" },
                            ) { _, episode ->
                                val isCurrent = episode.season == activeSeasonNumber &&
                                    episode.episode == activeEpisodeNumber
                                val epVideoId = buildPlaybackVideoId(
                                    parentMetaId = parentMetaId,
                                    seasonNumber = episode.season,
                                    episodeNumber = episode.episode,
                                    fallbackVideoId = episode.id,
                                )
                                val progressEntry = progressByVideoId[epVideoId]
                                val isWatched = progressEntry?.isEffectivelyCompleted == true ||
                                    WatchingState.isEpisodeWatched(
                                        watchedKeys = watchedKeys,
                                        metaType = parentMetaType,
                                        metaId = parentMetaId,
                                        episode = episode,
                                    )
                                val progressFraction = (progressEntry?.progressPercent ?: 0f) / 100f
                                PortraitEpisodeCard(
                                    episode = episode,
                                    isCurrent = isCurrent,
                                    isWatched = isWatched,
                                    progressFraction = progressFraction.coerceIn(0f, 1f),
                                    blurThumbnail = blurUnwatchedEpisodes && !isWatched,
                                    hazeState = glassHazeState,
                                    onClick = { onEpisodeSelected(episode) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }

            // 5. Trailers
            if (trailers.isNotEmpty()) {
                item(key = "trailers_section") {
                    CompanionSectionHeader(title = "Trailers", count = "${trailers.size}")
                    Spacer(Modifier.height(10.dp))
                    val uriHandler = LocalUriHandler.current
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(trailers, key = { "trailer_${it.id}_${it.key}" }) { trailer ->
                            CompanionTrailerCard(
                                trailer = trailer,
                                onClick = { trailerWatchUrl(trailer)?.let(uriHandler::openUri) },
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }

            // 6. Cast (shows circular photos when available, sleek monogram pills when no photo URLs exist)
            if (cast.isNotEmpty()) {
                val hasCastPhotos = cast.any { !it.photo.isNullOrBlank() }
                item(key = "cast_section") {
                    CompanionSectionHeader(title = "Cast", count = "${cast.size}")
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (hasCastPhotos) 14.dp else 8.dp),
                    ) {
                        itemsIndexed(cast.take(30), key = { idx, person -> "cast_${person.name}#$idx" }) { _, person ->
                            if (hasCastPhotos) CompanionCastCard(person) else CompanionCastPill(person)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }

            // 7. Network / studios
            if (networks.isNotEmpty()) {
                item(key = "network_section") {
                    CompanionSectionHeader(title = if (isSeries) "Network" else "Studios", count = null)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(networks, key = { idx, company -> "network_${company.name}#$idx" }) { _, company ->
                            CompanionCompanyCard(company)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }

            // 8. Recommendations ("More Like This") — falls back to cached Cinemeta similar titles when meta lacks them
            item(key = "recommendations_block") {
                val fallbackRecs by produceState<List<MetaPreview>>(
                    initialValue = emptyList(),
                    parentMetaId,
                    parentMetaType,
                    recommendations.isEmpty(),
                    genres,
                    isMetaLoading,
                ) {
                    if (recommendations.isNotEmpty() || isMetaLoading || VortexAnimeBackend.isAnilistId(parentMetaId)) {
                        value = emptyList()
                        return@produceState
                    }
                    value = CinemetaApi.similarTitles(
                        type = parentMetaType,
                        excludeImdbId = parentMetaId,
                        genres = genres,
                        limit = 12,
                    ).mapNotNull { CinemetaApi.toMetaPreview(it, parentMetaType) }
                }
                val resolvedRecs = recommendations.ifEmpty { fallbackRecs }
                Column {
                    CompanionSectionHeader(
                        title = "More Like This",
                        count = if (resolvedRecs.isNotEmpty()) "${resolvedRecs.size} picks" else null,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (resolvedRecs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .nuvioGlassSurface(
                                    shape = RoundedCornerShape(NuvioTokens.Radius.lg),
                                    hazeState = glassHazeState,
                                    fillColor = Color(0xFF1C1C1E).copy(alpha = 0.52f),
                                    borderColor = Color.White.copy(alpha = 0.12f),
                                )
                                .padding(14.dp),
                        ) {
                            Text(
                                text = if (isMetaLoading) "Loading recommendations..." else "No recommendations found for this title.",
                                color = tokens.colors.textSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(
                                items = resolvedRecs,
                                key = { item -> "rec_${item.id}_${item.name}" },
                            ) { item ->
                                PortraitRecommendationCard(
                                    item = item,
                                    onClick = { onRecommendationClick(item) },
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
private fun QuickActionPill(
    label: String,
    icon: ImageVector? = null,
    painter: Painter? = null,
    hazeState: HazeState? = null,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Row(
        modifier = Modifier
            .nuvioGlassSurface(
                shape = RoundedCornerShape(NuvioTokens.Radius.full),
                hazeState = hazeState,
                fillColor = Color(0xFF1C1C1E).copy(alpha = 0.54f),
                borderColor = Color.White.copy(alpha = 0.14f),
                borderWidth = tokens.borders.hairline,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (painter != null) {
            Icon(
                painter = painter,
                contentDescription = label,
                tint = tokens.colors.textPrimary,
                modifier = Modifier.size(16.dp),
            )
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tokens.colors.textPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = label,
            color = tokens.colors.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun ServerChipCard(
    stream: StreamItem,
    ranked: RankedStreamOption? = null,
    isSelected: Boolean,
    isExtracting: Boolean,
    hazeState: HazeState? = null,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val label = stream.displayServerLabel()
    val qualityLabel = ranked?.qualityLabel ?: remember(stream) { detectStreamQualityLabel(stream) }
    val subtitle = ranked?.summary?.takeIf { it.isNotBlank() }
        ?: stream.streamSubtitle
            ?.lineSequence()
            ?.firstOrNull { it.isNotBlank() && !it.equals(label, ignoreCase = true) }
        ?: stream.addonName
    val isBestMatch = ranked?.isBestMatch == true
    val badgeText = when {
        isExtracting -> "Loading"
        isSelected -> "Playing"
        isBestMatch -> "Best match"
        else -> qualityLabel
    }
    val cardFill by animateColorAsState(
        targetValue = when {
            isSelected -> Color.White.copy(alpha = 0.16f)
            isBestMatch -> Color(0xFFF59E0B).copy(alpha = 0.14f)
            else -> Color(0xFF1A1A1F).copy(alpha = 0.65f)
        },
        animationSpec = tween(
            durationMillis = NuvioTokens.Motion.normalMillis,
            easing = NuvioTokens.Motion.standard,
        ),
        label = "serverFill",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isExtracting || isSelected -> Color.White.copy(alpha = 0.55f)
            isBestMatch -> Color(0xFFF59E0B).copy(alpha = 0.60f)
            else -> Color.White.copy(alpha = 0.10f)
        },
        animationSpec = tween(
            durationMillis = NuvioTokens.Motion.normalMillis,
            easing = NuvioTokens.Motion.standard,
        ),
        label = "serverBorder",
    )

    Column(
        modifier = Modifier
            .width(184.dp)
            .nuvioGlassSurface(
                shape = RoundedCornerShape(14.dp),
                hazeState = hazeState,
                fillColor = cardFill,
                borderColor = borderColor,
                borderWidth = if (isSelected || isBestMatch) 1.dp else 0.7.dp,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                color = tokens.colors.textPrimary,
                fontSize = 12.5.sp,
                fontWeight = if (isSelected || isBestMatch) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (badgeText != null) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(NuvioTokens.Radius.full))
                        .background(
                            when {
                                isSelected -> Color.White
                                isBestMatch -> Color(0xFFF59E0B)
                                else -> Color.White.copy(alpha = 0.14f)
                            },
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badgeText,
                        color = if (isSelected || isBestMatch) Color(0xFF141006) else Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = subtitle,
            color = tokens.colors.textMuted,
            fontSize = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PortraitEpisodeCard(
    episode: MetaVideo,
    isCurrent: Boolean,
    isWatched: Boolean,
    progressFraction: Float,
    blurThumbnail: Boolean,
    hazeState: HazeState? = null,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val thumb = episode.thumbnail ?: episode.seasonPoster
    val displayTitle = (localizedEpisodeTitle(episode.title, episode.episode) ?: episode.title)
        .ifBlank { "Episode ${episode.episode ?: 1}" }
    val cardShape = RoundedCornerShape(16.dp)
    val cardFill by animateColorAsState(
        targetValue = if (isCurrent) {
            tokens.colors.accent.copy(alpha = 0.14f)
        } else {
            Color(0xFF18181D).copy(alpha = 0.72f)
        },
        animationSpec = tween(
            durationMillis = NuvioTokens.Motion.normalMillis,
            easing = NuvioTokens.Motion.standard,
        ),
        label = "epFill",
    )
    val cardBorder by animateColorAsState(
        targetValue = if (isCurrent) tokens.colors.accent.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.10f),
        animationSpec = tween(
            durationMillis = NuvioTokens.Motion.normalMillis,
            easing = NuvioTokens.Motion.standard,
        ),
        label = "epBorder",
    )

    Column(
        modifier = Modifier
            .width(214.dp)
            .nuvioGlassSurface(
                shape = cardShape,
                hazeState = hazeState,
                fillColor = cardFill,
                borderColor = cardBorder,
                borderWidth = if (isCurrent) 1.25.dp else 0.75.dp,
            )
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(tokens.colors.surface),
        ) {
            if (!thumb.isNullOrBlank()) {
                val platformContext = coil3.compose.LocalPlatformContext.current
                val thumbRequest = remember(thumb, platformContext) {
                    coil3.request.ImageRequest.Builder(platformContext)
                        .data(thumb)
                        .size(420, 236)
                        .build()
                }
                AsyncImage(
                    model = thumbRequest,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .let { if (blurThumbnail) it.blur(16.dp) else it },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(NuvioTokens.Radius.full))
                    .background(Color.Black.copy(alpha = 0.56f))
                    .border(tokens.borders.hairline, Color.White.copy(alpha = 0.16f), RoundedCornerShape(NuvioTokens.Radius.full))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "E${episode.episode ?: 1}",
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(NuvioTokens.Radius.full))
                        .background(tokens.colors.accent)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "PLAYING",
                        color = tokens.colors.onAccent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.6.sp,
                    )
                }
            } else if (isWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(tokens.colors.success.copy(alpha = 0.90f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Watched",
                        tint = Color.Black,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (progressFraction > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.18f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction)
                            .height(3.dp)
                            .background(tokens.colors.accent),
                    )
                }
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = displayTitle,
                color = tokens.colors.textPrimary,
                fontSize = 12.5.sp,
                fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 2,
                lineHeight = 16.sp,
                overflow = TextOverflow.Ellipsis,
            )
            val releasedText = episode.released?.take(10) ?: episode.overview
            if (!releasedText.isNullOrBlank()) {
                Text(
                    text = releasedText,
                    color = tokens.colors.textMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PortraitRecommendationCard(
    item: MetaPreview,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .width(132.dp)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(tokens.colors.surfaceCard)
                .border(0.75.dp, Color.White.copy(alpha = 0.09f), shape),
        ) {
            AsyncImage(
                model = item.poster ?: item.banner,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.50f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.88f),
                        ),
                    ),
            )
            com.rajatsolankii.vortex.features.home.components.RatingBadge(
                rating = item.imdbRating,
                modifier = Modifier.align(Alignment.TopEnd).padding(7.dp),
            )
            Text(
                text = item.name,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 2,
                lineHeight = 14.sp,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
        val subtitle = listOfNotNull(
            item.releaseInfo?.take(4)?.takeIf(String::isNotBlank),
            item.genres.firstOrNull(),
        ).joinToString(" · ")
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = tokens.colors.textMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun CompanionSectionHeader(title: String, count: String?) {
    val tokens = MaterialTheme.nuvio
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(CircleShape)
                .background(tokens.colors.accent),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            color = tokens.colors.textPrimary,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
        )
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = count,
                color = tokens.colors.textMuted,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

private fun trailerWatchUrl(trailer: MetaTrailer): String? =
    when {
        trailer.site.equals("YouTube", ignoreCase = true) && trailer.key.isNotBlank() ->
            "https://www.youtube.com/watch?v=${trailer.key}"
        trailer.key.startsWith("http") -> trailer.key
        else -> null
    }

@Composable
private fun CompanionTrailerCard(trailer: MetaTrailer, onClick: () -> Unit) {
    val tokens = MaterialTheme.nuvio
    Column(
        modifier = Modifier
            .width(220.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1A1A1F))
                .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (trailer.site.equals("YouTube", ignoreCase = true) && trailer.key.isNotBlank()) {
                AsyncImage(
                    model = "https://img.youtube.com/vi/${trailer.key}/hqdefault.jpg",
                    contentDescription = trailer.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.94f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFF0E0E10))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = trailer.name,
            color = tokens.colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompanionCastPill(person: MetaPerson) {
    val tokens = MaterialTheme.nuvio
    val initials = remember(person.name) {
        person.name.trim().split(' ').filter(String::isNotBlank).take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "?" }
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0xFF1A1A1F))
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape)
            .padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(tokens.colors.accent.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initials,
                color = tokens.colors.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        Column {
            Text(
                text = person.name,
                color = tokens.colors.textPrimary,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!person.role.isNullOrBlank()) {
                Text(
                    text = person.role,
                    color = tokens.colors.textMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CompanionCastCard(person: MetaPerson) {
    val tokens = MaterialTheme.nuvio
    Column(
        modifier = Modifier.width(84.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(Color(0xFF1C1C1E))
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (!person.photo.isNullOrBlank()) {
                AsyncImage(
                    model = person.photo,
                    contentDescription = person.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = person.name.take(1).uppercase(),
                    color = tokens.colors.textSecondary,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = person.name,
            color = tokens.colors.textPrimary,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (!person.role.isNullOrBlank()) {
            Text(
                text = person.role,
                color = tokens.colors.textMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CompanionCompanyCard(company: MetaCompany) {
    Box(
        modifier = Modifier
            .height(54.dp)
            .width(116.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFEAEAEF))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (!company.logo.isNullOrBlank()) {
            AsyncImage(
                model = company.logo,
                contentDescription = company.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = company.name,
                color = Color.Black,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
