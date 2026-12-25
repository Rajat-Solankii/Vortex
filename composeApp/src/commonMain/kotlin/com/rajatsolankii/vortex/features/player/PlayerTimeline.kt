package com.rajatsolankii.vortex.features.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajatsolankii.vortex.core.ui.accentBrush
import com.rajatsolankii.vortex.core.ui.themePalette
import com.rajatsolankii.vortex.core.ui.nuvioTypeScale
import com.rajatsolankii.vortex.features.player.skip.AutoSkipSegmentType
import com.rajatsolankii.vortex.features.player.skip.SkipInterval
import com.rajatsolankii.vortex.features.streams.StreamBadge
import com.rajatsolankii.vortex.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import com.rajatsolankii.vortex.core.i18n.localizedEpisodeTitle

internal val PlayerTimelineContentInset = 2.dp

@Composable
internal fun PlayerTimelineDetails(
    title: String,
    seasonNumber: Int?,
    episodeNumber: Int?,
    episodeTitle: String?,
    releaseInfo: String?,
    metrics: PlayerLayoutMetrics,
    badges: List<StreamBadge> = emptyList(),
) {
    val typeScale = MaterialTheme.nuvioTypeScale
    val compactTitleSp = minOf(metrics.titleSize.value, 16f).sp
    val compactEpisodeSp = minOf(metrics.episodeInfoSize.value, 12.5f).sp
    val compactMetaSp = minOf(metrics.metadataSize.value, 11f).sp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PlayerTimelineContentInset),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            modifier = Modifier.fillMaxWidth(0.76f),
            style = typeScale.titleLg.copy(
                fontSize = compactTitleSp,
                lineHeight = compactTitleSp * 1.18f,
                fontWeight = FontWeight.Medium,
            ),
            color = Color.White.copy(alpha = 0.94f),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (seasonNumber != null && episodeNumber != null) {
            val episodeCode = stringResource(Res.string.compose_player_episode_code_full, seasonNumber, episodeNumber)
            val displayEpisodeTitle = localizedEpisodeTitle(episodeTitle, episodeNumber)
            Text(
                text = if (displayEpisodeTitle.isNullOrBlank()) episodeCode else "$episodeCode • $displayEpisodeTitle",
                modifier = Modifier.fillMaxWidth(0.76f),
                style = typeScale.bodyMd.copy(
                    fontSize = compactEpisodeSp,
                    fontWeight = FontWeight.Normal,
                ),
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (badges.isNotEmpty()) {
            PlayerBadges(badges = badges, modifier = Modifier.padding(vertical = 3.dp))
        }
        if (!releaseInfo.isNullOrBlank()) {
            Text(
                text = releaseInfo,
                style = typeScale.labelSm.copy(fontSize = compactMetaSp),
                color = Color.White.copy(alpha = 0.56f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal val IntroTimelineHighlightColor = Color(0xFFFBBF24)
internal val OutroTimelineHighlightColor = Color(0xFF38BDF8)

internal data class TimelineHighlightSegment(
    val startFraction: Float,
    val endFraction: Float,
    val color: Color,
)

internal fun resolveTimelineHighlightSegments(
    skipIntervals: List<SkipInterval>,
    durationMs: Long,
): List<TimelineHighlightSegment> {
    if (durationMs <= 0L || skipIntervals.isEmpty()) return emptyList()
    val durationSeconds = durationMs / 1000.0
    return skipIntervals.mapNotNull { interval ->
        val color = when (AutoSkipSegmentType.fromSkipIntervalType(interval.type)) {
            AutoSkipSegmentType.INTRO -> IntroTimelineHighlightColor
            AutoSkipSegmentType.OUTRO, AutoSkipSegmentType.MOVIE_CREDITS -> OutroTimelineHighlightColor
            else -> return@mapNotNull null
        }
        val startSec = interval.startTime
        val rawEndSec = if (interval.endTime == Double.MAX_VALUE) durationSeconds else interval.endTime
        if (!startSec.isFinite() || !rawEndSec.isFinite()) return@mapNotNull null
        val clampedStart = startSec.coerceIn(0.0, durationSeconds)
        val clampedEnd = rawEndSec.coerceIn(0.0, durationSeconds)
        if (clampedEnd <= clampedStart) return@mapNotNull null
        TimelineHighlightSegment(
            startFraction = (clampedStart / durationSeconds).toFloat().coerceIn(0f, 1f),
            endFraction = (clampedEnd / durationSeconds).toFloat().coerceIn(0f, 1f),
            color = color,
        )
    }.distinct()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerTimeline(
    snapshot: PlayerPlaybackSnapshot,
    displayedPositionMs: Long,
    onScrubChange: (Long) -> Unit,
    onScrubFinished: (Long) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Each chapter after the first gets a mark where it starts. */
    chapters: List<PlayerChapter> = emptyList(),
    skipIntervals: List<SkipInterval> = emptyList(),
    compact: Boolean = false,
) {
    val durationMs = snapshot.durationMs.coerceAtLeast(0L)
    val rangeEnd = durationMs.coerceAtLeast(1L).toFloat()
    val bufferedFraction = (snapshot.bufferedPositionMs.toFloat() / rangeEnd).coerceIn(0f, 1f)
    val highlightSegments = remember(skipIntervals, durationMs) {
        resolveTimelineHighlightSegments(skipIntervals, durationMs)
    }
    val accent = MaterialTheme.colorScheme.primary
    val accentBrush = MaterialTheme.themePalette.accentBrush()
    val description = stringResource(Res.string.player_seek_position)
    var scrubPosition by remember { mutableStateOf<Long?>(null) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isInteracting = enabled && durationMs > 0L && (isPressed || isDragged)
    val trackThickness by animateDpAsState(
        targetValue = if (isInteracting) (if (compact) 7.dp else 10.dp) else (if (compact) 4.dp else 6.dp),
        animationSpec = tween(durationMillis = if (isInteracting) 140 else 180),
        label = "playerTimelineThickness",
    )

    val sliderState = remember(rangeEnd) { SliderState(trackRange = 0f..rangeEnd) }
    sliderState.value = displayedPositionMs.coerceIn(0L, durationMs).toFloat()

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Slider(
            state = sliderState,
            onValueChange = { value ->
                val position = value.toLong().coerceIn(0L, durationMs)
                scrubPosition = position
                onScrubChange(position)
            },
            onValueChangeFinished = {
                onScrubFinished((scrubPosition ?: displayedPositionMs).coerceIn(0L, durationMs))
                scrubPosition = null
            },
            enabled = enabled && durationMs > 0L,
            interactionSource = interactionSource,
            thumb = {},
            track = { state ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(if (compact) 22.dp else 48.dp)
                        .drawBehind {
                            val trackHeight = trackThickness.toPx()
                            val trackOrigin = Offset(
                                0f,
                                if (compact) (size.height - trackHeight) / 2f else 35.dp.toPx() - trackHeight / 2f,
                            )
                            val radius = CornerRadius(trackHeight / 2)
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.3f),
                                topLeft = trackOrigin,
                                size = Size(size.width, trackHeight),
                                cornerRadius = radius,
                            )
                            drawRoundRect(
                                color = accent.copy(alpha = 0.35f),
                                topLeft = trackOrigin,
                                size = Size(size.width * bufferedFraction, trackHeight),
                                cornerRadius = radius,
                            )
                            drawRoundRect(
                                brush = accentBrush,
                                topLeft = trackOrigin,
                                size = Size(size.width * (state.value / rangeEnd).coerceIn(0f, 1f), trackHeight),
                                cornerRadius = radius,
                            )
                            if (highlightSegments.isNotEmpty()) {
                                val minWidth = 3.dp.toPx()
                                highlightSegments.forEach { segment ->
                                    val startX = size.width * segment.startFraction
                                    val segWidth = (size.width * (segment.endFraction - segment.startFraction))
                                        .coerceAtLeast(minWidth)
                                        .coerceAtMost((size.width - startX).coerceAtLeast(0f))
                                    if (segWidth <= 0f) return@forEach
                                    drawRoundRect(
                                        color = segment.color.copy(alpha = 0.88f),
                                        topLeft = Offset(startX, trackOrigin.y),
                                        size = Size(segWidth, trackHeight),
                                        cornerRadius = radius,
                                    )
                                }
                            }
                            if (durationMs > 0L && !compact) {
                                val progressX = size.width * (state.value / rangeEnd).coerceIn(0f, 1f)
                                val thumbRadius = trackHeight * (if (isInteracting) 1.25f else 1.05f)
                                val center = Offset(progressX, trackOrigin.y + trackHeight / 2f)
                                drawCircle(color = Color.Black.copy(alpha = 0.25f), radius = thumbRadius + 2.dp.toPx(), center = center)
                                drawCircle(color = accent, radius = thumbRadius, center = center)
                                drawCircle(color = Color.White, radius = thumbRadius * 0.42f, center = center)
                            }
                            if (durationMs > 0L) {
                                val markWidth = 2.dp.toPx()
                                chapters.forEach { chapter ->
                                    val fraction = chapter.startMs / rangeEnd
                                    if (fraction <= 0f || fraction >= 1f) return@forEach
                                    drawRect(
                                        color = Color.Black.copy(alpha = 0.6f),
                                        topLeft = Offset(size.width * fraction - markWidth / 2f, trackOrigin.y),
                                        size = Size(markWidth, trackHeight),
                                    )
                                }
                            }
                        },
                )
            },
            modifier = if (compact) {
                modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .semantics { contentDescription = description }
            } else {
                modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .wrapContentHeight(Alignment.Bottom, unbounded = true)
                    .requiredHeight(48.dp)
                    .semantics { contentDescription = description }
            },
        )
    }
}

/**
 * The name of the chapter at [positionMs], or "Chapter N" when the file gives it none. Hidden when
 * "Show Chapter Title" is off.
 */
@Composable
internal fun PlayerChapterTitle(
    chapters: List<PlayerChapter>,
    positionMs: Long,
    modifier: Modifier = Modifier,
) {
    val settings by PlayerSettingsRepository.uiState.collectAsState()
    if (!settings.chapterTitleEnabled) return
    val index = PlayerChapters.indexAt(chapters, positionMs)
    if (index < 0) return
    Text(
        text = chapters[index].title ?: stringResource(Res.string.compose_player_chapter_number, index + 1),
        style = MaterialTheme.nuvioTypeScale.bodyMd,
        color = Color.White.copy(alpha = 0.9f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = PlayerTimelineContentInset),
    )
}
