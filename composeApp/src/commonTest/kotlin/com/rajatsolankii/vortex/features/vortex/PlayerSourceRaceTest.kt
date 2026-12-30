package com.rajatsolankii.vortex.features.vortex

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerSourceRaceTest {
    private val sources = VortexServers.sourcesFor(VortexEmbedTarget(55, false))
    private fun media(source: VortexEmbedSource) =
        VortexExtractedMedia(url = "https://example.org/stream.m3u8", embedUrl = source.url)

    @Test
    fun fasterSecondPlayerWinsAndCancelsOtherWork() = runTest {
        var cancelled = 0
        val started = mutableSetOf<VortexServer>()
        val winner = racePlayerSources(sources) { source, http ->
            started += source.server
            if (source == sources[1] && !http) {
                delay(125)
                media(source)
            } else {
                try { awaitCancellation() } finally { cancelled++ }
            }
        }
        assertEquals(sources[1].url, winner?.embedUrl)
        assertEquals(125L, currentTime)
        assertEquals(sources.take(2).map { it.server }.toSet(), started)
        assertEquals(3, cancelled)
    }

    @Test
    fun fastHttpWinDoesNotWaitForWebViews() = runTest {
        val winner = racePlayerSources(sources) { source, http ->
            if (!http || source != sources.first()) awaitCancellation()
            delay(40)
            media(source)
        }
        assertEquals(sources.first().url, winner?.embedUrl)
        assertEquals(40L, currentTime)
    }

    @Test
    fun slowServersAllowThirdWorkerAndNeverExceedThree() = runTest {
        var active = 0
        var peak = 0
        val winner = racePlayerSources(sources.drop(2)) { source, http ->
            assertTrue(!http)
            active++
            peak = maxOf(peak, active)
            try {
                if (source != sources[4]) awaitCancellation()
                delay(50)
                media(source)
            } finally { active-- }
        }
        assertEquals(sources[4].url, winner?.embedUrl)
        assertEquals(450L, currentTime)
        assertEquals(3, peak)
        assertEquals(0, active)
    }

    @Test
    fun failuresDrainTheQueueWithoutSequentialRetries() = runTest {
        val calls = mutableListOf<VortexEmbedSource>()
        assertNull(racePlayerSources(sources) { source, http ->
            if (!http) calls += source
            null
        })
        assertEquals(sources, calls)
        assertEquals(0L, currentTime)
    }

    @Test
    fun cancellingStartupStopsAllRequests() = runTest {
        var active = 0
        val startup = launch {
            racePlayerSources(sources) { _, _ ->
                active++
                try { awaitCancellation() } finally { active-- }
            }
        }
        runCurrent()
        assertEquals(4, active)
        startup.cancel()
        advanceUntilIdle()
        assertEquals(0, active)
    }

    @Test
    fun animeRecoverySkipsFailedAliasesAndCancelsSlowServers() = runTest {
        val refused = "https://example.org/failed.m3u8"
        var cancelled = false
        val winner = raceAnimeBackups(listOf("slow", "alias", "healthy"), setOf(refused)) { source ->
            when (source) {
                "slow" -> try { awaitCancellation() } finally { cancelled = true }
                "alias" -> VortexExtractedMedia(url = refused, embedUrl = source)
                else -> {
                    delay(80)
                    VortexExtractedMedia(url = "https://example.org/good.m3u8", embedUrl = source)
                }
            }
        }
        assertEquals("healthy", winner?.embedUrl)
        assertEquals(80L, currentTime)
        assertTrue(cancelled)
    }

    @Test
    fun animeRecoveryStopsWhenAllCandidatesHang() = runTest {
        var inFlight = 0
        var peak = 0
        val result = raceAnimeBackups(List(20) { it.toString() }, emptySet()) {
            inFlight++
            peak = maxOf(peak, inFlight)
            try { awaitCancellation() } finally { inFlight-- }
        }
        assertNull(result)
        assertEquals(3, peak)
        assertEquals(0, inFlight)
        assertEquals(12_000L, currentTime)
    }
}
