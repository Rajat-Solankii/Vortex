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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajatsolankii.vortex.core.ui.NuvioTokens
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.shimmer
import com.rajatsolankii.vortex.features.addons.PenguPlaySource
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Compact single-line header: title + episode subtitle + refresh + close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(Res.string.compose_player_panel_sources),
                    color = tokens.colors.textPrimary,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
                if (contentLabel.isNotBlank()) {
                    Text(
                        text = "· $contentLabel",
                        color = tokens.colors.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                val isRefreshing = streamsUiState.isAnyLoading || streamsUiState.groups.any { it.isLoading }
                val refreshRotation = rememberRefreshRotation(isRefreshing)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(tokens.colors.surfaceCard)
                        .border(0.75.dp, tokens.colors.borderDefault, CircleShape)
                        .clickable(onClick = onReload),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(Res.string.streams_refresh),
                        tint = tokens.colors.textSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = refreshRotation.value },
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(NuvioTokens.Radius.full))
                        .background(tokens.colors.surfaceCard)
                        .border(0.75.dp, tokens.colors.borderDefault, RoundedCornerShape(NuvioTokens.Radius.full))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(Res.string.action_close),
                        color = tokens.colors.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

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
            val filteredUiState = remember(streamsUiState, sanitizedGroups, isAnimeSources, dubSelected, selectedQuality) {
                val updatedGroups = sanitizedGroups.map { group ->
                    val bucketed = if (isAnimeSources) {
                        VortexAnimeServerRegistry.filterByAudioBucket(group.streams, dubSelected = dubSelected)
                    } else {
                        group.streams
                    }
                    val hasAnimeInGroup = VortexAnimeServerRegistry.hasAnimeStreams(bucketed)
                    val ordered = if (hasAnimeInGroup) {
                        VortexAnimeServerRegistry.sortByQuality(bucketed, selectedQuality).map { stream ->
                            if (VortexAnimeBackend.isAnimeStreamUrl(stream.playableDirectUrl)) {
                                val compact = VortexAnimeServerRegistry.compactLabelFor(stream)
                                stream.copy(name = compact, title = compact)
                            } else {
                                stream
                            }
                        }
                    } else {
                        sortStreamsByQuality(bucketed, selectedQuality)
                    }
                    group.copy(streams = ordered)
                }.filter { it.streams.isNotEmpty() || it.isLoading }
                streamsUiState.copy(groups = updatedGroups)
            }

            // Sticky single-line control bar: SUB/DUB + Quality + Addon filters pinned above scroll list
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.colors.surfaceElevated)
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
                    CompactBarDivider()
                }
                VideoQualityOption.entries.forEach { option ->
                    val active = option == selectedQuality
                    CompactSourcesChip(
                        label = option.label,
                        active = active,
                        onClick = { if (!active) VideoQualitySettings.setQuality(option) },
                    )
                }
                if (filteredUiState.groups.size > 1) {
                    CompactBarDivider()
                    val allLabel = stringResource(Res.string.collections_tab_all)
                    CompactSourcesChip(
                        label = allLabel,
                        active = filteredUiState.selectedFilter == null,
                        onClick = { onFilterSelected(null) },
                    )
                    filteredUiState.groups.forEach { group ->
                        CompactSourcesChip(
                            label = group.addonName,
                            active = filteredUiState.selectedFilter == group.addonId,
                            isLoading = group.isLoading,
                            onClick = { onFilterSelected(group.addonId) },
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(Color.White.copy(alpha = 0.08f)),
            )

            PlayerStreamList(
                streamsUiState = filteredUiState,
                onStreamSelected = { displayedStream ->
                    // Resolve back to the original StreamItem descriptor so names/hints stay intact.
                    val original = allStreams.firstOrNull {
                        it.addonId == displayedStream.addonId &&
                            it.playableDirectUrl == displayedStream.playableDirectUrl
                    } ?: displayedStream
                    onStreamSelected(original)
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp),
                currentStream = currentStream,
                currentLabel = stringResource(Res.string.compose_player_playing),
            )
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
    onClick: () -> Unit,
) {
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
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            modifier = Modifier.shimmer(isLoading),
            color = if (active) Color.White else Color.White.copy(alpha = 0.72f),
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
