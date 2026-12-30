package com.rajatsolankii.vortex.features.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackStallPolicyTest {

    @Test
    fun triggersOnlyWhenBufferingAndPlayingPastThreshold() {
        assertFalse(
            shouldFailOverStalledPlayback(
                allowFailover = true,
                isLoading = true,
                playWhenReady = true,
                elapsedMs = STREAM_STALL_FAILOVER_MS - 1L,
                alreadyTriggered = false,
            ),
        )
        assertFalse(
            shouldFailOverStalledPlayback(
                allowFailover = true,
                isLoading = false,
                playWhenReady = true,
                elapsedMs = STREAM_STALL_FAILOVER_MS,
                alreadyTriggered = false,
            ),
        )
        assertFalse(
            shouldFailOverStalledPlayback(
                allowFailover = true,
                isLoading = true,
                playWhenReady = false,
                elapsedMs = STREAM_STALL_FAILOVER_MS,
                alreadyTriggered = false,
            ),
        )
        assertFalse(
            shouldFailOverStalledPlayback(
                allowFailover = false,
                isLoading = true,
                playWhenReady = true,
                elapsedMs = STREAM_STALL_FAILOVER_MS,
                alreadyTriggered = false,
            ),
        )
        assertFalse(
            shouldFailOverStalledPlayback(
                allowFailover = true,
                isLoading = true,
                playWhenReady = true,
                elapsedMs = STREAM_STALL_FAILOVER_MS,
                alreadyTriggered = true,
            ),
        )
        assertTrue(
            shouldFailOverStalledPlayback(
                allowFailover = true,
                isLoading = true,
                playWhenReady = true,
                elapsedMs = STREAM_STALL_FAILOVER_MS,
                alreadyTriggered = false,
            ),
        )
    }
}
