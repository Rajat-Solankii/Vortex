package com.rajatsolankii.vortex

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.rajatsolankii.vortex.features.home.components.officialLogoUrlFor
import com.rajatsolankii.vortex.features.player.OpeningOverlay
import com.rajatsolankii.vortex.features.player.subtitleLoadingStatusMessage
import com.rajatsolankii.vortex.features.streams.StreamLaunch
import com.rajatsolankii.vortex.features.streams.StreamsUiState
import com.rajatsolankii.vortex.generated.resources.Res
import com.rajatsolankii.vortex.generated.resources.debrid_resolving_stream
import com.rajatsolankii.vortex.generated.resources.player_loading_preparing
import com.rajatsolankii.vortex.generated.resources.streams_finding_source
import com.rajatsolankii.vortex.generated.resources.streams_loading_subtitles
import com.rajatsolankii.vortex.generated.resources.youtube_resolving_stream
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

private val STREAM_LOADING_STAGES = listOf(
    "Fetching data & server list…",
    "Selecting the fastest available server…",
    "Preparing smooth HD playback…",
)

@Composable
internal fun StreamLoadingScreen(
    launch: StreamLaunch,
    state: StreamsUiState,
    showStatus: Boolean,
    resolvingDebridStream: Boolean,
    resolvingYouTubeStream: Boolean = false,
    onBack: () -> Unit,
    preparingPlayback: Boolean = false,
) {
    var stageIdx by remember(launch.videoId) { mutableIntStateOf(0) }
    val explicitMessage = when {
        !showStatus -> null
        resolvingDebridStream -> stringResource(Res.string.debrid_resolving_stream)
        resolvingYouTubeStream -> stringResource(Res.string.youtube_resolving_stream)
        preparingPlayback -> stringResource(Res.string.player_loading_preparing)
        state.overlayMessage == stringResource(Res.string.streams_loading_subtitles) -> subtitleLoadingStatusMessage()
        state.overlayMessage != null -> state.overlayMessage
        state.autoPlayStream != null -> stringResource(Res.string.player_loading_preparing)
        else -> null
    }
    LaunchedEffect(showStatus, explicitMessage) {
        if (!showStatus || explicitMessage != null) return@LaunchedEffect
        while (true) {
            delay(2_200L)
            stageIdx = (stageIdx + 1) % STREAM_LOADING_STAGES.size
        }
    }
    val message = when {
        !showStatus -> null
        explicitMessage != null -> explicitMessage
        else -> STREAM_LOADING_STAGES[stageIdx]
            .ifBlank { stringResource(Res.string.streams_finding_source) }
    }
    val resolvedLogo = remember(launch.parentMetaId, launch.videoId, launch.logo) {
        officialLogoUrlFor(launch.parentMetaId ?: launch.videoId, launch.logo)
    }
    OpeningOverlay(
        artwork = launch.background ?: launch.poster,
        logo = resolvedLogo,
        title = launch.title,
        onBack = onBack,
        horizontalSafePadding = 0.dp,
        message = message,
    )
}
