package com.rajatsolankii.vortex.features.vortex

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnilumosProvidersTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun parsesMiruroTitleIdAndPlayResponse() {
        val titlePayload = """{"data":[{"id":"abc123def456","episode_counts":{"sub":12,"dub":8}}]}"""
        assertEquals("abc123def456", AnilumosHttpProviders.parseMiruroTitleId(titlePayload))

        val playPayload = json.parseToJsonElement(
            """
            {
              "tracks": [
                {
                  "track": "ssub",
                  "providers": [
                    {
                      "provider": "bee",
                      "servers": [
                        {
                          "server": "default",
                          "headers": {"Referer": "https://cdn.example.com/", "Origin": "https://cdn.example.com"},
                          "streams": [{"url": "https://video.example.com/master.m3u8", "format": "hls"}]
                        }
                      ],
                      "subtitles": [
                        {"file": "https://subs.example.com/en.vtt", "label": "English", "language": "en", "format": "vtt"}
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent(),
        ) as JsonObject

        val media = AnilumosHttpProviders.parseMiruroPlay(
            play = playPayload,
            providerKey = "bee",
            audio = "sub",
            descriptorUrl = "anilumos://bee/151807/1/sub",
            displayName = "Miruro · Bee (Sub)",
        )
        assertNotNull(media)
        assertEquals("https://video.example.com/master.m3u8", media.url)
        assertEquals("hls", media.streamType)
        assertEquals("https://cdn.example.com/", media.headers["Referer"])
        assertEquals(1, media.subtitles.size)
        assertEquals("en", media.subtitles.first().language)
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun decodesZokoXorBase64Payload() {
        val rawJson = """{"src":"https://hls.example.com/ep1/master.m3u8","subtitles":[{"src":"https://subs.example.com/en.vtt","label":"English","default":true}]}"""
        val key = "otaku-embed-v1".encodeToByteArray()
        val rawBytes = rawJson.encodeToByteArray()
        val xored = ByteArray(rawBytes.size) { i -> (rawBytes[i].toInt() xor key[i % key.size].toInt()).toByte() }
        val encoded = Base64.encode(xored)
        val html = """<script>window.__P = "$encoded";</script>"""

        val payload = AnilumosHttpProviders.decodeZokoPayload(html)
        assertNotNull(payload)
        assertEquals("https://hls.example.com/ep1/master.m3u8", payload["src"]?.toString()?.trim('"'))
    }

    @Test
    fun hydratesSvelteKitFlattenedData() {
        val raw = json.parseToJsonElement(
            """
            {
              "nodes": [
                {"type": "data", "data": [{"results": 1}, [2], {"slug": 3, "title": 4}, "frieren", "Frieren"]}
              ]
            }
            """.trimIndent(),
        ) as JsonObject
        val hydrated = AnilumosHttpProviders.hydrateSvelteKit(raw)
        assertNotNull(hydrated)
        val results = hydrated["results"].toString()
        assertTrue(results.contains("frieren"))
        assertTrue(results.contains("Frieren"))
    }

    @Test
    fun optimizerExcludesLanguageLockedAndCoolingServers() {
        AnimeProviderOptimizer.resetForTest()
        val ranked = AnimeProviderOptimizer.rankForAutoRace(
            candidates = AnilumosServerRegistry.ALL,
            anilistId = 151807,
            episode = 1,
            preferDub = false,
            nowMs = 10_000L,
        )
        assertEquals("vortex2", ranked.first().provider)
        assertFalse(ranked.any { it.provider == "animeav1" })
        assertFalse(ranked.any { it.provider == "animedekho" })

        // Trigger provider-wide breaker after 3 failures.
        repeat(3) {
            AnimeProviderOptimizer.recordOutcome(
                provider = "anipm",
                anilistId = 151807,
                episode = it + 1,
                audio = "sub",
                succeeded = false,
                durationMs = 2_000L,
                nowMs = 10_000L,
            )
        }
        assertTrue(AnimeProviderOptimizer.isCooling("anipm", 151807, 99, "sub", nowMs = 20_000L))
        val afterBreaker = AnimeProviderOptimizer.rankForAutoRace(
            candidates = AnilumosServerRegistry.ALL,
            anilistId = 151807,
            episode = 99,
            preferDub = false,
            nowMs = 20_000L,
        )
        assertFalse(afterBreaker.any { it.provider == "anipm" })

        // Valid recovery clears breaker.
        AnimeProviderOptimizer.recordOutcome("anipm", 151807, 99, "sub", true, 500L, nowMs = 21_000L)
        assertFalse(AnimeProviderOptimizer.isCooling("anipm", 151807, 99, "sub", nowMs = 22_000L))
        assertNull(AnilumosServerRegistry.find("nonexistent", "sub"))
    }

    @Test
    fun splitsAnimeServersCleanlyIntoSubAndDubBuckets() {
        val all = AnilumosAnimeBackend.instantStreamsFor(151807, 1)
        assertTrue(AnilumosServerRegistry.hasAnimeStreams(all))
        val subs = AnilumosServerRegistry.filterByAudioBucket(all, dubSelected = false)
        val dubs = AnilumosServerRegistry.filterByAudioBucket(all, dubSelected = true)

        // Multi-language Vortex 1 appears in both buckets; sub-only / dub-only stay separated.
        assertTrue(subs.any { it.playableDirectUrl?.contains("/vortex2/") == true })
        assertTrue(dubs.any { it.playableDirectUrl?.contains("/vortex2/") == true })
        assertTrue(subs.any { it.playableDirectUrl == "anilumos://anipm/151807/1/sub" })
        assertFalse(subs.any { it.playableDirectUrl == "anilumos://anipm/151807/1/dub" })
        assertTrue(dubs.any { it.playableDirectUrl == "anilumos://anipm/151807/1/dub" })
        assertFalse(dubs.any { it.playableDirectUrl == "anilumos://anipm/151807/1/sub" })

        val anipmSub = subs.first { it.playableDirectUrl == "anilumos://anipm/151807/1/sub" }
        assertEquals("Ani.pm", AnilumosServerRegistry.compactLabelFor(anipmSub))
        val beeDub = dubs.first { it.playableDirectUrl == "anilumos://bee/151807/1/dub" }
        assertEquals("Bee · AniKoto", AnilumosServerRegistry.compactLabelFor(beeDub))

        // Quality sort puts adaptive HLS ahead of single-file MP4/fixed-1080p for data-saving 720p.
        val sorted720 = AnilumosServerRegistry.sortByQuality(
            subs,
            com.rajatsolankii.vortex.features.player.VideoQualityOption.Q720,
        )
        assertTrue(sorted720.indexOfFirst { it.playableDirectUrl?.contains("/anichan/") == true } <
            sorted720.indexOfFirst { it.playableDirectUrl?.contains("/zoko/") == true })
        assertTrue(sorted720.indexOfFirst { it.playableDirectUrl?.contains("/bee/") == true } <
            sorted720.indexOfFirst { it.playableDirectUrl?.contains("/animeheaven/") == true })
    }
}
