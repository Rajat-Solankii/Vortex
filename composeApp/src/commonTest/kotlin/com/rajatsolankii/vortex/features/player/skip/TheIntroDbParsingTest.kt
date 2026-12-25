package com.rajatsolankii.vortex.features.player.skip

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TheIntroDbParsingTest {

    @Test
    fun parsesTvAndMovieSegmentsFromTheIntroDb() {
        val tv = TheIntroDbMediaResponse(
            tvdbId = 81189,
            type = "tv",
            season = 1,
            episode = 1,
            intro = listOf(TheIntroDbSegment(startMs = 228_643, endMs = 246_648)),
            recap = listOf(TheIntroDbSegment(startMs = null, endMs = 30_000)),
            credits = listOf(TheIntroDbSegment(startMs = 3_433_060, endMs = null)),
        )
        val tvIntervals = tv.toSkipIntervals(isMovie = false)
        assertEquals(3, tvIntervals.size)
        assertEquals("intro", tvIntervals[0].type)
        assertEquals("theintrodb", tvIntervals[0].provider)
        assertEquals(228.643, tvIntervals[0].startTime)
        assertEquals(246.648, tvIntervals[0].endTime)
        assertEquals("recap", tvIntervals[1].type)
        assertEquals(0.0, tvIntervals[1].startTime)
        assertEquals(30.0, tvIntervals[1].endTime)
        assertEquals("outro", tvIntervals[2].type)
        assertEquals(Double.MAX_VALUE, tvIntervals[2].endTime)

        val movie = TheIntroDbMediaResponse(
            tvdbId = 113,
            type = "movie",
            intro = listOf(TheIntroDbSegment(startMs = null, endMs = 38_000)),
            credits = listOf(TheIntroDbSegment(startMs = 8_455_327, endMs = null)),
        )
        val movieIntervals = movie.toSkipIntervals(isMovie = true)
        assertEquals(listOf("intro", "movie-credits"), movieIntervals.map { it.type })

        // Merging prefers IntroDB for overlapping categories while filling missing ones from TheIntroDB.
        val introDb = listOf(SkipInterval(10.0, 90.0, "intro", "introdb"))
        val merged = SkipIntroRepository.mergeIntervals(introDb, tvIntervals)
        assertTrue(merged.any { it.type == "intro" && it.provider == "introdb" })
        assertTrue(merged.any { it.type == "recap" && it.provider == "theintrodb" })
        assertTrue(merged.any { it.type == "outro" && it.provider == "theintrodb" })
    }
}
