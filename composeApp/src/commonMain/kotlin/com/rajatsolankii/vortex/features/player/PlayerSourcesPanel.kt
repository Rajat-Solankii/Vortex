package com.rajatsolankii.vortex.features.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajatsolankii.vortex.core.ui.NuvioTokens
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.shimmer
import com.rajatsolankii.vortex.features.addons.PenguPlaySource
import com.rajatsolankii.vortex.features.streams.BestServerRanker
import com.rajatsolankii.vortex.features.streams.RankedStreamOption
import com.rajatsolankii.vortex.features.streams.StreamItem
import com.rajatsolankii.vortex.features.streams.StreamsUiState
import com.rajatsolankii.vortex.features.streams.rememberRefreshRotation
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import com.rajatsolankii.vortex.features.vortex.VortexAnimeServerRegistry
import com.rajatsolankii.vortex.generated.resources.Res
import com.rajatsolankii.vortex.generated.resources.action_close
import com.rajatsolankii.vortex.generated.resources.collections_tab_all
import com.rajatsolankii.vortex.generated.resources.compose_player_episode_code_full
import com.rajatsolankii.vortex.generated.resources.compose_player_panel_sources
import com.rajatsolankii.vortex.generated.resources.compose_player_playing
import com.rajatsolankii.vortex.generated.resources.streams_refresh
import org.jetbrains.compose.resources.stringResource

@Composable
fun PlayerSourcesPanel(
    visible: Boolean,
    streamsUiState: StreamsUiState,
    contentTitle: String,
    currentSeason: Int?,
    currentEpisode: Int?,
    currentEpisodeTitle: String?,
    currentStream: PlayerCurrentStream?,
    onFilterSelected: (String?) -> Unit,
    onStreamSelected: (StreamItem) -> Unit,
    onReload: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    activeVideoQualityTracks: List<VideoQualityTrack> = emptyList(),
) {
    val tokens = MaterialTheme.nuvio
    val contentLabel = if (currentSeason != null && currentEpisode != null) {
        buildString {
            append(stringResource(Res.string.compose_player_episode_code_full, currentSeason, currentEpisode))
            currentEpisodeTitle?.takeIf { it.isNotBlank() }?.let {
                append(" • ")
                append(it)
            }
        }
    } else {
        contentTitle
    }

    PlayerSidePanel(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Compact single-line header: title + episode subtitle + circular refresh & close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.compose_player_panel_sources),
                        color = tokens.colors.textPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        maxLines = 1,
                    )
                    if (contentLabel.isNotBlank()) {
                        Text(
                            text = contentLabel,
                            color = tokens.colors.textSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val isRefreshing = streamsUiState.isAnyLoading || streamsUiState.groups.any { it.isLoading }
                val refreshRotation = rememberRefreshRotation(isRefreshing)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(tokens.colors.surfaceCard)
                        .border(0.75.dp, tokens.colors.borderDefault, CircleShape)
                        .clickable(onClick = onReload),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(Res.string.streams_refresh),
                        tint = tokens.colors.textPrimary,
                        modifier = Modifier
                            .size(17.dp)
                            .graphicsLayer { rotationZ = refreshRotation.value },
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(tokens.colors.surfaceCard)
                        .border(0.75.dp, tokens.colors.borderDefault, CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(Res.string.action_close),
                        tint = tokens.colors.textPrimary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            val sanitizedGroups = remember(streamsUiState.groups) {
                streamsUiState.groups.mapNotNull { group ->
                    val cleaned = group.streams.filterNot { stream ->
                        PenguPlaySource.isPromoStream(group.addonId, stream)
                    }
                    if (cleaned.isEmpty() && !group.isLoading && group.error == null) null
                    else group.copy(streams = cleaned)
                }
            }
            val allStreams = remember(sanitizedGroups) {
                sanitizedGroups.flatMap { it.streams }
            }
            val isAnimeSources = remember(allStreams) {
                VortexAnimeServerRegistry.hasAnimeStreams(allStreams)
            }
            val initialDub = remember(currentStream?.url) {
                VortexAnimeBackend.parseStreamUrl(currentStream?.url)
                    ?.audio.equals("dub", ignoreCase = true)
            }
            var dubSelected by remember(currentSeason, currentEpisode) { mutableStateOf(initialDub) }

            val subCount = remember(allStreams, isAnimeSources) {
                if (isAnimeSources) VortexAnimeServerRegistry.filterByAudioBucket(allStreams, false).size else 0
            }
            val dubCount = remember(allStreams, isAnimeSources) {
                if (isAnimeSources) VortexAnimeServerRegistry.filterByAudioBucket(allStreams, true).size else 0
            }
            val selectedQuality by VideoQualitySettings.quality.collectAsState()
            LaunchedEffect(Unit) { VideoQualitySettings.ensureLoaded() }

            val activeHeights = remember(activeVideoQualityTracks) {
                activeVideoQualityTracks.filter { !it.isAuto && it.height > 0 }.map { it.height }.toSet()
            }
            val isCurrentItem = remember(allStreams, currentStream) {
                val idx = allStreams.currentPlayerStreamIndex(currentStream)
                allStreams.getOrNull(idx)
            }

            val baseFilteredStreams = remember(sanitizedGroups, streamsUiState.selectedFilter, isAnimeSources, dubSelected) {
                val byAddon = sanitizedGroups
                    .filter { streamsUiState.selectedFilter == null || it.addonId == streamsUiState.selectedFilter }
                    .flatMap { it.streams }
                if (isAnimeSources) {
                    VortexAnimeServerRegistry.filterByAudioBucket(byAddon, dubSelected = dubSelected)
                } else {
                    byAddon
                }
            }

            val qualityCounts = remember(baseFilteredStreams, activeHeights, isCurrentItem) {
                VideoQualityOption.entries.associateWith { option ->
                    filterStreamsByExactQuality(
                        streams = baseFilteredStreams,
                        quality = option,
                        currentStream = isCurrentItem,
                        currentStreamHeights = activeHeights,
                    ).size
                }
            }

            val rankedDisplayed = remember(baseFilteredStreams, selectedQuality, activeHeights, isCurrentItem, currentSeason, currentEpisode) {
                val matching = filterStreamsByExactQuality(
                    streams = baseFilteredStreams,
                    quality = selectedQuality,
                    currentStream = isCurrentItem,
                    currentStreamHeights = activeHeights,
                )
                BestServerRanker.rank(
                    streams = matching,
                    preferredQuality = selectedQuality,
                    isEpisode = currentSeason != null && currentEpisode != null,
                )
            }
            val displayedStreams = remember(rankedDisplayed) { rankedDisplayed.map { it.stream } }
            val currentDisplayedIndex = remember(displayedStreams, currentStream) {
                displayedStreams.currentPlayerStreamIndex(currentStream)
            }
            val bestOption = remember(rankedDisplayed) { rankedDisplayed.firstOrNull { it.isBestMatch } }

            // Sticky control bar: SUB/DUB + Addon filter + Quality filter with live counts
            if (isAnimeSources || sanitizedGroups.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isAnimeSources) {
                        AnimeAudioBucketToggle(
                            dubSelected = dubSelected,
                            subCount = subCount,
                            dubCount = dubCount,
                            onSelectDub = { dubSelected = it },
                        )
                    }
                    if (sanitizedGroups.size > 1) {
                        if (isAnimeSources) CompactBarDivider()
                        val allLabel = stringResource(Res.string.collections_tab_all)
                        CompactSourcesChip(
                            label = "$allLabel (${allStreams.size})",
                            active = streamsUiState.selectedFilter == null,
                            onClick = { onFilterSelected(null) },
                        )
                        sanitizedGroups.forEach { group ->
                            CompactSourcesChip(
                                label = "${group.addonName} (${group.streams.size})",
                                active = streamsUiState.selectedFilter == group.addonId,
                                isLoading = group.isLoading,
                                onClick = { onFilterSelected(group.addonId) },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VideoQualityOption.entries.forEach { option ->
                    val count = qualityCounts[option] ?: 0
                    val active = option == selectedQuality
                    CompactSourcesChip(
                        label = if (option == VideoQualityOption.AUTO || count == 0) option.label else "${option.label} ($count)",
                        active = active,
                        enabled = active || count > 0 || option == VideoQualityOption.AUTO,
                        onClick = { if (!active) VideoQualitySettings.setQuality(option) },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(Color.White.copy(alpha = 0.08f)),
            )

            if (rankedDisplayed.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 24.dp),
                    ) {
                        Text(
                            text = if (selectedQuality != VideoQualityOption.AUTO) {
                                "No ${selectedQuality.label} sources confirmed for this title."
                            } else {
                                "No playable sources found yet."
                            },
                            color = tokens.colors.textSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        if (selectedQuality != VideoQualityOption.AUTO) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable { VideoQualitySettings.setQuality(VideoQualityOption.AUTO) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = "Show all (Auto)",
                                    color = Color(0xFF0E0E10),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (bestOption != null && currentDisplayedIndex != 0) {
                        item(key = "play_best_banner") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFFF59E0B))
                                    .clickable { onStreamSelected(bestOption.stream) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color(0xFF141006),
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Play best for this device",
                                        color = Color(0xFF141006),
                                        fontSize = 13.5.sp,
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
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = rankedDisplayed,
                        key = { idx, item ->
                            "${item.stream.addonId}:${item.stream.playableDirectUrl ?: item.stream.externalUrl ?: item.serverName}#$idx"
                        },
                    ) { idx, ranked ->
                        SourceOptionRowCard(
                            ranked = ranked,
                            isPlaying = idx == currentDisplayedIndex,
                            playingLabel = stringResource(Res.string.compose_player_playing),
                            onClick = { onStreamSelected(ranked.stream) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceOptionRowCard(
    ranked: RankedStreamOption,
    isPlaying: Boolean,
    playingLabel: String,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val is4K = (ranked.qualityHeight ?: 0) >= 2160
    val stream = ranked.stream
    val extraNote = stream.streamSubtitle
        ?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { line ->
            line.isNotBlank() &&
                !line.equals(ranked.serverName, ignoreCase = true) &&
                !line.equals(stream.streamLabel, ignoreCase = true) &&
                !line.equals(stream.name, ignoreCase = true)
        }
    val metaLine = listOfNotNull(ranked.sizeLabel, ranked.codecLabel, extraNote)
        .distinct()
        .joinToString(" · ")
        .ifBlank { stream.addonName }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    isPlaying -> Color.White.copy(alpha = 0.14f)
                    ranked.isBestMatch -> Color(0xFFF59E0B).copy(alpha = 0.13f)
                    else -> tokens.colors.surfaceCard.copy(alpha = 0.90f)
                },
            )
            .border(
                width = if (isPlaying || ranked.isBestMatch) 1.dp else 0.75.dp,
                color = when {
                    isPlaying -> Color.White.copy(alpha = 0.55f)
                    ranked.isBestMatch -> Color(0xFFF59E0B).copy(alpha = 0.58f)
                    else -> Color.White.copy(alpha = 0.10f)
                },
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(
                    when {
                        is4K -> Color(0xFFF59E0B)
                        ranked.qualityLabel != null -> Color.White.copy(alpha = 0.16f)
                        else -> Color.White.copy(alpha = 0.09f)
                    },
                )
                .padding(horizontal = 7.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = ranked.qualityLabel ?: "Auto",
                color = if (is4K) Color(0xFF141006) else Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = ranked.serverName,
                color = tokens.colors.textPrimary,
                fontSize = 13.5.sp,
                fontWeight = if (isPlaying || ranked.isBestMatch) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = metaLine,
                color = tokens.colors.textSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            isPlaying -> Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(
                    text = playingLabel,
                    color = Color(0xFF0E0E10),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
            ranked.isBestMatch -> Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFFF59E0B))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "Best match",
                    color = Color(0xFF141006),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CompactBarDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .width(1.dp)
            .height(16.dp)
            .background(Color.White.copy(alpha = 0.16f)),
    )
}

@Composable
private fun CompactSourcesChip(
    label: String,
    active: Boolean,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(NuvioTokens.Radius.full))
            .background(
                when {
                    active -> Color.White.copy(alpha = 0.22f)
                    enabled -> Color.White.copy(alpha = 0.06f)
                    else -> Color.White.copy(alpha = 0.03f)
                },
            )
            .border(
                0.75.dp,
                when {
                    active -> Color.White.copy(alpha = 0.55f)
                    enabled -> Color.White.copy(alpha = 0.12f)
                    else -> Color.White.copy(alpha = 0.06f)
                },
                RoundedCornerShape(NuvioTokens.Radius.full),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            modifier = Modifier.shimmer(isLoading),
            color = when {
                active -> Color.White
                enabled -> Color.White.copy(alpha = 0.78f)
                else -> Color.White.copy(alpha = 0.34f)
            },
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

internal fun List<StreamItem>.stablePlayerKeys(): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return map { stream ->
        val base = listOf(
            stream.addonId,
            stream.infoHash ?: stream.clientResolve?.infoHash ?: stream.url ?: stream.externalUrl ?: stream.streamLabel,
            stream.fileIdx ?: stream.clientResolve?.fileIdx ?: -1,
        ).joinToString("::")
        val count = occurrences[base] ?: 0
        occurrences[base] = count + 1
        "$base::$count"
    }
}

data class PlayerCurrentStream(
    val url: String? = null,
    val name: String? = null,
    val description: String? = null,
    val addonId: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val filename: String? = null,
)

internal fun List<StreamItem>.currentPlayerStreamIndex(current: PlayerCurrentStream?): Int {
    if (current == null) return -1
    val isSameAddon = { stream: StreamItem ->
        current.addonId.isNullOrBlank() || stream.addonId == current.addonId
    }

    if (!current.infoHash.isNullOrBlank()) {
        val hashMatch = indexOfFirst { stream ->
            stream.p2pInfoHash.equals(current.infoHash, ignoreCase = true) &&
                (current.fileIdx == null || stream.p2pFileIdx == current.fileIdx) &&
                isSameAddon(stream)
        }
        if (hashMatch >= 0) return hashMatch
    }

    if (!current.url.isNullOrBlank()) {
        val urlMatch = indexOfFirst { stream -> stream.playableDirectUrl == current.url }
        if (urlMatch >= 0) return urlMatch
    }

    // Addons may issue a new URL per request, so match what identifies the release instead.
    // Filenames and templates can repeat across streams, so only trust a single result.
    if (!current.filename.isNullOrBlank()) {
        val filenameMatches = indices.filter { index ->
            val stream = this[index]
            (stream.behaviorHints.filename ?: stream.clientResolve?.filename) == current.filename &&
                isSameAddon(stream)
        }
        filenameMatches.singleOrNull()?.let { return it }
    }

    if (!current.name.isNullOrBlank()) {
        val nameMatches = indices.filter { index ->
            val stream = this[index]
            stream.streamLabel.equals(current.name, ignoreCase = true) &&
                isSameAddon(stream) &&
                (current.description == null || stream.streamSubtitle == current.description)
        }
        nameMatches.singleOrNull()?.let { return it }
    }

    return -1
}
