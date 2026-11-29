package com.rajatsolankii.vortex.features.vortex

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private const val SEEK_STEP_MS = 10_000L
private const val AUTO_HIDE_MS = 3_000L
private val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)

/**
 * Vortex's own player controls drawn over an embed server's video. Sits on top of the web
 * player and takes every touch, so the site's own controls and overlays are never tapped.
 */
@Composable
internal fun VortexNativeControls(
    controller: VortexWebVideoController,
    title: String,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(true) }
    var interactions by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(visible, interactions, controller.isPlaying, scrubbing) {
        if (visible && controller.isPlaying && !scrubbing) {
            delay(AUTO_HIDE_MS)
            visible = false
        }
    }
    fun poke() {
        visible = true
        interactions++
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(controller) {
                detectTapGestures(
                    onTap = { if (visible) visible = false else poke() },
                    onDoubleTap = { offset ->
                        controller.seekBy(if (offset.x < size.width / 2) -SEEK_STEP_MS else SEEK_STEP_MS)
                        poke()
                    },
                )
            },
    ) {
        val compact = maxWidth < 480.dp
        AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.55f),
                            0.35f to Color.Black.copy(alpha = 0.15f),
                            0.65f to Color.Black.copy(alpha = 0.15f),
                            1f to Color.Black.copy(alpha = 0.7f),
                        ),
                    ),
            ) {
                if (fullscreen) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }

                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 28.dp else 44.dp),
                ) {
                    RoundControl(Icons.Rounded.Replay10, "Back 10 seconds", 44.dp) {
                        controller.seekBy(-SEEK_STEP_MS)
                        poke()
                    }
                    Box(
                        modifier = Modifier
                            .size(if (compact) 60.dp else 68.dp)
                            .clip(CircleShape)
                            .background(VortexColors.Purple.copy(alpha = 0.9f))
                            .clickable {
                                controller.togglePlay()
                                poke()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (controller.isBuffering) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
                        } else {
                            Icon(
                                imageVector = if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (controller.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }
                    RoundControl(Icons.Rounded.Forward10, "Forward 10 seconds", 44.dp) {
                        controller.seekBy(SEEK_STEP_MS)
                        poke()
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = if (fullscreen) 14.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val duration = controller.durationMs
                    val shownPosition = if (scrubbing) (scrubFraction * duration).toLong() else controller.positionMs
                    Text(formatPlayerTime(shownPosition), color = Color.White, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = if (duration > 0) (shownPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                        onValueChange = {
                            scrubbing = true
                            scrubFraction = it
                            poke()
                        },
                        onValueChangeFinished = {
                            if (duration > 0) controller.seekTo((scrubFraction * duration).toLong())
                            scrubbing = false
                        },
                        enabled = duration > 0,
                        colors = SliderDefaults.colors(
                            thumbColor = VortexColors.PurpleLight,
                            activeTrackColor = VortexColors.Purple,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(formatPlayerTime(duration), color = Color.White, fontSize = 12.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${formatSpeed(controller.playbackSpeed)}x",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.15f))
                            .clickable {
                                val next = SPEEDS[(SPEEDS.indexOf(controller.playbackSpeed) + 1).mod(SPEEDS.size)]
                                controller.setSpeed(next)
                                poke()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    RoundControl(
                        icon = if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        description = if (fullscreen) "Exit full screen" else "Full screen",
                        size = 36.dp,
                    ) {
                        onToggleFullscreen()
                        poke()
                    }
                }
            }
        }
        // Mid-playback buffering spinner while the controls are hidden.
        if (!visible && controller.isBuffering) {
            CircularProgressIndicator(
                color = VortexColors.PurpleLight,
                strokeWidth = 3.dp,
                modifier = Modifier.align(Alignment.Center).size(40.dp),
            )
        }
    }
}

@Composable
private fun RoundControl(icon: ImageVector, description: String, size: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(size * 0.7f))
    }
}

internal fun formatPlayerTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val mm = minutes.toString().padStart(2, '0')
    val ss = seconds.toString().padStart(2, '0')
    return if (hours > 0) "$hours:$mm:$ss" else "$minutes:$ss"
}

private fun formatSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()
