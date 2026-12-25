package com.rajatsolankii.vortex.features.vortex

import com.rajatsolankii.vortex.features.addons.AddonManifestParser
import com.rajatsolankii.vortex.features.addons.buildAddonResourceUrl
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VortexAnimeBackendTest {

    @Test
    fun manifestIncludesAnilistPrefixAndAnimeSearch() = runTest {
        val manifest = AddonManifestParser.parse(
            manifestUrl = VortexBuiltinAddon.MANIFEST_URL,
            payload = VortexBuiltinAddon.respond(VortexBuiltinAddon.MANIFEST_URL),
        )
        assertTrue(manifest.idPrefixes.contains("anilist:"))
        assertTrue(manifest.catalogs.any { it.type == "series" && it.id == "vortex.anime" })
        assertTrue(manifest.catalogs.any { it.type == "anime" && it.id == "vortex.search" && it.extra.any { e -> e.name == "search" } })
        val streamUrl = buildAddonResourceUrl(
            manifestUrl = VortexBuiltinAddon.MANIFEST_URL,
            resource = "stream",
            type = "series",
            id = "anilist:151807:1:3",
        )
        assertTrue(VortexBuiltinAddon.handles(streamUrl))
    }

    @Test
    fun anilistTargetsAndStreamDescriptorsParseCleanly() {
        assertEquals(151807, VortexAnimeBackend.parseAnilistId("anilist:151807"))
        assertEquals(151807, VortexAnimeBackend.parseAnilistId("anilist:151807:1:12"))
        assertNull(VortexAnimeBackend.parseAnilistId("tmdb:1368337"))

        val target = VortexAnimeBackend.parseAnilistTarget(
            videoId = "anilist:151807:1:7",
            parentMetaId = "anilist:151807",
            episode = null,
        )
        assertEquals(VortexAnimeBackend.AnimeTarget(151807, 7), target)

        val autoUrl = VortexAnimeBackend.autoStreamUrl(151807, 7)
        assertTrue(VortexMediaExtractor.isResolvableUrl(autoUrl))
        assertFalse(VortexServers.isEmbedUrl(autoUrl))

        val spec = VortexAnimeBackend.parseStreamUrl("vortexanime://anipm/151807/7/dub")
        assertEquals(VortexAnimeBackend.AnimeStreamSpec("anipm", 151807, 7, "dub"), spec)
        assertEquals("Vortex Anime Server 2", VortexAnimeBackend.displayNameForStreamUrl("vortexanime://anipm/151807/7/sub"))
        assertEquals("Vortex Anime Server 3", VortexAnimeBackend.displayNameForStreamUrl("vortexanime://anipm/151807/7/dub"))
        assertEquals("Vortex Anime Server 4", VortexAnimeBackend.displayNameForStreamUrl("vortexanime://anichan/151807/7/sub"))
        assertEquals("Vortex Anime Server 5", VortexAnimeBackend.displayNameForStreamUrl("vortexanime://anichan/151807/7/dub"))
        assertEquals("Vortex Anime Server 6", VortexAnimeBackend.displayNameForStreamUrl("vortexanime://animeheaven/151807/7/sub"))

        val instant = VortexAnimeBackend.instantStreamsFor(151807, 3)
        assertEquals(
            listOf(
                "Vortex Anime Server 1 · Multi-Language",
                "Vortex Anime Server 2",
                "Vortex Anime Server 3",
                "Vortex Anime Server 4",
                "Vortex Anime Server 5",
                "Vortex Anime Server 6",
            ),
            instant.take(6).map { it.name },
        )
        assertTrue(instant.any { it.name == "Miruro · Bee (Sub)" })
        assertTrue(instant.any { it.name == "Miruro · Kiwi (Sub)" })
        assertTrue(instant.any { it.name == "KickAssAnime (Sub)" })
        assertTrue(instant.any { it.name == "AnimeOnsen (Sub)" })
        assertTrue(instant.any { it.name == "AnimeKai (Sub)" })
        assertTrue(instant.any { it.name == "Zoko (Sub)" })
        assertTrue(instant.any { it.name == "AnimeAV1 (Español · Sub)" })
        assertTrue(instant.any { it.name == "AnimeDekho (Hindi)" })
    }

    @Test
    fun catalogDeduplicatesSequelSeasonsAndOrdersMultiSeasonChain() {
        val season1 = buildJsonObject {
            put("id", 101)
            put("format", "TV")
            putJsonObject("startDate") { put("year", 2020) }
            putJsonObject("relations") {
                put(
                    "edges",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("relationType", "SEQUEL")
                                putJsonObject("node") {
                                    put("id", 102)
                                    put("format", "TV")
                                }
                            },
                        )
                    },
                )
            }
        }
        val season2 = buildJsonObject {
            put("id", 102)
            put("format", "TV")
            putJsonObject("startDate") { put("year", 2022) }
            putJsonObject("relations") {
                put(
                    "edges",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("relationType", "PREQUEL")
                                putJsonObject("node") {
                                    put("id", 101)
                                    put("format", "TV")
                                }
                            },
                        )
                    },
                )
            }
        }
        val standalone = buildJsonObject {
            put("id", 201)
            put("format", "TV")
            putJsonObject("startDate") { put("year", 2023) }
        }

        val deduped = VortexAnimeBackend.deduplicateAnimeCatalogEntries(listOf(season2, season1, standalone))
        assertEquals(listOf(101, 201), deduped.map { it["id"].toString().toInt() })

        val orderedChain = VortexAnimeBackend.orderSeasonChainMedia(
            anchorId = 102,
            mediaMap = mapOf(102 to season2, 101 to season1),
        )
        assertEquals(listOf(101, 102), orderedChain.map { it["id"].toString().toInt() })
    }

    @Test
    fun animeHeavenParsersExtractResultsEpisodesAndRealVideoSources() {
        val searchHtml = """
            <div class="similarimg">
              <a href="anime.php?abc123"><img src="poster.jpg" alt="Solo Leveling"></a>
              <div class="similarname"><a href="anime.php?abc123">Solo Leveling</a></div>
            </div>
        """.trimIndent()
        val parsedSearch = VortexAnimeBackend.parseAnimeHeavenSearch(searchHtml)
        assertEquals(listOf(VortexAnimeBackend.AnimeHeavenSearchResult("anime.php?abc123", "Solo Leveling")), parsedSearch)

        val animeHtml = """
            <a onclick='gatea("deadbeef01")'><div class="watch2">1</div></a>
            <a onclick='gatea("deadbeef02")'><div class="watch2">2</div></a>
        """.trimIndent()
        val episodes = VortexAnimeBackend.parseAnimeHeavenEpisodes(animeHtml)
        assertEquals(
            listOf(
                VortexAnimeBackend.AnimeHeavenEpisode(1, "deadbeef01"),
                VortexAnimeBackend.AnimeHeavenEpisode(2, "deadbeef02"),
            ),
            episodes,
        )

        val gateHtml = """
            <!-- <video><source src="https://ax.animeheaven.me/decoy.mp4?2c523c8c" type="video/mp4"></video> -->
            <video>
              <source src="https://ax.animeheaven.me/ep2.mp4?deadbeef02&token=xyz" type="video/mp4">
              <source src="https://ct.animeheaven.me/ep2.mp4?deadbeef02&error" type="video/mp4">
            </video>
        """.trimIndent()
        val urls = VortexAnimeBackend.parseAnimeHeavenVideoUrls(gateHtml, "deadbeef02")
        assertEquals(
            listOf(
                "https://ax.animeheaven.me/ep2.mp4?deadbeef02&token=xyz",
                "https://ct.animeheaven.me/ep2.mp4?deadbeef02&error",
            ),
            urls,
        )
    }

    @Test
    fun prioritizesPrimaryGenreAndDeclaresAllAnimeGenres() = runTest {
        val manifest = AddonManifestParser.parse(
            manifestUrl = VortexBuiltinAddon.MANIFEST_URL,
            payload = VortexBuiltinAddon.respond(VortexBuiltinAddon.MANIFEST_URL),
        )
        val popularAnime = manifest.catalogs.first { it.type == "anime" && it.id == "vortex.anime_popular" }
        val genreOptions = popularAnime.extra.first { it.name == "genre" }.options
        assertTrue("Action" in genreOptions)
        assertTrue("Romance" in genreOptions)
        assertTrue("Slice of Life" in genreOptions)
        assertTrue("Sci-Fi" in genreOptions)
        assertEquals("Slice of Life", "Slice%20of%20Life".percentDecode())

        fun item(id: Int, genres: List<String>) = buildJsonObject {
            put("id", id)
            put("genres", buildJsonArray { genres.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }

        val actionFirst = item(1, listOf("Action", "Drama", "Romance"))
        val secondaryRomance = item(2, listOf("Comedy", "Romance"))
        val primaryRomance = item(3, listOf("Romance", "Drama"))

        val sorted = VortexAnimeBackend.prioritizePrimaryGenre(
            listOf(actionFirst, secondaryRomance, primaryRomance),
            "Romance",
        )
        assertEquals(listOf(3, 2, 1), sorted.map { it["id"].toString().toInt() })
    }
}
