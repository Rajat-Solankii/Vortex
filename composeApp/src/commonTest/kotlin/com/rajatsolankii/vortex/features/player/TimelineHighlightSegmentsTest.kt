package com.rajatsolankii.vortex.features.player

import com.rajatsolankii.vortex.features.player.skip.SkipInterval
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TimelineHighlightSegmentsTest {

    @Test
    fun mapsIntroAndOutroTypesAndClampsOpenEndedOutro() {
        val intervals = listOf(
            SkipInterval(startTime = 30.0, endTime = 120.0, type = "op", provider = "aniskip"),
            SkipInterval(startTime = 1300.0, endTime = Double.MAX_VALUE, type = "outro", provider = "theintrodb"),
            SkipInterval(startTime = 200.0, endTime = 240.0, type = "recap", provider = "introdb"),
        )

        val segments = resolveTimelineHighlightSegments(intervals, durationMs = 1_500_000L)

        assertEquals(2, segments.size)
        assertEquals(IntroTimelineHighlightColor, segments[0].color)
        assertEquals(0.02f, segments[0].startFraction, 0.0001f)
        assertEquals(0.08f, segments[0].endFraction, 0.0001f)
        assertEquals(OutroTimelineHighlightColor, segments[1].color)
        assertEquals(1300f / 1500f, segments[1].startFraction, 0.0001f)
        assertEquals(1.0f, segments[1].endFraction, 0.0001f)
    }

    @Test
    fun mapsMovieCreditsAndIgnoresInvalidOrZeroDuration() {
        val intervals = listOf(
            SkipInterval(startTime = 100.0, endTime = 90.0, type = "intro", provider = "introdb"),
            SkipInterval(startTime = Double.NaN, endTime = 50.0, type = "intro", provider = "introdb"),
            SkipInterval(startTime = 500.0, endTime = 700.0, type = "movie-credits", provider = "introdb"),
        )

        assertTrue(resolveTimelineHighlightSegments(intervals, durationMs = 0L).isEmpty())

        val segments = resolveTimelineHighlightSegments(intervals, durationMs = 600_000L)
        assertEquals(1, segments.size)
        assertEquals(OutroTimelineHighlightColor, segments[0].color)
        assertEquals(500f / 600f, segments[0].startFraction, 0.0001f)
        assertEquals(1.0f, segments[0].endFraction, 0.0001f)
    }
}
