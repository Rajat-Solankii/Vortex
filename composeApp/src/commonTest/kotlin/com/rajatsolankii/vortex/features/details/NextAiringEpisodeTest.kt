package com.rajatsolankii.vortex.features.details

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NextAiringEpisodeTest {

    @Test
    fun parserExtractsNextAiringEpisodeFromMetaJson() {
        val payload = """
            {
              "meta": {
                "id": "anilist:151807",
                "type": "series",
                "name": "Solo Leveling",
                "nextAiringEpisode": {
                  "episode": 5,
                  "airingAt": 1766678400,
                  "season": 2
                }
              }
            }
        """.trimIndent()
        val parsed = MetaDetailsParser.parse(payload)
        assertEquals(NextAiringEpisode(episode = 5, airingAtEpochSeconds = 1766678400L, season = 2), parsed.nextAiringEpisode)
    }

    @Test
    fun formatterProducesCountdownAndLocalTime() {
        // 2026-01-01 12:00:00 UTC = 1767268800
        val nowMs = 1767268800L * 1000L
        val sameDay = NextAiringEpisode(episode = 5, airingAtEpochSeconds = 1767268800L + 3 * 3600L + 30 * 60L)
        val formattedSameDay = formatNextAiringEpisode(sameDay, nowEpochMs = nowMs, utcOffsetMinutes = 0)
        assertNotNull(formattedSameDay)
        assertTrue(formattedSameDay.contains("Next Ep 5"))
        assertTrue(formattedSameDay.contains("In 3h 30m"))
        assertTrue(formattedSameDay.contains("Today 3:30 PM"))

        val season2 = NextAiringEpisode(episode = 7, airingAtEpochSeconds = 1767268800L + 2 * 86_400L, season = 2)
        val formattedS2 = formatNextAiringEpisode(season2, nowEpochMs = nowMs, utcOffsetMinutes = 0)
        assertNotNull(formattedS2)
        assertTrue(formattedS2.startsWith("S2 E7"))
        assertTrue(formattedS2.contains("In 2d"))

        val airingNow = NextAiringEpisode(episode = 4, airingAtEpochSeconds = 1767268800L - 300L)
        assertEquals("Next Ep 4 · Airing now", formatNextAiringEpisode(airingNow, nowEpochMs = nowMs, utcOffsetMinutes = 0))

        val old = NextAiringEpisode(episode = 3, airingAtEpochSeconds = 1767268800L - 7_200L)
        assertNull(formatNextAiringEpisode(old, nowEpochMs = nowMs, utcOffsetMinutes = 0))
    }
}
