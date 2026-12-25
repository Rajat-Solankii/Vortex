package com.rajatsolankii.vortex.features.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Toc
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rajatsolankii.vortex.core.ui.AppIconResource
import com.rajatsolankii.vortex.core.ui.NuvioBackButton
import com.rajatsolankii.vortex.core.ui.appIconPainter
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.core.ui.nuvioTypeScale
import com.rajatsolankii.vortex.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * Minimal, unobstructed top bar: only Lock and Close/Back (plus Watch Party when active).
 * Secondary actions live inside the bottom bar's "More" sheet.
 */
@Composable
internal fun PlayerToolbar(
    isLocked: Boolean,
    onLockToggle: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onPartyClick: (() -> Unit)? = null,
    partyActive: Boolean = false,
    @Suppress("UNUSED_PARAMETER") onSwitchEngineClick: (() -> Unit)? = null,
    compactPortraitLayout: Boolean = false,
) {
    val actionButtonSize = if (compactPortraitLayout) 32.dp else 36.dp
    val actionIconSize = if (compactPortraitLayout) 16.dp else 18.dp
    val glassBg = Color.Black.copy(alpha = 0.42f)
    val glassBorder = Color.White.copy(alpha = 0.16f)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (compactPortraitLayout) {
            NuvioBackButton(
                onClick = onBack,
                containerColor = glassBg,
                contentColor = Color.White,
                buttonSize = actionButtonSize,
                iconSize = actionIconSize,
                contentDescription = stringResource(Res.string.compose_player_close),
                modifier = Modifier.border(0.75.dp, glassBorder, CircleShape),
            )
            Spacer(Modifier.weight(1f))
            if (partyActive && onPartyClick != null) {
                PlayerAction(
                    description = stringResource(Res.string.party_title),
                    icon = Icons.Rounded.Groups,
                    iconSize = actionIconSize,
                    buttonSize = actionButtonSize,
                    onClick = onPartyClick,
                    tint = MaterialTheme.nuvio.colors.accent,
                )
            }
            PlayerAction(
                description = stringResource(
                    if (isLocked) Res.string.compose_player_unlock_controls else Res.string.compose_player_lock_controls,
                ),
                icon = if (isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                iconSize = actionIconSize,
                buttonSize = actionButtonSize,
                onClick = onLockToggle,
            )
        } else {
            Spacer(Modifier.weight(1f))
            if (partyActive && onPartyClick != null) {
                PlayerAction(
                    description = stringResource(Res.string.party_title),
                    icon = Icons.Rounded.Groups,
                    iconSize = actionIconSize,
                    buttonSize = actionButtonSize,
                    onClick = onPartyClick,
                    tint = MaterialTheme.nuvio.colors.accent,
                )
            }
            PlayerAction(
                description = stringResource(
                    if (isLocked) Res.string.compose_player_unlock_controls else Res.string.compose_player_lock_controls,
                ),
                icon = if (isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                iconSize = actionIconSize,
                buttonSize = actionButtonSize,
                onClick = onLockToggle,
            )
            NuvioBackButton(
                onClick = onBack,
                containerColor = glassBg,
                contentColor = Color.White,
                buttonSize = actionButtonSize,
                iconSize = actionIconSize,
                contentDescription = stringResource(Res.string.compose_player_close),
                modifier = Modifier.border(0.75.dp, glassBorder, CircleShape),
            )
        }
    }
}

/**
 * Clean, essential-only bottom playback controls bar.
 * Shows only the key controls directly (Subs, Audio, Episodes, Time, More, Fullscreen)
 * and keeps Sources, Quality, Speed, and secondary options neatly tucked inside the "More" sheet.
 */
@Composable
internal fun PlayerControlActions(
    playbackSnapshot: PlayerPlaybackSnapshot,
    displayedPositionMs: Long,
    showRemainingTime: Boolean,
    onRuntimeClick: () -> Unit,
    metrics: PlayerLayoutMetrics,
    resizeMode: PlayerResizeMode,
    onSubtitleClick: () -> Unit,
    onAudioClick: () -> Unit,
    onSourcesClick: (() -> Unit)?,
    onEpisodesClick: (() -> Unit)?,
    onChaptersClick: (() -> Unit)?,
    onPreviousEpisodeClick: (() -> Unit)? = null,
    onNextEpisodeClick: (() -> Unit)?,
    onSpeedClick: () -> Unit,
    onResizeModeClick: () -> Unit,
    onVideoSettingsClick: (() -> Unit)?,
    onOpenInExternalPlayer: (() -> Unit)?,
    onStreamInfoClick: () -> Unit,
    onSubmitIntroClick: (() -> Unit)?,
    onInteraction: () -> Unit,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    compactPortraitLayout: Boolean = false,
    onSwitchEngineClick: (() -> Unit)? = null,
    onPartyClick: (() -> Unit)? = null,
    partyActive: Boolean = false,
) {
    var showMoreSheet by remember { mutableStateOf(false) }
    val selectedQuality by VideoQualitySettings.quality.collectAsState()
    LaunchedEffect(Unit) { VideoQualitySettings.ensureLoaded() }

    val speedLabel = formatPlaybackSpeedLabel(playbackSnapshot.playbackSpeed)
    val speedTitle = stringResource(Res.string.compose_player_speed)
    val resizeLabel = stringResource(resizeMode.labelRes)
    val subtitleLabel = stringResource(Res.string.compose_player_subtitles)
    val audioLabel = stringResource(Res.string.compose_player_audio)
    val sourcesLabel = stringResource(Res.string.compose_player_sources)
    val episodesLabel = stringResource(Res.string.compose_player_episodes)
    val chaptersLabel = stringResource(Res.string.compose_player_chapters)
    val nextEpLabel = stringResource(Res.string.player_next_episode)
    val externalLabel = stringResource(Res.string.streams_open_external_player)
    val infoLabel = stringResource(Res.string.cd_stream_info)
    val videoSettingsLabel = stringResource(Res.string.player_action_video_settings)
    val submitIntroLabel = stringResource(Res.string.submit_intro_action)
    val switchEngineLabel = stringResource(Res.string.cd_switch_player_engine)
    val partyLabel = stringResource(Res.string.party_title)

    val secondaryActions = buildList {
        onSourcesClick?.let {
            add(PlayerControlAction(sourcesLabel, it, painter = appIconPainter(AppIconResource.PlayerSource)))
        }
        add(
            PlayerControlAction(
                description = "$speedTitle: $speedLabel",
                onClick = onSpeedClick,
                icon = Icons.Rounded.Speed,
            ),
        )
        add(
            PlayerControlAction(
                description = "Aspect: $resizeLabel",
                onClick = onResizeModeClick,
                painter = appIconPainter(AppIconResource.PlayerAspectRatio),
            ),
        )
        if (compactPortraitLayout && onEpisodesClick != null) {
            add(PlayerControlAction(episodesLabel, onEpisodesClick, painter = appIconPainter(AppIconResource.PlayerEpisodes)))
        }
        onPreviousEpisodeClick?.let {
            add(PlayerControlAction("Previous episode", it, icon = Icons.Rounded.SkipPrevious))
        }
        onNextEpisodeClick?.let {
            add(PlayerControlAction(nextEpLabel, it, icon = Icons.Rounded.SkipNext))
        }
        onChaptersClick?.let {
            add(PlayerControlAction(chaptersLabel, it, icon = Icons.AutoMirrored.Rounded.Toc))
        }
        if (onPartyClick != null) {
            add(
                PlayerControlAction(
                    description = if (partyActive) "$partyLabel · Active" else partyLabel,
                    onClick = onPartyClick,
                    icon = Icons.Rounded.Groups,
                ),
            )
        }
        onSwitchEngineClick?.let {
            add(PlayerControlAction(switchEngineLabel, it, icon = Icons.Rounded.SwapHoriz))
        }
        onOpenInExternalPlayer?.let {
            add(PlayerControlAction(externalLabel, it, icon = Icons.AutoMirrored.Rounded.OpenInNew))
        }
        onVideoSettingsClick?.let {
            add(PlayerControlAction(videoSettingsLabel, it, icon = Icons.Rounded.Build))
        }
        add(PlayerControlAction(infoLabel, onStreamInfoClick, icon = Icons.Rounded.Info))
        onSubmitIntroClick?.let {
            add(PlayerControlAction(submitIntroLabel, it, icon = Icons.Rounded.Flag))
        }
    }

    val runtimeText = formatPlaybackRuntime(displayedPositionMs, playbackSnapshot.durationMs, showRemainingTime)
    val runtimeToggleLabel = stringResource(
        if (showRemainingTime) Res.string.compose_player_show_elapsed_time else Res.string.compose_player_show_remaining_time,
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        if (compactPortraitLayout) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.44f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable(role = Role.Button, onClickLabel = runtimeToggleLabel) {
                                onRuntimeClick()
                                onInteraction()
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = runtimeText,
                            style = MaterialTheme.nuvioTypeScale.labelSm.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                PlayerAction(
                    description = subtitleLabel,
                    painter = appIconPainter(AppIconResource.PlayerSubtitles),
                    iconSize = 16.dp,
                    buttonSize = 30.dp,
                    onClick = {
                        onInteraction()
                        onSubtitleClick()
                    },
                )
                PlayerAction(
                    description = audioLabel,
                    painter = appIconPainter(AppIconResource.PlayerAudioFilled),
                    iconSize = 16.dp,
                    buttonSize = 30.dp,
                    onClick = {
                        onInteraction()
                        onAudioClick()
                    },
                )
                PlayerPillButton(
                    label = selectedQuality.label,
                    compact = true,
                    onClick = {
                        onInteraction()
                        showMoreSheet = true
                    },
                )
                PlayerAction(
                    description = stringResource(Res.string.compose_player_more_actions),
                    icon = Icons.Rounded.MoreVert,
                    iconSize = 16.dp,
                    buttonSize = 30.dp,
                    onClick = {
                        onInteraction()
                        showMoreSheet = true
                    },
                )
                if (onToggleFullscreen != null) {
                    PlayerAction(
                        description = if (isFullscreen) "Exit full screen" else "Full screen",
                        icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        iconSize = 17.dp,
                        buttonSize = 30.dp,
                        onClick = {
                            onInteraction()
                            onToggleFullscreen()
                        },
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PlayerTimelineContentInset, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerPillButton(
                        label = stringResource(Res.string.compose_player_subs),
                        painter = appIconPainter(AppIconResource.PlayerSubtitles),
                        onClick = {
                            onInteraction()
                            onSubtitleClick()
                        },
                    )
                    PlayerPillButton(
                        label = audioLabel,
                        painter = appIconPainter(AppIconResource.PlayerAudioFilled),
                        onClick = {
                            onInteraction()
                            onAudioClick()
                        },
                    )
                    if (onEpisodesClick != null) {
                        PlayerPillButton(
                            label = episodesLabel,
                            painter = appIconPainter(AppIconResource.PlayerEpisodes),
                            onClick = {
                                onInteraction()
                                onEpisodesClick()
                            },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .widthIn(min = 44.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = runtimeToggleLabel,
                            onClick = {
                                onRuntimeClick()
                                onInteraction()
                            },
                        )
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = runtimeText,
                        style = MaterialTheme.nuvioTypeScale.bodyMd.copy(
                            fontSize = minOf(metrics.timeSize.value, 11f).sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Color.White,
                        maxLines = 1,
                    )
                }
                PlayerAction(
                    description = stringResource(Res.string.compose_player_more_actions),
                    icon = Icons.Rounded.MoreVert,
                    iconSize = 18.dp,
                    buttonSize = 34.dp,
                    onClick = {
                        onInteraction()
                        showMoreSheet = true
                    },
                )
                if (onToggleFullscreen != null) {
                    PlayerAction(
                        description = if (isFullscreen) "Exit full screen" else "Full screen",
                        icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        iconSize = 18.dp,
                        buttonSize = 34.dp,
                        onClick = {
                            onInteraction()
                            onToggleFullscreen()
                        },
                    )
                }
            }
        }
    }

    if (showMoreSheet) {
        PlayerMoreActionsDialog(
            selectedQuality = selectedQuality,
            onSelectQuality = { option ->
                VideoQualitySettings.setQuality(option)
                onInteraction()
            },
            actions = secondaryActions,
            onDismiss = { showMoreSheet = false },
            onActionClick = { action ->
                showMoreSheet = false
                onInteraction()
                action.onClick()
            },
        )
    }
}

@Composable
private fun PlayerMoreActionsDialog(
    selectedQuality: VideoQualityOption,
    onSelectQuality: (VideoQualityOption) -> Unit,
    actions: List<PlayerControlAction>,
    onDismiss: () -> Unit,
    onActionClick: (PlayerControlAction) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth(0.88f)
                .clip(shape)
                .background(Color(0xFF131317).copy(alpha = 0.96f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Player options",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "QUALITY",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    color = Color.White.copy(alpha = 0.56f),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VideoQualityOption.entries, key = { it.key }) { option ->
                        val active = option == selectedQuality
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color.White else Color.White.copy(alpha = 0.08f))
                                .border(
                                    0.75.dp,
                                    if (active) Color.Transparent else Color.White.copy(alpha = 0.14f),
                                    CircleShape,
                                )
                                .clickable { onSelectQuality(option) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = option.label,
                                color = if (active) Color(0xFF0E0E10) else Color.White.copy(alpha = 0.86f),
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                actions.forEach { action ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable { onActionClick(action) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when {
                            action.painter != null -> Icon(
                                painter = action.painter,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                            action.icon != null -> Icon(
                                imageVector = action.icon,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = action.description,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerPillButton(
    label: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    painter: Painter? = null,
    compact: Boolean = false,
) {
    Row(
        modifier = Modifier
            .height(if (compact) 30.dp else 34.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = if (compact) 9.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        when {
            painter != null -> Icon(
                painter = painter,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(if (compact) 14.dp else 15.dp),
            )
            icon != null -> Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(if (compact) 14.dp else 15.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.nuvioTypeScale.labelSm.copy(
                fontSize = if (compact) 10.5.sp else 11.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color.White,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun PlayerAction(
    description: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    painter: Painter? = null,
    iconSize: Dp = 22.dp,
    tint: Color = Color.White,
    buttonSize: Dp = 44.dp,
) {
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val glyph = (iconSize * 0.90f)
        if (painter != null) {
            Icon(painter, description, tint = tint, modifier = Modifier.size(glyph))
        } else if (icon != null) {
            Icon(icon, description, tint = tint, modifier = Modifier.size(glyph))
        }
    }
}

@Composable
internal fun playerControlActions(
    playbackSnapshot: PlayerPlaybackSnapshot,
    resizeMode: PlayerResizeMode,
    onSubtitleClick: () -> Unit,
    onAudioClick: () -> Unit,
    onSourcesClick: (() -> Unit)?,
    onEpisodesClick: (() -> Unit)?,
    onChaptersClick: (() -> Unit)?,
    onPreviousEpisodeClick: (() -> Unit)? = null,
    onNextEpisodeClick: (() -> Unit)?,
    onSpeedClick: () -> Unit,
    onResizeModeClick: () -> Unit,
    onVideoSettingsClick: (() -> Unit)?,
    onOpenInExternalPlayer: (() -> Unit)?,
    onStreamInfoClick: () -> Unit,
    onSubmitIntroClick: (() -> Unit)?,
): List<PlayerControlAction> =
    listOfNotNull(
        onPreviousEpisodeClick?.let {
            PlayerControlAction(
                "Previous episode", it,
                icon = Icons.Rounded.SkipPrevious, iconSize = 40.dp,
            )
        },
        onNextEpisodeClick?.let {
            PlayerControlAction(
                stringResource(Res.string.player_next_episode), it,
                icon = Icons.Rounded.SkipNext, iconSize = 40.dp,
            )
        },
        PlayerControlAction(
            stringResource(Res.string.compose_player_subtitles), onSubtitleClick,
            painter = appIconPainter(AppIconResource.PlayerSubtitles),
        ),
        PlayerControlAction(
            stringResource(Res.string.compose_player_audio), onAudioClick,
            painter = appIconPainter(AppIconResource.PlayerAudioFilled),
        ),
        PlayerControlAction(
            stringResource(resizeMode.labelRes), onResizeModeClick,
            painter = appIconPainter(AppIconResource.PlayerAspectRatio),
        ),
        onChaptersClick?.let {
            PlayerControlAction(
                stringResource(Res.string.compose_player_chapters), it,
                icon = Icons.AutoMirrored.Rounded.Toc,
            )
        },
        onSourcesClick?.let {
            PlayerControlAction(
                stringResource(Res.string.compose_player_sources), it,
                painter = appIconPainter(AppIconResource.PlayerSource),
            )
        },
        onEpisodesClick?.let {
            PlayerControlAction(
                stringResource(Res.string.compose_player_episodes), it,
                painter = appIconPainter(AppIconResource.PlayerEpisodes),
            )
        },
        PlayerControlAction(
            "${stringResource(Res.string.compose_player_speed)} ${formatPlaybackSpeedLabel(playbackSnapshot.playbackSpeed)}",
            onSpeedClick, icon = Icons.Rounded.Speed,
        ),
        onOpenInExternalPlayer?.let {
            PlayerControlAction(
                stringResource(Res.string.streams_open_external_player), it,
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
            )
        },
        PlayerControlAction(
            stringResource(Res.string.cd_stream_info), onStreamInfoClick,
            icon = Icons.Rounded.Info,
        ),
        onVideoSettingsClick?.let {
            PlayerControlAction(
                stringResource(Res.string.player_action_video_settings), it,
                icon = Icons.Rounded.Build,
            )
        },
        onSubmitIntroClick?.let {
            PlayerControlAction(
                stringResource(Res.string.submit_intro_action), it,
                icon = Icons.Rounded.Flag,
            )
        },
    )

internal data class PlayerControlAction(
    val description: String,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val painter: Painter? = null,
    val iconSize: Dp = 24.dp,
)
