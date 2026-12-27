package com.rajatsolankii.vortex.features.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.NuvioBackButton
import com.rajatsolankii.vortex.core.ui.NuvioTokens
import com.rajatsolankii.vortex.core.ui.PlatformBackHandler
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.generated.resources.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

internal enum class PlaybackStartupStage { Loading, Selecting, FindingNode, Preparing }

private val STARTUP_CINEMA_LINES = listOf(
    "Every great frame begins just past the buffer.",
    "Dimming the lights—almost ready.",
    "Finding the cleanest stream for your screen...",
    "Tuning audio and video for smooth play...",
    "Good cinema rewards a brief breath before takeoff.",
)

@Composable
internal fun PlaybackStartupScreen(
    title: String,
    stage: PlaybackStartupStage,
    backdropArtwork: String? = null,
    logoUrl: String? = null,
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
    episodeTitle: String? = null,
    releaseInfo: String? = null,
    serverLabel: String? = null,
    genres: List<String> = emptyList(),
    onCancel: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val colors = tokens.colors
    val status = stringResource(
        when (stage) {
            PlaybackStartupStage.Loading -> Res.string.player_loading_data
            PlaybackStartupStage.Selecting -> Res.string.player_selecting_server
            PlaybackStartupStage.FindingNode -> Res.string.player_finding_node
            PlaybackStartupStage.Preparing -> Res.string.player_preparing_playback
        },
    )
    val stageFraction by animateFloatAsState(
        targetValue = (stage.ordinal + 1).toFloat() / PlaybackStartupStage.entries.size.toFloat(),
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "startupStageProgress",
    )
    val pulse = rememberInfiniteTransition(label = "startupTitlePulse")
    val titleAlpha by pulse.animateFloat(
        initialValue = 0.36f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "startupTitleAlpha",
    )
    var lineIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3_200L)
            lineIndex = (lineIndex + 1) % STARTUP_CINEMA_LINES.size
        }
    }

    val contextLine = remember(seasonNumber, episodeNumber, episodeTitle, releaseInfo, genres) {
        if (seasonNumber != null && episodeNumber != null) {
            buildString {
                append("S$seasonNumber · E$episodeNumber")
                episodeTitle?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    append(" — ")
                    append(it)
                }
            }
        } else {
            buildList {
                releaseInfo?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
                genres.take(2).filter { it.isNotBlank() }.forEach(::add)
            }.joinToString(" · ")
        }
    }

    PlatformBackHandler(enabled = true, onBack = onCancel)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        if (!backdropArtwork.isNullOrBlank()) {
            AsyncImage(
                model = backdropArtwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.06f
                        scaleY = 1.06f
                    }
                    .alpha(0.38f),
            )
        }

        // Matte dark-cinema vertical vignette (no radial glow).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val vertical = Brush.verticalGradient(
                        0.0f to colors.background.copy(alpha = 0.84f),
                        0.38f to colors.background.copy(alpha = 0.56f),
                        0.72f to colors.background.copy(alpha = 0.88f),
                        1.0f to colors.background,
                    )
                    onDrawBehind {
                        drawRect(vertical)
                    }
                },
        )

        // Top-left back button matching the Details/Player top chrome.
        NuvioBackButton(
            onClick = onCancel,
            contentDescription = stringResource(Res.string.action_cancel),
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )

        // Center hero: pulsing movie/show logo or title + episode/year + slim stage bar + quote.
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .safeDrawingPadding()
                .widthIn(max = 440.dp)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            var logoFailed by remember(logoUrl) { mutableStateOf(false) }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.graphicsLayer { alpha = titleAlpha },
            ) {
                if (!logoUrl.isNullOrBlank() && !logoFailed) {
                    AsyncImage(
                        model = logoUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        onError = { logoFailed = true },
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .height(72.dp),
                    )
                } else {
                    Text(
                        text = title.ifBlank { "Loading" },
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.3.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (contextLine.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = contextLine,
                    color = colors.textPrimary.copy(alpha = 0.86f),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!serverLabel.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.09f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.accent),
                    )
                    Text(
                        text = serverLabel,
                        color = Color.White.copy(alpha = 0.90f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            // Slim frosted progress track reflecting the real startup stage.
            Box(
                modifier = Modifier
                    .widthIn(max = 220.dp)
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(stageFraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(colors.accent),
                )
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = status,
                color = colors.textSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )

            Spacer(Modifier.height(14.dp))

            Crossfade(
                targetState = lineIndex,
                animationSpec = tween(
                    durationMillis = NuvioTokens.Motion.slowMillis,
                    easing = NuvioTokens.Motion.standard,
                ),
                label = "startupQuote",
            ) { idx ->
                Text(
                    text = "\u201C${STARTUP_CINEMA_LINES[idx]}\u201D",
                    color = colors.textPrimary.copy(alpha = 0.68f),
                    fontSize = 12.sp,
                    fontStyle = FontStyle.Italic,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(22.dp))

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.action_cancel),
                    color = colors.textPrimary.copy(alpha = 0.90f),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
