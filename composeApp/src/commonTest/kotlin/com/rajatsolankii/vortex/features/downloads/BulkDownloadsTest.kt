package com.rajatsolankii.vortex.features.downloads

import com.rajatsolankii.vortex.features.player.VideoQualityOption
import com.rajatsolankii.vortex.features.settings.ContentFilterSettings
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import com.rajatsolankii.vortex.features.vortex.VortexAnimeServerRegistry
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BulkDownloadsTest {

    @Test
    fun animeServerOptionsIncludeAutoFirstAndAllVisibleServers() {
        val adultId = 900_123
        val normalId = 900_124
        VortexAnimeBackend.rememberAniListSummary(
            buildJsonObject {
                put("id", adultId)
                put("isAdult", true)
                putJsonArray("genres") { add("Hentai") }
            },
        )
        VortexAnimeBackend.rememberAniListSummary(
            buildJsonObject {
                put("id", normalId)
                put("isAdult", false)
                putJsonArray("genres") { add("Action") }
            },
        )

        val previousHideAdult = ContentFilterSettings.isHidingAdultContent()
        try {
            ContentFilterSettings.setHideAdultContent(true)
            val hiddenOptions = BulkDownloads.serverOptions(
                DownloadTitleRef(type = "series", metaId = "anilist:$adultId", title = "Sample Adult"),
            )
            assertTrue(hiddenOptions.first().isAuto)
            assertEquals("Auto (Fastest)", hiddenOptions.first().label)
            assertTrue(hiddenOptions.none { it.adultOnly }, "Adult backup servers must be hidden when Hide adult is ON")
            val expectedNonAdultCount = VortexAnimeServerRegistry.visibleServers(hideAdult = true).size
            assertEquals(expectedNonAdultCount + 1, hiddenOptions.size)

            ContentFilterSettings.setHideAdultContent(false)
            val adultOptions = BulkDownloads.serverOptions(
                DownloadTitleRef(type = "series", metaId = "anilist:$adultId", title = "Sample Adult"),
            )
            assertTrue(adultOptions.first().isAuto)
            assertEquals(4, adultOptions.count { it.adultOnly }, "All 4 adult backup servers should appear for adult title")
            assertEquals(VortexAnimeServerRegistry.ALL.size + 1, adultOptions.size)

            val normalOptions = BulkDownloads.serverOptions(
                DownloadTitleRef(type = "series", metaId = "anilist:$normalId", title = "Sample Action"),
            )
            assertTrue(normalOptions.none { it.adultOnly }, "Adult backup servers must stay hidden for non-adult title")
            assertEquals(expectedNonAdultCount + 1, normalOptions.size)
        } finally {
            ContentFilterSettings.setHideAdultContent(previousHideAdult)
        }
    }

    @Test
    fun audioBucketsKeepMultiInBothAndNxshaOnlyInDub() {
        val id = 900_125
        VortexAnimeBackend.rememberAniListSummary(
            buildJsonObject {
                put("id", id)
                put("isAdult", false)
                putJsonArray("genres") { add("Action") }
            },
        )
        val options = BulkDownloads.serverOptions(
            DownloadTitleRef(type = "series", metaId = "anilist:$id", title = "Sample Action"),
        )
        val sub = BulkDownloads.filterDownloadServersByAudio(options, dubSelected = false)
        val dub = BulkDownloads.filterDownloadServersByAudio(options, dubSelected = true)

        assertTrue(sub.first().isAuto && dub.first().isAuto)
        assertTrue(sub.any { it.id == "vortexanime|vortex2|multi" })
        assertTrue(dub.any { it.id == "vortexanime|vortex2|multi" })
        assertFalse(sub.any { it.id == "vortexanime|nxsha|dub" }, "NXShA dub server must not appear in Sub tab")
        assertTrue(dub.any { it.id == "vortexanime|nxsha|dub" }, "NXShA dub server must appear in Dub tab")
        assertTrue(sub.none { it.audioBucket == "dub" })
        assertTrue(dub.none { it.audioBucket == "sub" })
    }

    @Test
    fun qualitySortingKeepsAutoPinnedAndPrioritizesMatchingServers() {
        val id = 900_126
        VortexAnimeBackend.rememberAniListSummary(
            buildJsonObject {
                put("id", id)
                put("isAdult", false)
                putJsonArray("genres") { add("Action") }
            },
        )
        val sub = BulkDownloads.filterDownloadServersByAudio(
            BulkDownloads.serverOptions(
                DownloadTitleRef(type = "series", metaId = "anilist:$id", title = "Sample Action"),
            ),
            dubSelected = false,
        )

        val sorted1080 = BulkDownloads.sortDownloadServersByQuality(sub, VideoQualityOption.Q1080)
        assertTrue(sorted1080.first().isAuto)
        assertTrue(sorted1080[1].maxQualityHeight >= 1080)

        val sorted480 = BulkDownloads.sortDownloadServersByQuality(sub, VideoQualityOption.Q480)
        assertTrue(sorted480.first().isAuto)
        val firstMulti = sorted480.indexOfFirst { !it.isAuto && it.supportsMultiQuality }
        val firstSingle1080 = sorted480.indexOfFirst { !it.isAuto && !it.supportsMultiQuality && it.maxQualityHeight > 480 }
        assertTrue(firstMulti in 1 until firstSingle1080, "Multi-quality HLS/DASH servers should come before fixed 1080p for 480p")
    }

    @Test
    fun fallbackCandidatesStrictlyPreserveRequestedAudioLane() {
        val id = 900_127
        VortexAnimeBackend.rememberAniListSummary(
            buildJsonObject {
                put("id", id)
                put("isAdult", false)
                putJsonArray("genres") { add("Action") }
            },
        )

        val dubFallbacks = BulkDownloads.fallbackDownloadCandidates(
            provider = "vortex2",
            anilistId = id,
            episode = 3,
            selectedAudio = "multi",
            preferredAudio = "dub",
        )
        assertTrue(dubFallbacks.isNotEmpty())
        assertTrue(dubFallbacks.none { it.contains("vortex2/$id/3/multi") })
        assertTrue(
            dubFallbacks.all { it.endsWith("/dub") || it.endsWith("/multi") },
            "Dub fallback must never switch to a Sub-only server: $dubFallbacks",
        )

        val subFallbacks = BulkDownloads.fallbackDownloadCandidates(
            provider = "anipm",
            anilistId = id,
            episode = 3,
            selectedAudio = "sub",
            preferredAudio = "sub",
        )
        assertTrue(subFallbacks.isNotEmpty())
        assertTrue(subFallbacks.none { it.contains("anipm/$id/3/sub") })
        assertTrue(
            subFallbacks.all { it.endsWith("/sub") || it.endsWith("/multi") },
            "Sub fallback must never switch to a Dub-only server: $subFallbacks",
        )
    }
}
