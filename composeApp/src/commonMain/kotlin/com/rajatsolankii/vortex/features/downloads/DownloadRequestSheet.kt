package com.rajatsolankii.vortex.features.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajatsolankii.vortex.core.ui.NuvioBottomSheetActionRow
import com.rajatsolankii.vortex.core.ui.NuvioBottomSheetDivider
import com.rajatsolankii.vortex.core.ui.NuvioModalBottomSheet
import com.rajatsolankii.vortex.core.ui.NuvioTokens
import com.rajatsolankii.vortex.core.ui.dismissNuvioBottomSheet
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.nuvioSafeBottomPadding
import com.rajatsolankii.vortex.features.details.MetaDetailsRepository
import com.rajatsolankii.vortex.features.details.MetaVideo
import com.rajatsolankii.vortex.features.player.AnimeAudioBucketToggle
import com.rajatsolankii.vortex.features.player.VideoQualityOption
import com.rajatsolankii.vortex.features.settings.ContentFilterSettings
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What a Download sheet was opened for. */
sealed interface DownloadRequest {
    val title: DownloadTitleRef

    /** A movie. */
    data class Movie(override val title: DownloadTitleRef) : DownloadRequest

    /** Fixed episodes, for example one episode or a whole season picked on the details screen. */
    data class Episodes(
        override val title: DownloadTitleRef,
        val episodes: List<DownloadEpisodeRef>,
        val label: String,
    ) : DownloadRequest

    /** A series opened from a poster: the sheet loads its seasons and lets the user pick one. */
    data class PickSeason(override val title: DownloadTitleRef) : DownloadRequest
}

internal fun seasonDownloadLabel(season: Int): String = if (season == 0) "Specials" else "Season $season"

/** Episodes of [season] that can be played (aired) and so downloaded. */
internal fun List<MetaVideo>.downloadableEpisodes(season: Int): List<DownloadEpisodeRef> =
    filter { it.season == season && it.available }
        .sortedBy { it.episode ?: 0 }
        .map { it.toDownloadEpisodeRef() }

private val ANIME_DOWNLOAD_QUALITY_OPTIONS = listOf(
    VideoQualityOption.AUTO,
    VideoQualityOption.Q1080,
    VideoQualityOption.Q720,
    VideoQualityOption.Q480,
    VideoQualityOption.Q360,
)

/**
 * Asks which server to download from, then starts [BulkDownloads]. For [DownloadRequest.PickSeason]
 * it first loads the series and shows a season picker. For anime titles it exposes the full Sub/Dub
 * server registry, quality sorting, `Auto (Fastest)`, and automatic matching-audio fallback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadRequestSheet(
    request: DownloadRequest,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismiss: () -> Unit = {
        scope.launch { dismissNuvioBottomSheet(sheetState = sheetState, onDismiss = onDismiss) }
    }

    var seasons by remember(request) { mutableStateOf<Map<Int, List<DownloadEpisodeRef>>?>(null) }
    var loadFailed by remember(request) { mutableStateOf(false) }
    var selectedSeason by remember(request) { mutableStateOf<Int?>(null) }

    if (request is DownloadRequest.PickSeason) {
        LaunchedEffect(request) {
            val meta = try {
                MetaDetailsRepository.peek(request.title.type, request.title.metaId)
                    ?: MetaDetailsRepository.fetch(request.title.type, request.title.metaId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            val grouped = meta?.videos.orEmpty()
                .mapNotNull { it.season }
                .distinct()
                .associateWith { season -> meta?.videos.orEmpty().downloadableEpisodes(season) }
                .filterValues { it.isNotEmpty() }
                .toList()
                .sortedBy { (season, _) -> if (season == 0) Int.MAX_VALUE else season }
                .toMap()
            seasons = grouped
            loadFailed = grouped.isEmpty()
            selectedSeason = grouped.keys.firstOrNull()
        }
    }

    val episodes: List<DownloadEpisodeRef>? = when (request) {
        is DownloadRequest.Movie -> listOf(DownloadEpisodeRef(videoId = request.title.metaId))
        is DownloadRequest.Episodes -> request.episodes
        is DownloadRequest.PickSeason -> selectedSeason?.let { seasons?.get(it) }
    }
    val sampleVideoId = episodes?.firstOrNull()?.videoId
    val isAnime = remember(request, sampleVideoId) {
        BulkDownloads.isAnimeTitle(request.title, sampleVideoId)
    }
    val anilistId = remember(request, sampleVideoId) {
        VortexAnimeBackend.parseAnilistId(request.title.metaId)
            ?: VortexAnimeBackend.parseAnilistId(sampleVideoId)
    }
    var serverRefreshTick by remember(anilistId) { mutableStateOf(0) }
    LaunchedEffect(anilistId) {
        if (anilistId != null && !ContentFilterSettings.isHidingAdultContent()) {
            runCatching { VortexAnimeBackend.resolveAdultFlags(anilistId) }
            serverRefreshTick += 1
        }
    }

    val subtitle = when (request) {
        is DownloadRequest.Movie -> "Movie"
        is DownloadRequest.Episodes -> request.label
        is DownloadRequest.PickSeason -> selectedSeason?.let { season ->
            "${seasonDownloadLabel(season)} · ${seasons?.get(season)?.size ?: 0} episodes"
        } ?: "Choose a season"
    }
    val servers = remember(request, sampleVideoId, serverRefreshTick) {
        BulkDownloads.serverOptions(request.title, sampleVideoId)
    }
    var dubSelected by remember(request) { mutableStateOf(false) }
    var selectedQuality by remember(request) { mutableStateOf(VideoQualityOption.AUTO) }

    val subServers = remember(servers, isAnime) {
        if (isAnime) BulkDownloads.filterDownloadServersByAudio(servers, dubSelected = false) else servers
    }
    val dubServers = remember(servers, isAnime) {
        if (isAnime) BulkDownloads.filterDownloadServersByAudio(servers, dubSelected = true) else servers
    }
    val subCount = remember(subServers) { subServers.count { !it.isAuto } }
    val dubCount = remember(dubServers) { dubServers.count { !it.isAuto } }
    val displayedServers = remember(servers, subServers, dubServers, isAnime, dubSelected, selectedQuality) {
        if (isAnime) {
            BulkDownloads.sortDownloadServersByQuality(
                if (dubSelected) dubServers else subServers,
                selectedQuality,
            )
        } else {
            servers
        }
    }

    NuvioModalBottomSheet(onDismissRequest = dismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = nuvioSafeBottomPadding(16.dp)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Download ${request.title.title}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (request is DownloadRequest.PickSeason) {
                val loaded = seasons
                when {
                    loaded == null && !loadFailed -> Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                    loadFailed -> Text(
                        text = "Couldn't load episodes for this title",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    loaded != null -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        loaded.keys.forEach { season ->
                            FilterChip(
                                selected = season == selectedSeason,
                                onClick = { selectedSeason = season },
                                label = { Text(seasonDownloadLabel(season)) },
                            )
                        }
                    }
                }
            }

            NuvioBottomSheetDivider()
            if (isAnime) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Choose a server",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AnimeAudioBucketToggle(
                            dubSelected = dubSelected,
                            subCount = subCount,
                            dubCount = dubCount,
                            onSelectDub = { dubSelected = it },
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ANIME_DOWNLOAD_QUALITY_OPTIONS.forEach { option ->
                            val active = option == selectedQuality
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(NuvioTokens.Radius.full))
                                    .background(
                                        if (active) Color.White.copy(alpha = 0.22f)
                                        else Color.White.copy(alpha = 0.06f),
                                    )
                                    .border(
                                        0.75.dp,
                                        if (active) Color.White.copy(alpha = 0.55f)
                                        else Color.White.copy(alpha = 0.12f),
                                        RoundedCornerShape(NuvioTokens.Radius.full),
                                    )
                                    .clickable { selectedQuality = option }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = option.label,
                                    color = if (active) Color.White else Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    Text(
                        text = "Tried first for each episode. If unavailable, another matching Sub/Dub server is tried automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = "Choose a server",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                contentPadding = if (isAnime) {
                    PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 8.dp)
                } else {
                    PaddingValues(vertical = 4.dp)
                },
                verticalArrangement = if (isAnime) Arrangement.spacedBy(6.dp) else Arrangement.Top,
            ) {
                items(
                    items = displayedServers,
                    key = { it.id },
                ) { server ->
                    val onPick = {
                        val picked = episodes
                        if (!picked.isNullOrEmpty()) {
                            BulkDownloads.start(
                                title = request.title,
                                episodes = picked,
                                server = server,
                                preferredAudio = if (isAnime && dubSelected) "dub" else "sub",
                            )
                            dismiss()
                        }
                    }
                    if (isAnime) {
                        AnimeDownloadServerRow(
                            server = server,
                            enabled = !episodes.isNullOrEmpty(),
                            onClick = onPick,
                        )
                    } else {
                        NuvioBottomSheetActionRow(
                            icon = Icons.Rounded.Download,
                            title = server.label,
                            onClick = onPick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimeDownloadServerRow(
    server: DownloadServerOption,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val shape = RoundedCornerShape(14.dp)
    val formatBadge = server.streamType?.uppercase()
    val qualityBadge = if (server.isAuto) null else "${server.maxQualityHeight}p"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (server.isAuto) tokens.colors.accent.copy(alpha = 0.14f)
                else tokens.colors.surfaceCard.copy(alpha = 0.90f),
            )
            .border(
                width = if (server.isAuto) 1.dp else 0.75.dp,
                color = if (server.isAuto) tokens.colors.accent.copy(alpha = 0.55f)
                else Color.White.copy(alpha = 0.10f),
                shape = shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = if (server.isAuto) Icons.Rounded.AutoAwesome else Icons.Rounded.Download,
            contentDescription = null,
            tint = if (server.isAuto) tokens.colors.accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = server.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (server.isAuto) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (server.audioBucket == "multi" && !server.isAuto) {
                    DownloadTagChip(label = "MULTI")
                }
            }
            server.description?.takeIf { it.isNotBlank() }?.let { desc ->
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (formatBadge != null) {
                DownloadTagChip(label = formatBadge)
            }
            if (qualityBadge != null) {
                DownloadTagChip(label = qualityBadge)
            }
        }
    }
}

@Composable
private fun DownloadTagChip(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}
