package com.rajatsolankii.vortex.features.streams

import com.rajatsolankii.vortex.features.addons.PenguPlaySource
import com.rajatsolankii.vortex.features.player.VideoQualityOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BestServerRankerTest {

    @Test
    fun parsesAndFormatsFileSizeFromHintsAndDescription() {
        val hintStream = StreamItem(
            name = "1080p",
            url = "https://cdn.example.com/movie.mp4",
            addonName = PenguPlaySource.NAME,
            addonId = PenguPlaySource.ADDON_ID,
            behaviorHints = StreamBehaviorHints(videoSize = 3_030_000_000L),
        )
        assertEquals(3_030_000_000L, BestServerRanker.parseSizeBytes(hintStream))
        assertEquals("3 GB", BestServerRanker.formatSize(3_030_000_000L))

        val descStream = StreamItem(
            name = "4K",
            description = "Movie (2024)\n2160p · HEVC\nSource: 2Peckle\n12.4 GB",
            url = "https://cdn.example.com/movie4k.mp4",
            addonName = PenguPlaySource.NAME,
            addonId = PenguPlaySource.ADDON_ID,
        )
        assertEquals("12.4 GB", BestServerRanker.formatSize(BestServerRanker.parseSizeBytes(descStream)))
        assertEquals("PenguPlay · 2Peckle", BestServerRanker.extractServerName(descStream))
        assertEquals("HEVC", BestServerRanker.detectCodecLabel(descStream))
    }

    @Test
    fun ranksBestMatchFirstAndMarksOnlyOneWinner() {
        val stream4k = StreamItem(
            name = "4K · 2Peckle",
            description = "2160p · HEVC · 14.2 GB\nSource: 2Peckle",
            url = "https://cdn.example.com/4k.mp4",
            addonName = PenguPlaySource.NAME,
            addonId = PenguPlaySource.ADDON_ID,
        )
        val stream1080 = StreamItem(
            name = "1080p · 2Peckle",
            description = "1080p · H.264 · 3.0 GB\nSource: 2Peckle",
            url = "https://cdn.example.com/1080.mp4",
            addonName = PenguPlaySource.NAME,
            addonId = PenguPlaySource.ADDON_ID,
        )
        val stream480 = StreamItem(
            name = "480p · Mirror",
            description = "480p · 600 MB",
            url = "https://cdn.example.com/480.mp4",
            addonName = PenguPlaySource.NAME,
            addonId = PenguPlaySource.ADDON_ID,
        )

        val autoRanked = BestServerRanker.rank(
            streams = listOf(stream480, stream4k, stream1080),
            preferredQuality = VideoQualityOption.AUTO,
            isEpisode = false,
        )
        assertEquals("1080p", autoRanked.first().qualityLabel)
        assertTrue(autoRanked.first().isBestMatch)
        assertEquals(1, autoRanked.count { it.isBestMatch })
        assertTrue(autoRanked.any { it.qualityLabel == "4K" && it.sizeLabel == "14.2 GB" })

        val q4kRanked = BestServerRanker.rank(
            streams = listOf(stream480, stream1080, stream4k),
            preferredQuality = VideoQualityOption.Q2160,
            isEpisode = false,
        )
        assertEquals("4K", q4kRanked.first().qualityLabel)
        assertEquals("14.2 GB", q4kRanked.first().sizeLabel)
    }

    @Test
    fun favorsPreferredBingeGroupAndLanguage() {
        val enOther = StreamItem(
            name = "1080p English",
            description = "1080p · H.264 · 2.5 GB",
            url = "https://cdn.example.com/other.mp4",
            addonName = PenguPlaySource.NAME,
            addonId = PenguPlaySource.ADDON_ID,
            behaviorHints = StreamBehaviorHints(bingeGroup = "group-a"),
        )
        val hiSameGroup = StreamItem(
            name = "1080p Hindi",
            description = "1080p · H.264 · 2.5 GB",
            url = "https://cdn.example.com/same.mp4",
            addonName = PenguPlaySource.NAME,
            addonId = PenguPlaySource.ADDON_ID,
            behaviorHints = StreamBehaviorHints(bingeGroup = "group-b"),
        )

        val ranked = BestServerRanker.rank(
            streams = listOf(enOther, hiSameGroup),
            preferredQuality = VideoQualityOption.Q1080,
            preferredBingeGroup = "group-b",
            preferredLanguages = listOf("hi"),
        )
        assertEquals("https://cdn.example.com/same.mp4", ranked.first().stream.url)
    }

    @Test
    fun filtersStrictlyToExactQualityAcrossAllTiers() {
        val s4k = StreamItem(name = "4K Mirror", url = "https://cdn.example.com/4k.mp4", addonName = PenguPlaySource.NAME, addonId = PenguPlaySource.ADDON_ID)
        val s1080 = StreamItem(name = "1080p Mirror", url = "https://cdn.example.com/1080.mp4", addonName = PenguPlaySource.NAME, addonId = PenguPlaySource.ADDON_ID)
        val s720 = StreamItem(name = "720p Mirror", url = "https://cdn.example.com/720.mp4", addonName = PenguPlaySource.NAME, addonId = PenguPlaySource.ADDON_ID)
        val sUnknown = StreamItem(name = "Vortex Player 1", url = "https://example.com/embed", addonName = "Vortex", addonId = "vortex")
        val all = listOf(s4k, s1080, s720, sUnknown)

        assertEquals(4, com.rajatsolankii.vortex.features.player.filterStreamsByExactQuality(all, VideoQualityOption.AUTO).size)
        assertEquals(listOf(s4k), com.rajatsolankii.vortex.features.player.filterStreamsByExactQuality(all, VideoQualityOption.Q2160))
        assertEquals(listOf(s1080), com.rajatsolankii.vortex.features.player.filterStreamsByExactQuality(all, VideoQualityOption.Q1080))
        assertEquals(listOf(s720), com.rajatsolankii.vortex.features.player.filterStreamsByExactQuality(all, VideoQualityOption.Q720))
        assertEquals(emptyList(), com.rajatsolankii.vortex.features.player.filterStreamsByExactQuality(all, VideoQualityOption.Q480))
        // Active unknown/adaptive stream is included only when live ExoPlayer tracks confirm that height.
        assertEquals(
            listOf(s1080, sUnknown),
            com.rajatsolankii.vortex.features.player.filterStreamsByExactQuality(all, VideoQualityOption.Q1080, currentStream = sUnknown, currentStreamHeights = setOf(1080, 720)),
        )
    }
}
