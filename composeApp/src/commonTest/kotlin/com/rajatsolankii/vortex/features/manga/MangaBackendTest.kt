package com.rajatsolankii.vortex.features.manga

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MangaBackendTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun decodesAniListMangaPageAndFiltersAdult() {
        val raw = """
            {
              "pageInfo": { "hasNextPage": true },
              "media": [
                {
                  "id": 105778,
                  "countryOfOrigin": "JP",
                  "status": "RELEASING",
                  "chapters": 180,
                  "averageScore": 87,
                  "genres": ["Action", "Horror"],
                  "isAdult": false,
                  "title": { "english": "Chainsaw Man", "romaji": "Chainsaw Man", "native": "チェンソーマン" },
                  "description": "Denji is a <b>teenage</b> boy.<br>He lives with Pochita.",
                  "coverImage": { "extraLarge": "https://s4.anilist.co/file/anilistcdn/media/manga/cover/large/bx105778.jpg" },
                  "startDate": { "year": 2018 },
                  "externalLinks": [
                    { "site": "MANGA Plus", "url": "https://mangaplus.shueisha.co.jp/titles/100037" },
                    { "site": "Untrusted", "url": "https://evil.example/foo" }
                  ]
                },
                {
                  "id": 999999,
                  "isAdult": true,
                  "title": { "english": "Blocked" }
                }
              ]
            }
        """.trimIndent()
        val obj = json.parseToJsonElement(raw) as JsonObject
        val page = MangaDiscoveryBackend.decodeMangaPage(obj)
        assertTrue(page.hasNextPage)
        assertEquals(1, page.items.size)
        val item = page.items.first()
        assertEquals("anilist-manga:105778", item.stableId)
        assertEquals(MangaKind.MANGA, item.kind)
        assertEquals("8.7", item.scoreLabel)
        assertEquals(1, item.officialLinks.size)
        assertFalse(item.description.contains("<b>"))
        assertEquals("manga", item.toMetaPreview().type)
    }

    @Test
    fun parsesMangaDexSearchChaptersAndPages() {
        val searchJson = """
            {
              "data": [
                {
                  "id": "e896c48c-3150-437d-ba57-d8567eb399ae",
                  "attributes": {
                    "title": { "en": "Chainsaw Man" },
                    "altTitles": [{ "ja-ro": "Chensoman" }],
                    "originalLanguage": "ja",
                    "status": "ongoing",
                    "year": 2018
                  },
                  "relationships": [
                    { "type": "cover_art", "attributes": { "fileName": "cover.jpg" } }
                  ]
                }
              ]
            }
        """.trimIndent()
        val found = MangaDexSource.parseSearchJson(searchJson)
        assertEquals(1, found.size)
        assertEquals("https://uploads.mangadex.org/covers/e896c48c-3150-437d-ba57-d8567eb399ae/cover.jpg.512.jpg", found.first().coverUrl)

        val feedJson = """
            {
              "total": 2,
              "data": [
                {
                  "id": "ch-1",
                  "attributes": { "chapter": "1", "title": "Dog & Chainsaw", "translatedLanguage": "en", "pages": 53, "publishAt": "2020-01-01T00:00:00+00:00" },
                  "relationships": [{ "type": "scanlation_group", "attributes": { "name": "TestGroup" } }]
                },
                {
                  "id": "ch-ext",
                  "attributes": { "chapter": "2", "title": "External", "externalUrl": "https://mangaplus.shueisha.co.jp/x", "pages": 0 }
                }
              ]
            }
        """.trimIndent()
        val (chapters, total) = MangaDexSource.parseChaptersJson("m1", "en", feedJson)
        assertEquals(2, total)
        assertEquals(1, chapters.size)
        assertEquals("TestGroup", chapters.first().scanlationGroups.first())

        val pagesJson = """
            {
              "baseUrl": "https://uploads.example.org",
              "chapter": { "hash": "abc123", "data": ["1.png", "2.png"] }
            }
        """.trimIndent()
        val pages = MangaDexSource.parsePagesJson(pagesJson)
        assertEquals(2, pages.size)
        assertEquals("https://uploads.example.org/data/abc123/1.png", pages.first().imageUrl)
    }

    @Test
    fun parsesMangaPillAndMangaKatanaHtml() {
        val mpSearch = """<a href="/manga/723/chainsaw-man"><div class="leading-tight">Chainsaw Man</div></a>"""
        assertEquals("/manga/723/chainsaw-man", MangaPillSource.parseSearchHtml(mpSearch).single().id)

        val mpCh = """<a href="/chapters/723-10232000/chainsaw-man-chapter-232">Chapter 232</a>"""
        assertEquals("232", MangaPillSource.parseChaptersHtml("/manga/723/chainsaw-man", mpCh).single().chapterNumber)

        val mpPages = """<img data-src="https://cdn.readdetectiveconan.com/file/mangap/723/1.jpeg" />"""
        val p = MangaPillSource.parsePagesHtml(mpPages).single()
        assertEquals("https://mangapill.com/", p.headers["Referer"])

        val mkSearch = """<h3 class="title"><a href="https://mangakatana.com/manga/chainsaw-man.21890">Chainsaw Man</a></h3>"""
        assertEquals("Chainsaw Man", MangaKatanaSource.parseSearchHtml(mkSearch).single().title)

        val mkPages = """var thzq=['https://i1.mangakatana.com/token/a/0.jpg','https://i1.mangakatana.com/token/a/1.jpg'];"""
        val kp = MangaKatanaSource.parsePagesHtml(mkPages)
        assertEquals(2, kp.size)
        assertEquals("https://mangakatana.com/", kp.first().headers["Referer"])
    }

    @Test
    fun matchesTitlesAcrossNormalizedVariants() {
        val ref = MangaTitle(MangaDiscoveryBackend.SOURCE_ID, "105778", "Chainsaw Man", alternativeTitles = listOf("Chensoman"))
        val cand = MangaTitle(MangaDexSource.id, "abc", "Chainsaw Man (Official Colored)")
        assertTrue(mangaTitlesMatch(ref, cand))
        assertNotNull(MangaDiscoveryBackend.parseAnilistMangaId(ref.stableId))
    }
}
