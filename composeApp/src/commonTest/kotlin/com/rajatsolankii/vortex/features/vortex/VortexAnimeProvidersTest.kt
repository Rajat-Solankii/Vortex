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

class VortexAnimeProvidersTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun parsesMiruroTitleIdAndPlayResponse() {
        val titlePayload = """{"data":[{"id":"abc123def456","episode_counts":{"sub":12,"dub":8}}]}"""
        assertEquals("abc123def456", VortexAnimeHttpProviders.parseMiruroTitleId(titlePayload))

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

        val media = VortexAnimeHttpProviders.parseMiruroPlay(
            play = playPayload,
            providerKey = "bee",
            audio = "sub",
            descriptorUrl = "vortexanime://bee/151807/1/sub",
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

        val payload = VortexAnimeHttpProviders.decodeZokoPayload(html)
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
        val hydrated = VortexAnimeHttpProviders.hydrateSvelteKit(raw)
        assertNotNull(hydrated)
        val results = hydrated["results"].toString()
        assertTrue(results.contains("frieren"))
        assertTrue(results.contains("Frieren"))
    }

    @Test
    fun optimizerExcludesLanguageLockedAndCoolingServers() {
        AnimeProviderOptimizer.resetForTest()
        val ranked = AnimeProviderOptimizer.rankForAutoRace(
            candidates = VortexAnimeServerRegistry.ALL,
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
            candidates = VortexAnimeServerRegistry.ALL,
            anilistId = 151807,
            episode = 99,
            preferDub = false,
            nowMs = 20_000L,
        )
        assertFalse(afterBreaker.any { it.provider == "anipm" })

        // Valid recovery clears breaker.
        AnimeProviderOptimizer.recordOutcome("anipm", 151807, 99, "sub", true, 500L, nowMs = 21_000L)
        assertFalse(AnimeProviderOptimizer.isCooling("anipm", 151807, 99, "sub", nowMs = 22_000L))
        assertNull(VortexAnimeServerRegistry.find("nonexistent", "sub"))
    }

    @Test
    fun splitsAnimeServersCleanlyIntoSubAndDubBuckets() {
        val all = VortexAnimeBackend.instantStreamsFor(151807, 1)
        assertTrue(VortexAnimeServerRegistry.hasAnimeStreams(all))
        val subs = VortexAnimeServerRegistry.filterByAudioBucket(all, dubSelected = false)
        val dubs = VortexAnimeServerRegistry.filterByAudioBucket(all, dubSelected = true)

        // Multi-language Vortex 1 appears in both buckets; sub-only / dub-only stay separated.
        assertTrue(subs.any { it.playableDirectUrl?.contains("/vortex2/") == true })
        assertTrue(dubs.any { it.playableDirectUrl?.contains("/vortex2/") == true })
        assertTrue(subs.any { it.playableDirectUrl == "vortexanime://anipm/151807/1/sub" })
        assertFalse(subs.any { it.playableDirectUrl == "vortexanime://anipm/151807/1/dub" })
        assertTrue(dubs.any { it.playableDirectUrl == "vortexanime://anipm/151807/1/dub" })
        assertFalse(dubs.any { it.playableDirectUrl == "vortexanime://anipm/151807/1/sub" })

        val anipmSub = subs.first { it.playableDirectUrl == "vortexanime://anipm/151807/1/sub" }
        assertEquals("Ani.pm", VortexAnimeServerRegistry.compactLabelFor(anipmSub))
        val beeDub = dubs.first { it.playableDirectUrl == "vortexanime://bee/151807/1/dub" }
        assertEquals("Bee · AniKoto", VortexAnimeServerRegistry.compactLabelFor(beeDub))

        // Quality sort puts adaptive HLS ahead of single-file MP4/fixed-1080p for data-saving 720p.
        val sorted720 = VortexAnimeServerRegistry.sortByQuality(
            subs,
            com.rajatsolankii.vortex.features.player.VideoQualityOption.Q720,
        )
        assertTrue(sorted720.indexOfFirst { it.playableDirectUrl?.contains("/anichan/") == true } <
            sorted720.indexOfFirst { it.playableDirectUrl?.contains("/zoko/") == true })
        assertTrue(sorted720.indexOfFirst { it.playableDirectUrl?.contains("/bee/") == true } <
            sorted720.indexOfFirst { it.playableDirectUrl?.contains("/animeheaven/") == true })
    }

    @Test
    fun filtersPenguPlayPromoButtonsAndSortsByQuality() {
        val addonId = com.rajatsolankii.vortex.features.addons.PenguPlaySource.ADDON_ID
        val promoExternal = com.rajatsolankii.vortex.features.streams.StreamItem(
            name = "Support PenguPlay",
            title = "Visit site",
            externalUrl = "https://pengu.uk/support",
            addonName = "PenguPlay",
            addonId = addonId,
        )
        val promoDiscord = com.rajatsolankii.vortex.features.streams.StreamItem(
            name = "PenguPlay",
            title = "Join our Discord server",
            url = "https://cdn.example/notice.mp4",
            addonName = "PenguPlay",
            addonId = addonId,
        )
        val placeholderMp4 = com.rajatsolankii.vortex.features.streams.StreamItem(
            name = "PenguPlay",
            title = "Stream",
            url = "https://pengu.uk/signin.mp4",
            addonName = "PenguPlay",
            addonId = addonId,
        )
        val s1080 = com.rajatsolankii.vortex.features.streams.StreamItem(
            name = "PenguPlay 1080p",
            title = "Server A · 1080p HLS",
            url = "https://stream.pengu.uk/media/1080/master.m3u8",
            addonName = "PenguPlay",
            addonId = addonId,
        )
        val s720 = com.rajatsolankii.vortex.features.streams.StreamItem(
            name = "PenguPlay 720p",
            title = "Server B · 720p HLS",
            url = "https://stream.pengu.uk/media/720/master.m3u8",
            addonName = "PenguPlay",
            addonId = addonId,
        )
        val s480 = com.rajatsolankii.vortex.features.streams.StreamItem(
            name = "PenguPlay 480p",
            title = "Server C · 480p MP4",
            url = "https://stream.pengu.uk/media/480/video.mp4",
            addonName = "PenguPlay",
            addonId = addonId,
        )
        val s4k = com.rajatsolankii.vortex.features.streams.StreamItem(
            name = "PenguPlay 4K",
            title = "Server 0 · 2160p UHD HDR",
            url = "https://stream.pengu.uk/media/2160/master.m3u8",
            addonName = "PenguPlay",
            addonId = addonId,
        )
        assertTrue(com.rajatsolankii.vortex.features.addons.PenguPlaySource.isPromoStream(addonId, promoExternal))
        assertTrue(com.rajatsolankii.vortex.features.addons.PenguPlaySource.isPromoStream(addonId, promoDiscord))
        assertTrue(com.rajatsolankii.vortex.features.addons.PenguPlaySource.isPromoStream(addonId, placeholderMp4))
        assertFalse(com.rajatsolankii.vortex.features.addons.PenguPlaySource.isPromoStream(addonId, s1080))
        assertEquals("4K", com.rajatsolankii.vortex.features.player.detectStreamQualityLabel(s4k))
        assertEquals("1080p", com.rajatsolankii.vortex.features.player.detectStreamQualityLabel(s1080))
        assertEquals("720p", com.rajatsolankii.vortex.features.player.detectStreamQualityLabel(s720))

        val sorted4k = com.rajatsolankii.vortex.features.player.sortStreamsByQuality(
            listOf(s1080, s480, s4k, s720),
            com.rajatsolankii.vortex.features.player.VideoQualityOption.Q2160,
        )
        assertEquals(listOf(s4k, s1080, s720, s480), sorted4k)

        val sorted720 = com.rajatsolankii.vortex.features.player.sortStreamsByQuality(
            listOf(s1080, s480, s720),
            com.rajatsolankii.vortex.features.player.VideoQualityOption.Q720,
        )
        assertEquals(listOf(s720, s480, s1080), sorted720)

        val sortedAuto = com.rajatsolankii.vortex.features.player.sortStreamsByQuality(
            listOf(s480, s1080, s720),
            com.rajatsolankii.vortex.features.player.VideoQualityOption.AUTO,
        )
        assertEquals(listOf(s1080, s720, s480), sortedAuto)
    }

    @Test
    fun parsesYenimePlayResponseSubtitlesAndSkipWindow() {
        val payload = json.parseToJsonElement(
            """
            {
              "sources": [
                {
                  "url": "https://proxy2.neonflix.st/h/abc/master.m3u8",
                  "type": "hls",
                  "audio": "sub",
                  "tracks": [
                    {"file": "https://proxy2.neonflix.st/proxy?url=ar.vtt", "label": "Arabic", "default": false},
                    {"file": "https://proxy2.neonflix.st/proxy?url=en.vtt", "label": "English", "default": true},
                    {"file": "https://proxy2.neonflix.st/proxy?url=es.vtt", "label": "Spanish (- Espanol)", "default": false}
                  ]
                },
                {
                  "url": "https://proxy2.neonflix.st/h/def/master.m3u8",
                  "type": "hls",
                  "audio": "dub",
                  "tracks": [
                    {"file": "https://proxy2.neonflix.st/proxy?url=dub-en.vtt", "label": "English", "default": true}
                  ]
                }
              ],
              "intro": {"start": 55, "end": 143},
              "outro": {"start": 0, "end": 0}
            }
            """.trimIndent(),
        ) as JsonObject

        val subMedia = VortexAnimeHttpProviders.parseYenimePlay(
            play = payload,
            audio = "sub",
            descriptorUrl = "vortexanime://yenime/113415/1/sub",
            displayName = "Yenime (Sub)",
        )
        assertNotNull(subMedia)
        assertEquals("https://proxy2.neonflix.st/h/abc/master.m3u8", subMedia.url)
        assertEquals("hls", subMedia.streamType)
        assertEquals("https://player.yenime.net/", subMedia.headers["Referer"])
        assertEquals("https://player.yenime.net", subMedia.headers["Origin"])
        assertEquals(listOf("en", "ar", "es"), subMedia.subtitles.map { it.language })

        val dubMedia = VortexAnimeHttpProviders.parseYenimePlay(
            play = payload,
            audio = "dub",
            descriptorUrl = "vortexanime://yenime/113415/1/dub",
            displayName = "Yenime (Dub)",
        )
        assertNotNull(dubMedia)
        assertEquals("https://proxy2.neonflix.st/h/def/master.m3u8", dubMedia.url)
        assertEquals(1, dubMedia.subtitles.size)

        // Sub-only payload must not silently return sub when dub is requested.
        val subOnly = json.parseToJsonElement(
            """{"sources":[{"url":"https://proxy2.neonflix.st/h/only/master.m3u8","type":"hls","audio":"sub","tracks":[]}]}""",
        ) as JsonObject
        assertNull(VortexAnimeHttpProviders.parseYenimePlay(subOnly, "dub", "vortexanime://yenime/1/1/dub", "Yenime (Dub)"))

        val skip = VortexAnimeHttpProviders.parseYenimeSkipWindow(payload)
        assertNotNull(skip)
        assertEquals(55.0, skip.introStart)
        assertEquals(143.0, skip.introEnd)
        assertNull(skip.outroStart)
        assertNull(skip.outroEnd)
        assertNull(VortexAnimeHttpProviders.parseYenimeSkipWindow(subOnly))

        // Registry wiring & audio bucketing.
        val all = VortexAnimeBackend.instantStreamsFor(113415, 1)
        val subs = VortexAnimeServerRegistry.filterByAudioBucket(all, dubSelected = false)
        val dubs = VortexAnimeServerRegistry.filterByAudioBucket(all, dubSelected = true)
        val yenimeSub = subs.firstOrNull { it.playableDirectUrl == "vortexanime://yenime/113415/1/sub" }
        val yenimeDub = dubs.firstOrNull { it.playableDirectUrl == "vortexanime://yenime/113415/1/dub" }
        assertNotNull(yenimeSub)
        assertNotNull(yenimeDub)
        assertEquals("Yenime", VortexAnimeServerRegistry.compactLabelFor(yenimeSub))
        assertFalse(subs.any { it.playableDirectUrl == "vortexanime://yenime/113415/1/dub" })
        assertFalse(dubs.any { it.playableDirectUrl == "vortexanime://yenime/113415/1/sub" })
        val def = VortexAnimeServerRegistry.find("yenime", "sub")
        assertNotNull(def)
        assertEquals(AnimeServerDef.Tier.FAST, def.tier)
        assertFalse(def.supportsMultiQuality)
    }

    @Test
    fun parsesHentaiPlayCardsMatchesSpacedRomajiAndExtractsDirectMp4() {
        val searchHtml = """
            <div class="thumb">
              <a class="clip-link" data-id="1" title="Kuro Gal a la Carte Episode 1 English" href="https://hentaiplay.net/kuro-gal-a-la-carte-episode-1/"></a>
            </div>
            <div class="thumb">
              <a class="clip-link" data-id="2" title="Permalink to Kuro Gal ni Nattakara Shinyuu to Shite Mita Episode 1 Preview" href="https://hentaiplay.net/kuro-gal-ni-nattakara-shinyuu-to-shite-mita-episode-1-preview/"></a>
            </div>
            <div class="thumb">
              <a class="clip-link" data-id="3" title="Permalink to Kuro Gal ni Nattakara Shinyuu to Shite Mita Episode 1 English" href="https://hentaiplay.net/kuro-gal-ni-nattakara-shinyuu-to-shite-mita-episode-1/"></a>
            </div>
            <div class="thumb">
              <a class="clip-link" data-id="4" title="Permalink to Kuro Gal ni Nattakara Shinyuu to Shite Mita Episode 2 English" href="https://hentaiplay.net/kuro-gal-ni-nattakara-shinyuu-to-shite-mita-episode-2/"></a>
            </div>
            <a class="clip-link" title="Advanced search" href="https://hentaiplay.net/advanced-search-form/"></a>
        """.trimIndent()

        val titles = listOf(
            "Fucked by My Best Friend",
            "Kuro Gal ni Natta kara Shinyuu to Shitemita.",
        )
        val queries = VortexAnimeHttpProviders.buildHentaiPlaySearchQueries(titles, 1)
        assertEquals("kuro gal ni natta", queries.first())

        val cards = VortexAnimeHttpProviders.parseHentaiPlaySearchCards(searchHtml)
        assertEquals(3, cards.size)
        assertFalse(cards.any { it.url.contains("preview") })
        assertFalse(cards.any { it.url.contains("advanced-search") })

        assertEquals(
            "https://hentaiplay.net/kuro-gal-ni-nattakara-shinyuu-to-shite-mita-episode-1/",
            VortexAnimeHttpProviders.pickBestHentaiPlayEpisodeUrl(cards, titles, 1),
        )
        assertEquals(
            "https://hentaiplay.net/kuro-gal-ni-nattakara-shinyuu-to-shite-mita-episode-2/",
            VortexAnimeHttpProviders.pickBestHentaiPlayEpisodeUrl(cards, titles, 2),
        )
        // Must not fall back to a different show when the requested episode isn't present.
        assertNull(VortexAnimeHttpProviders.pickBestHentaiPlayEpisodeUrl(cards, titles, 8))

        val epHtml = """
            <video><source src="https://hentaiplanet.info/Kuro-Gal-ni-Nattakara-Shinyuu-to-Shite-Mita-Episode-1-English-Subbed-HD.mp4" type="video/mp4" /></video>
            <iframe src="https://nostreamtape.com/e/0ZROQ9x2DeTbd0Q/"></iframe>
        """.trimIndent()
        assertEquals(
            "https://hentaiplanet.info/Kuro-Gal-ni-Nattakara-Shinyuu-to-Shite-Mita-Episode-1-English-Subbed-HD.mp4",
            VortexAnimeHttpProviders.extractHentaiPlayMediaUrl(epHtml),
        )
    }

    @Test
    fun autoRacePoolAndAdultVisibilityPreventStarvingProviders() {
        val hidden = VortexAnimeServerRegistry.visibleServers(hideAdult = true)
        val shown = VortexAnimeServerRegistry.visibleServers(hideAdult = false)
        val shownPreferred = VortexAnimeServerRegistry.visibleServers(hideAdult = false, preferAdultFirst = true)
        assertFalse(hidden.any { it.provider == "hentaiplay" })
        assertTrue(shown.any { it.provider == "hentaiplay" })
        assertEquals("hentaiplay", shownPreferred.first().provider)
        assertFalse(VortexAnimeServerRegistry.visibleServers(hideAdult = true, preferAdultFirst = true).any { it.provider == "hentaiplay" })
        val backupDef = shownPreferred.first()
        assertEquals("Backup Server 1 (Sub)", backupDef.displayName)
        assertEquals("Backup Server 1 · Direct HD MP4", backupDef.description)
        assertEquals(
            "Backup Server 1",
            VortexAnimeServerRegistry.compactLabelFor(
                com.rajatsolankii.vortex.features.streams.StreamItem(
                    name = backupDef.displayName,
                    title = backupDef.displayName,
                    description = backupDef.description,
                    url = backupDef.descriptorUrl(129801, 1),
                    addonName = backupDef.displayName,
                    addonId = VortexBuiltinAddon.ADDON_ID,
                ),
            ),
        )
        assertFalse(hidden.any { it.provider in VortexAnimeServerRegistry.ADULT_ONLY_PROVIDERS })
        assertTrue(shown.any { it.provider == "hentaigasm" && it.displayName == "Backup Server 2 (Sub)" })
        assertTrue(shown.any { it.provider == "watchhentai" && it.displayName == "Backup Server 3 (Sub)" })
        assertTrue(shown.any { it.provider == "hstream" && it.displayName == "Backup Server 4 (Sub)" })
        assertEquals("Backup Server 2", VortexAnimeServerRegistry.compactLabelFor(
            com.rajatsolankii.vortex.features.streams.StreamItem(
                name = "Backup Server 2 (Sub)",
                title = "Backup Server 2 (Sub)",
                url = "vortexanime://hentaigasm/126242/1/sub",
                addonName = "Backup Server 2 (Sub)",
                addonId = VortexBuiltinAddon.ADDON_ID,
            ),
        ))
        assertEquals("Backup Server 3", VortexAnimeServerRegistry.compactLabelFor(
            com.rajatsolankii.vortex.features.streams.StreamItem(
                name = "Backup Server 3 (Sub)",
                title = "Backup Server 3 (Sub)",
                url = "vortexanime://watchhentai/126242/1/sub",
                addonName = "Backup Server 3 (Sub)",
                addonId = VortexBuiltinAddon.ADDON_ID,
            ),
        ))

        // Adult anime NOT in Hentai category: hentaiplay is included, vortex2 remains first.
        val rankedNonHentai = AnimeProviderOptimizer.rankForAutoRace(
            candidates = shown,
            anilistId = 129801,
            episode = 1,
            preferDub = false,
            hideAdult = false,
            preferHentaiPlay = false,
            nowMs = 10_000L,
        ).map { it.descriptorUrl(129801, 1) }
        assertTrue(rankedNonHentai.first().contains("/vortex2/"))

        // Adult anime IN Hentai category with Hide adult content OFF: adult backup servers lead (HStream is FAST tier).
        val rankedHentai = AnimeProviderOptimizer.rankForAutoRace(
            candidates = shownPreferred,
            anilistId = 129801,
            episode = 1,
            preferDub = false,
            hideAdult = false,
            preferHentaiPlay = true,
            nowMs = 10_000L,
        ).map { it.descriptorUrl(129801, 1) }
        assertTrue(
            VortexAnimeBackend.parseStreamUrl(rankedHentai.first())?.provider in VortexAnimeServerRegistry.ADULT_ONLY_PROVIDERS,
        )

        // Dub selection does not force sub-only adult backup servers ahead of vortex2/dub servers.
        val rankedHentaiDub = AnimeProviderOptimizer.rankForAutoRace(
            candidates = shownPreferred,
            anilistId = 129801,
            episode = 1,
            preferDub = true,
            hideAdult = false,
            preferHentaiPlay = true,
            nowMs = 10_000L,
        ).map { it.descriptorUrl(129801, 1) }
        assertTrue(rankedHentaiDub.first().contains("/vortex2/"))

        val (primary, deferredMiruro) = VortexAnimeBackend.selectAutoRacePool(rankedHentai)
        // Only 1 Miruro entry enters Wave 1, leaving room for every distinct provider including backup servers & kaa.
        assertTrue(
            VortexAnimeBackend.parseStreamUrl(primary.first())?.provider in VortexAnimeServerRegistry.ADULT_ONLY_PROVIDERS,
        )
        assertEquals(1, primary.count { VortexAnimeBackend.parseStreamUrl(it)?.provider in VortexAnimeServerRegistry.MIRURO_PROVIDERS })
        assertTrue(deferredMiruro.isNotEmpty())
        assertTrue(primary.any { it.contains("/kaa/") })
        assertTrue(primary.any { it.contains("/anizone/") })
        assertTrue(primary.any { it.contains("/animegg/") })
        assertTrue(primary.any { it.contains("/hentaiplay/") })
        assertTrue(primary.any { it.contains("/hstream/") })
    }

    @Test
    fun parsesHStreamSitemapCookiesPlayerAndScoresSeasonMismatch() {
        val xml = """
            <urlset>
              <url><loc>https://hstream.moe/hentai/overflow</loc></url>
              <url><loc>https://hstream.moe/hentai/overflow-1</loc></url>
              <url><loc>https://hstream.moe/hentai/overflow-2</loc></url>
              <url><loc>https://hstream.moe/hentai/imouto-paradise-s2</loc></url>
            </urlset>
        """.trimIndent()
        val cat = VortexAnimeHttpProviders.parseHStreamCatalogue(xml)
        assertEquals(listOf(1, 2), cat["overflow"])
        assertTrue(VortexAnimeHttpProviders.scoreHStreamSeries(listOf("Overflow"), "overflow") >= 0.85)
        // Standalone number mismatch blocks Season 1 from matching Season 2.
        assertEquals(0.0, VortexAnimeHttpProviders.scoreHStreamSeries(listOf("Imouto Paradise!"), "imouto-paradise-s2"))
        assertTrue(VortexAnimeHttpProviders.scoreHStreamSeries(listOf("Imouto Paradise! 2"), "imouto-paradise-s2") >= 0.85)

        val rawSetCookie = "XSRF-TOKEN=abc%3D; expires=Fri, 25-Dec-2026 16:40:00 GMT; path=/,hstream_session=xyz%3D; expires=Fri, 25-Dec-2026 16:40:00 GMT; HttpOnly; path=/"
        assertEquals(
            "XSRF-TOKEN=abc%3D; hstream_session=xyz%3D",
            VortexAnimeHttpProviders.parseHStreamCookieHeader(rawSetCookie),
        )
        val html = """<input type="hidden" id="e_id" value="79"><div data-csrf="tok123"></div>"""
        assertEquals("79", VortexAnimeHttpProviders.parseHStreamEpisodeId(html))
        assertEquals("tok123", VortexAnimeHttpProviders.parseHStreamCsrfToken(html))
        val player = VortexAnimeHttpProviders.parseHStreamPlayer(
            """{"stream_url":"2021/Overflow/E01","stream_domains":["https://chibi-str.imoto-h.xyz","https://koneko-str.musume-h.xyz"]}""",
        )
        assertEquals("2021/Overflow/E01", player?.streamPath)
        assertEquals(listOf("https://chibi-str.imoto-h.xyz", "https://koneko-str.musume-h.xyz"), player?.mirrors)
    }

    @Test
    fun interleavesAdjacentMiruroBackends() {
        val bee = AnimeServerDef("bee", "sub", "Bee", "d")
        val sun = AnimeServerDef("sun", "sub", "Sun", "d")
        val kaa = AnimeServerDef("kaa", "sub", "KAA", "d")
        val interleaved = AnimeProviderOptimizer.interleaveByBackendFamily(listOf(bee, sun, kaa))
        assertEquals(listOf("bee", "kaa", "sun"), interleaved.map { it.provider })
    }

    @Test
    fun parsesSimpleYetSexyAcrossAllThreeBackupServers() {
        val titles = listOf("Simple yet Sexy", "Jimihen!!: Jimiko wo Kaechau Jun Isei Kouyuu")
        val queries = VortexAnimeHttpProviders.buildHentaiPlaySearchQueries(titles, 1)
        assertTrue(queries.contains("jimihen"), "Expected leading romaji token fallback in $queries")

        val hpHtml = """
            <a class="clip-link" data-id="18498" title="Jimihen!! Jimiko o Kae Chau Jun Isei Kouyuu Episode 1 English" href="https://hentaiplay.net/jimihen-jimiko-o-kae-chau-jun-isei-kouyuu-episode-1/"></a>
            <a class="clip-link" data-id="18399" title="Jimihen!! Jimiko o Kae Chau Jun Isei Kouyuu Episode 1 Preview" href="https://hentaiplay.net/jimihen-jimiko-o-kae-chau-jun-isei-kouyuu-episode-1-preview/"></a>
        """.trimIndent()
        val hpCards = VortexAnimeHttpProviders.parseHentaiPlaySearchCards(hpHtml)
        assertEquals(
            "https://hentaiplay.net/jimihen-jimiko-o-kae-chau-jun-isei-kouyuu-episode-1/",
            VortexAnimeHttpProviders.pickBestHentaiPlayEpisodeUrl(hpCards, titles, 1),
        )

        val hgHtml = """
            <a class="clip-link" data-id="4676" title="Jimihen!! Jimko Wo Kaechau Jun Isei Kouyouu!! Uncensored 1 Subbed" href="https://hentaigasm.com/jimihen-jimko-wo-kaechau-jun-isei-kouyouu-uncensored-1-subbed/"></a>
            <a class="clip-link" data-id="9999" title="Overflow Uncensored Season 1 Subbed" href="https://hentaigasm.com/overflow-uncensored-season-1-subbed/"></a>
            <a class="clip-link" data-id="9998" title="Overflow Uncensored Sex Scenes Season 1 Subbed" href="https://hentaigasm.com/overflow-uncensored-sex-scenes-season-1-subbed/"></a>
        """.trimIndent()
        val hgCards = VortexAnimeHttpProviders.parseHentaiGasmSearchCards(hgHtml)
        assertEquals(1, hgCards.size)
        val hgMap = VortexAnimeHttpProviders.collectHentaiGasmEpisodeUrls(hgCards, titles)
        assertEquals(
            "https://hentaigasm.com/jimihen-jimko-wo-kaechau-jun-isei-kouyouu-uncensored-1-subbed/",
            hgMap[1],
        )
        val hgEpHtml = """jwplayer("player_01").setup({ file: "https://hgasm3.com/Jimihen!! Jimko Wo Kaechau Jun Isei Kouyouu!! Uncensored 1 Subbed.mp4", width: "620" });"""
        assertEquals(
            "https://hgasm3.com/Jimihen!!%20Jimko%20Wo%20Kaechau%20Jun%20Isei%20Kouyouu!!%20Uncensored%201%20Subbed.mp4",
            VortexAnimeHttpProviders.extractHentaiGasmMediaUrl(hgEpHtml),
        )

        val whSearchHtml = """
            <a href="https://watchhentai.net/series/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu-id-01/"><div class="see play1"></div></a>
            <a href="https://watchhentai.net/series/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu-id-01/" title="Jimihen!!: Jimiko wo Kaechau Jun Isei Kouyuu!!">Jimihen</a>
        """.trimIndent()
        val whSeries = VortexAnimeHttpProviders.parseWatchHentaiSeriesCards(whSearchHtml)
        assertEquals(1, whSeries.size)
        assertEquals("https://watchhentai.net/series/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu-id-01/", whSeries.first().first)
        val whSeriesHtml = """
            <a href="https://watchhentai.net/videos/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu-episode-1-id-01/">Ep 1</a>
            <a href="https://watchhentai.net/videos/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu-episode-2-id-01/">Ep 2</a>
        """.trimIndent()
        val whEps = VortexAnimeHttpProviders.parseWatchHentaiEpisodeUrls(whSeriesHtml)
        assertEquals("https://watchhentai.net/videos/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu-episode-1-id-01/", whEps[1])
        val whEpHtml = """<iframe data-primary-player-url="https://watchhentai.net/player/6788/1/mp4/" data-alternate-player-url="https://watchhentai.net/player-alt/6788/1/mp4/"></iframe>"""
        assertEquals(
            listOf("https://watchhentai.net/player/6788/1/mp4/", "https://watchhentai.net/player-alt/6788/1/mp4/"),
            VortexAnimeHttpProviders.extractWatchHentaiPlayerUrls(whEpHtml),
        )
        val whPlayerHtml = """<script>var src = "https://userfiles.net/files/J/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu-1.mp4";</script>"""
        assertEquals(
            "https://userfiles.net/files/J/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu/jimihen-jimiko-wo-kaechau-jun-isei-kouyuu-1.mp4",
            VortexAnimeHttpProviders.extractWatchHentaiMediaUrl(whPlayerHtml),
        )
    }

    @Test
    fun dubServersAlwaysPrecedeSubServersWhenInterleaving() {
        val candidates = listOf(
            AnimeServerDef("bee", "dub", "Bee Dub", "d"),
            AnimeServerDef("sun", "dub", "Sun Dub", "d"),
            AnimeServerDef("kiwi", "dub", "Kiwi Dub", "d"),
            AnimeServerDef("anizone", "sub", "AniZone Sub", "d"),
            AnimeServerDef("nxsha", "dub", "NXShA Dub", "d"),
        )
        val ranked = AnimeProviderOptimizer.rankForAutoRace(
            candidates = candidates,
            anilistId = 151807,
            episode = 3,
            preferDub = true,
            hideAdult = true,
            preferHentaiPlay = false,
            nowMs = 10_000L,
        )
        val lastDubIdx = ranked.indexOfLast { it.audio == "dub" }
        val firstSubIdx = ranked.indexOfFirst { it.audio == "sub" }
        assertTrue(lastDubIdx < firstSubIdx, "Expected all dub servers before sub, got: ${ranked.map { "${it.provider}/${it.audio}" }}")
    }
}
