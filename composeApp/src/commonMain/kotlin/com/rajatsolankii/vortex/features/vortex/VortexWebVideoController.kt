package com.rajatsolankii.vortex.features.vortex

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Drives the `<video>` element inside an embed server's web player so Vortex can show its own
 * native controls on top of it, whichever frame (often a cross-origin iframe) the video lives in.
 *
 * The platform web view reports state with [onState] and sends commands through [sender].
 * Until a video is found ([isAttached] is false) the site's own player stays usable.
 */
@Stable
class VortexWebVideoController {
    var isAttached by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var bufferedMs by mutableLongStateOf(0L)
        private set
    var playbackSpeed by mutableFloatStateOf(1f)
        private set

    /** True once real frames are playing; until then Vortex's loading screen stays up. */
    var hasStarted by mutableStateOf(false)
        private set

    /** False when the platform can't reach the video; the site's own player is shown then. */
    var isBridgeAvailable by mutableStateOf(true)
        private set

    internal fun markBridgeUnavailable() {
        isBridgeAvailable = false
    }

    /** Set by the platform web view: delivers a JSON command to the frame that owns the video. */
    internal var sender: ((String) -> Unit)? = null

    internal fun onState(
        positionMs: Long,
        durationMs: Long,
        bufferedMs: Long,
        paused: Boolean,
        buffering: Boolean,
        speed: Float,
    ) {
        isAttached = true
        this.positionMs = positionMs.coerceAtLeast(0L)
        this.durationMs = durationMs.coerceAtLeast(0L)
        this.bufferedMs = bufferedMs.coerceAtLeast(0L)
        isPlaying = !paused
        isBuffering = buffering
        playbackSpeed = speed
        if (!paused && !buffering && positionMs > 0L) hasStarted = true
    }

    internal fun reset() {
        hasStarted = false
        isAttached = false
        isPlaying = false
        isBuffering = false
        positionMs = 0L
        durationMs = 0L
        bufferedMs = 0L
        playbackSpeed = 1f
    }

    fun play() = send("""{"cmd":"play"}""").also { isPlaying = true }

    fun pause() = send("""{"cmd":"pause"}""").also { isPlaying = false }

    fun togglePlay() = if (isPlaying) pause() else play()

    fun seekTo(targetMs: Long) {
        val clamped = if (durationMs > 0) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
        positionMs = clamped
        send("""{"cmd":"seek","ms":$clamped}""")
    }

    fun seekBy(deltaMs: Long) = seekTo(positionMs + deltaMs)

    fun setSpeed(speed: Float) {
        playbackSpeed = speed
        send("""{"cmd":"rate","value":$speed}""")
    }

    private fun send(json: String) {
        sender?.invoke(json)
    }
}
