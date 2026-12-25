package com.rajatsolankii.vortex.features.vortex

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PriorityRaceTest {
    @Test
    fun zeroDelayRacesAllCandidatesSimultaneouslyAndFastestWins() = runTest {
        val winner = raceInPriorityOrder(
            candidates = listOf("slow1", "slow2", "fast"),
            staggerMs = 0L,
            leadHeadStartMs = 0L,
        ) { id ->
            when (id) {
                "slow1" -> { delay(5_000L); "slow1" }
                "slow2" -> { delay(2_000L); "slow2" }
                else -> { delay(10L); "fast" }
            }
        }
        assertEquals("fast", winner)
    }
}
