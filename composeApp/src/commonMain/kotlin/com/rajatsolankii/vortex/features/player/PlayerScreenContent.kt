package com.rajatsolankii.vortex.features.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rajatsolankii.vortex.core.ui.LocalFold
import com.rajatsolankii.vortex.core.ui.PlatformBackHandler
import com.rajatsolankii.vortex.features.addons.AddonRepository
import com.rajatsolankii.vortex.features.details.MetaDetailsRepository
import com.rajatsolankii.vortex.features.details.MetaScreenSettingsRepository
import com.rajatsolankii.vortex.features.p2p.P2pSettingsRepository
import com.rajatsolankii.vortex.features.p2p.P2pStreamingEngine
import com.rajatsolankii.vortex.features.watched.WatchedRepository
import com.rajatsolankii.vortex.features.watchprogress.WatchProgressRepository
import com.rajatsolankii.vortex.generated.resources.Res
import com.rajatsolankii.vortex.generated.resources.compose_player_airs_prefix
import com.rajatsolankii.vortex.generated.resources.compose_player_downloaded
import com.rajatsolankii.vortex.generated.resources.compose_player_resize_16_9
import com.rajatsolankii.vortex.generated.resources.compose_player_resize_4_3
import com.rajatsolankii.vortex.generated.resources.compose_player_resize_fill
import com.rajatsolankii.vortex.generated.resources.compose_player_resize_fit
import com.rajatsolankii.vortex.generated.resources.compose_player_resize_fit_height
import com.rajatsolankii.vortex.generated.resources.compose_player_resize_fit_width
import com.rajatsolankii.vortex.generated.resources.compose_player_resize_zoom
import com.rajatsolankii.vortex.generated.resources.generic_unknown
import com.rajatsolankii.vortex.generated.resources.parental_alcohol
import com.rajatsolankii.vortex.generated.resources.parental_frightening
import com.rajatsolankii.vortex.generated.resources.parental_nudity
import com.rajatsolankii.vortex.generated.resources.parental_profanity
import com.rajatsolankii.vortex.generated.resources.parental_severity_mild
import com.rajatsolankii.vortex.generated.resources.parental_severity_moderate
import com.rajatsolankii.vortex.generated.resources.parental_severity_severe
import com.rajatsolankii.vortex.generated.resources.parental_violence
import com.rajatsolankii.vortex.generated.resources.compose_player_tba
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PlayerScreenContent(args: PlayerScreenArgs) {
    val playerSettingsUiState by remember {
        PlayerSettingsRepository.ensureLoaded()
        PlayerSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val p2pSettingsUiState by remember {
        P2pSettingsRepository.ensureLoaded()
        P2pSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val p2pStreamingState by P2pStreamingEngine.state.collectAsStateWithLifecycle()
    val metaScreenSettingsUiState by remember {
        MetaScreenSettingsRepository.ensureLoaded()
        MetaScreenSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val watchedUiState by remember {
        WatchedRepository.ensureLoaded()
        WatchedRepository.uiState
    }.collectAsStateWithLifecycle()
    val watchProgressUiState by remember {
        WatchProgressRepository.ensureLoaded()
        WatchProgressRepository.uiState
    }.collectAsStateWithLifecycle()
    val sourceStreamsState by PlayerStreamsRepository.sourceState.collectAsStateWithLifecycle()
    val episodeStreamsRepoState by PlayerStreamsRepository.episodeStreamsState.collectAsStateWithLifecycle()
    val metaUiState by MetaDetailsRepository.uiState.collectAsStateWithLifecycle()
    val addonsUiState by AddonRepository.uiState.collectAsStateWithLifecycle()
    val addonSubtitles by SubtitleRepository.addonSubtitles.collectAsStateWithLifecycle()
    val isLoadingAddonSubtitles by SubtitleRepository.isLoading.collectAsStateWithLifecycle()

    val runtime = remember { PlayerScreenRuntime(args) }
    runtime.args = args

    // The engine publishes a playback snapshot every 250ms. Reading the raw snapshot from this
    // scope would recompose the whole player subtree four times per second, so the values
    // below are exposed through derived states that only change when the values do.
    val isPlaying by remember(runtime) {
        derivedStateOf { runtime.playbackSnapshot.isPlaying }
    }
    val videoSize by remember(runtime) {
        derivedStateOf {
            IntSize(runtime.playbackSnapshot.videoWidth, runtime.playbackSnapshot.videoHeight)
        }
    }
    val keepScreenAwake by remember(runtime) {
        derivedStateOf {
            runtime.errorMessage == null &&
                (runtime.webFallbackEmbedUrl != null ||
                    runtime.playbackSnapshot.isPlaying ||
                    (runtime.shouldPlay && runtime.playbackSnapshot.isLoading))
        }
    }

    BoxWithConstraints(
        modifier = args.modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val density = LocalDensity.current
        val horizontalSafePadding = playerHorizontalSafePadding()
        val isInPip = rememberIsInPictureInPicture()
        val fold = LocalFold.current
        val isPortraitViewport = !runtime.isPlayerFullscreen && fold == null && !isInPip && maxHeight > maxWidth
        val dockPartyPanel = fold == null && !isInPip && maxWidth > maxHeight
        val partyPanelWidth = if (dockPartyPanel) minOf(420.dp, maxWidth * 0.45f) else 420.dp
        val animatedPartyPanelInset by animateDpAsState(
            targetValue = if (runtime.showPartyPanel && dockPartyPanel) partyPanelWidth else 0.dp,
            animationSpec = tween(if (runtime.showPartyPanel) 250 else 200),
            label = "partyPanelInset",
        )
        val partyPanelInset = if (dockPartyPanel) animatedPartyPanelInset else 0.dp
        val playerWidth = maxWidth - partyPanelInset
        val metrics = remember(playerWidth) { PlayerLayoutMetrics.fromWidth(playerWidth) }

        runtime.scope = rememberCoroutineScope()
        runtime.hapticFeedback = LocalHapticFeedback.current
        runtime.gestureController = rememberPlayerGestureController(
            restoreBrightness = playerSettingsUiState.touchGesturesEnabled,
        )
        runtime.playerSettingsUiState = playerSettingsUiState
        runtime.p2pSettingsUiState = p2pSettingsUiState
        runtime.p2pStreamingState = p2pStreamingState
        runtime.metaScreenSettingsUiState = metaScreenSettingsUiState
        runtime.watchedUiState = watchedUiState
        runtime.watchProgressUiState = watchProgressUiState
        runtime.sourceStreamsState = sourceStreamsState
        runtime.episodeStreamsRepoState = episodeStreamsRepoState
        runtime.metaUiState = metaUiState
        runtime.addonsUiState = addonsUiState
        runtime.addonSubtitles = mergeStreamAndAddonSubtitles(addonSubtitles, runtime.externalSubtitles)
        runtime.isLoadingAddonSubtitles = isLoadingAddonSubtitles
        runtime.horizontalSafePadding = horizontalSafePadding
        runtime.metrics = metrics
        runtime.sliderEdgePadding = horizontalSafePadding + metrics.horizontalPadding
        runtime.overlayBottomPadding = if (playerSettingsUiState.useLegacyPlayerLayout) {
            sliderOverlayBottomPadding(metrics)
        } else {
            playerTimelineBottomInsets(metrics).asPaddingValues().calculateBottomPadding() +
                72.dp + PlayerSliderOverlayGap
        }
        runtime.sideGestureSystemEdgeExclusionPx = with(density) {
            PlayerSideGestureSystemEdgeExclusion.toPx()
        }
        // Left/right system gesture insets are only non-zero when the device uses
        // gesture navigation, so this keeps the edge back swipe working there and
        // changes nothing for 3-button navigation.
        val systemGestureInsets = WindowInsets.systemGestures
        val layoutDirection = LocalLayoutDirection.current
        runtime.horizontalSeekSystemEdgeExclusionPx = maxOf(
            systemGestureInsets.getLeft(density, layoutDirection),
            systemGestureInsets.getRight(density, layoutDirection),
        ).toFloat()
        runtime.resizeModeFitLabel = stringResource(Res.string.compose_player_resize_fit)
        runtime.resizeModeFillLabel = stringResource(Res.string.compose_player_resize_fill)
        runtime.resizeModeZoomLabel = stringResource(Res.string.compose_player_resize_zoom)
        runtime.resizeModeFitWidthLabel = stringResource(Res.string.compose_player_resize_fit_width)
        runtime.resizeModeFitHeightLabel = stringResource(Res.string.compose_player_resize_fit_height)
        runtime.resizeMode16x9Label = stringResource(Res.string.compose_player_resize_16_9)
        runtime.resizeMode4x3Label = stringResource(Res.string.compose_player_resize_4_3)
        runtime.downloadedLabel = stringResource(Res.string.compose_player_downloaded)
        runtime.airsPrefix = stringResource(Res.string.compose_player_airs_prefix)
        runtime.tbaLabel = stringResource(Res.string.compose_player_tba)
        runtime.genericUnknownLabel = stringResource(Res.string.generic_unknown)
        runtime.parentalGuideLabels = ParentalGuideLabels(
            nudity = stringResource(Res.string.parental_nudity),
            violence = stringResource(Res.string.parental_violence),
            profanity = stringResource(Res.string.parental_profanity),
            alcohol = stringResource(Res.string.parental_alcohol),
            frightening = stringResource(Res.string.parental_frightening),
            severe = stringResource(Res.string.parental_severity_severe),
            moderate = stringResource(Res.string.parental_severity_moderate),
            mild = stringResource(Res.string.parental_severity_mild),
        )
        if (runtime.playerMetaVideos.isEmpty()) {
            runtime.playerMetaVideos = MetaDetailsRepository.peek(
                args.parentMetaType,
                args.parentMetaId,
            )?.videos ?: emptyList()
        }
        if (runtime.lastSyncedSettingsResizeMode != playerSettingsUiState.resizeMode) {
            runtime.resizeMode = playerSettingsUiState.resizeMode
            runtime.lastSyncedSettingsResizeMode = playerSettingsUiState.resizeMode
        }
        runtime.resetIdentityStateIfNeeded()

        if (runtime.isPlayerFullscreen) {
            LockPlayerToLandscape()
            HidePlayerSystemBars()
        } else if (runtime.forcePortraitMode && !isInPip) {
            LockPlayerToPortrait()
        } else if (!isPortraitViewport && !isInPip) {
            HidePlayerSystemBars()
        }
        PlatformBackHandler(enabled = runtime.isPlayerFullscreen || (!isPortraitViewport && fold == null && !isInPip)) {
            runtime.isPlayerFullscreen = false
            runtime.forcePortraitMode = true
        }

        EnterImmersivePlayerMode(keepScreenAwake = keepScreenAwake)
        ManagePlayerPictureInPicture(
            isPlaying = isPlaying || runtime.webFallbackEmbedUrl != null,
            videoSize = videoSize,
        )
        runtime.BindPlayerRuntimeEffects()
        runtime.RenderPlayerRuntimeUi(
            partyPanelWidth = partyPanelWidth,
            partyPanelInset = partyPanelInset,
            dockPartyPanel = dockPartyPanel,
            isPortraitViewport = isPortraitViewport,
        )
    }
}
