package com.rajatsolankii.vortex.features.downloads

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rajatsolankii.vortex.core.ui.NuvioBottomSheetActionRow
import com.rajatsolankii.vortex.core.ui.NuvioBottomSheetDivider
import com.rajatsolankii.vortex.core.ui.NuvioModalBottomSheet
import com.rajatsolankii.vortex.core.ui.dismissNuvioBottomSheet
import com.rajatsolankii.vortex.core.ui.nuvioSafeBottomPadding
import com.rajatsolankii.vortex.features.details.MetaDetailsRepository
import com.rajatsolankii.vortex.features.details.MetaVideo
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

/**
 * Asks which server to download from, then starts [BulkDownloads]. For [DownloadRequest.PickSeason]
 * it first loads the series and shows a season picker.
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
    val subtitle = when (request) {
        is DownloadRequest.Movie -> "Movie"
        is DownloadRequest.Episodes -> request.label
        is DownloadRequest.PickSeason -> selectedSeason?.let { season ->
            "${seasonDownloadLabel(season)} · ${seasons?.get(season)?.size ?: 0} episodes"
        } ?: "Choose a season"
    }
    val servers = remember(request) {
        BulkDownloads.serverOptions(request.title, episodes?.firstOrNull()?.videoId)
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
            Text(
                text = "Choose a server",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
            )
            servers.forEach { server ->
                NuvioBottomSheetActionRow(
                    icon = Icons.Rounded.Download,
                    title = server.label,
                    onClick = {
                        val picked = episodes
                        if (picked.isNullOrEmpty()) return@NuvioBottomSheetActionRow
                        BulkDownloads.start(request.title, picked, server)
                        dismiss()
                    },
                )
            }
        }
    }
}
