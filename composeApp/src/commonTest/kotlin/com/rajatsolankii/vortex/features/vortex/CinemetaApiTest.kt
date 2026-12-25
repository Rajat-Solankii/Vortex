package com.rajatsolankii.vortex.features.vortex

import com.rajatsolankii.vortex.features.mood.MoodPolicy
import com.rajatsolankii.vortex.features.taste.TastePick
import com.rajatsolankii.vortex.features.taste.TasteTmdb
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CinemetaApiTest {

    @Test
    fun normalizesTmdbAndUiGenresToCinemetaVocabulary() {
        assertEquals("Sci-Fi", CinemetaApi.normalizeGenre("Science Fiction", "movie"))
        assertEquals("Sci-Fi", CinemetaApi.normalizeGenre("Sci-Fi & Fantasy", "series"))
        assertEquals("Action", CinemetaApi.normalizeGenre("Action & Adventure", "series"))
        assertEquals("Sport", CinemetaApi.normalizeGenre("Sports", "movie"))
        assertEquals("War", CinemetaApi.normalizeGenre("War & Politics", "series"))
        assertEquals("Family", CinemetaApi.normalizeGenre("Kids", "series"))
        assertEquals("Reality-TV", CinemetaApi.normalizeGenre("Reality", "series"))
        assertNull(CinemetaApi.normalizeGenre("Reality-TV", "movie"))
        assertNull(CinemetaApi.normalizeGenre("Nonexistent", "movie"))
    }

    @Test
    fun buildsEncodedCatalogAndMetaUrls() {
        assertEquals(
            "https://v3-cinemeta.strem.io/catalog/movie/top.json",
            CinemetaApi.catalogUrl(type = "movie", catalogId = "top"),
        )
        assertEquals(
            "https://v3-cinemeta.strem.io/catalog/series/top/genre=Sci-Fi&skip=50.json",
            CinemetaApi.catalogUrl(type = "tv", catalogId = "top", genre = "Sci-Fi", skip = 50),
        )
        assertEquals(
            "https://v3-cinemeta.strem.io/catalog/movie/top/search=fight%20club.json",
            CinemetaApi.catalogUrl(type = "movie", catalogId = "top", search = "fight club"),
        )
        assertEquals(
            "https://v3-cinemeta.strem.io/meta/series/tt0944947.json",
            CinemetaApi.metaUrl(type = "series", imdbId = "tt0944947:1:2"),
        )
    }

    @Test
    fun parsesCinemetaPreviewMetaAndAnimeDetection() {
        val movieItem = buildJsonObject {
            put("id", "tt1375666")
            put("imdb_id", "tt1375666")
            put("moviedb_id", 27205)
            put("name", "Inception")
            put("type", "movie")
            put("country", "USA, UK")
            put("poster", "https://images.metahub.space/poster/small/tt1375666/img")
            put("background", "https://images.metahub.space/background/medium/tt1375666/img")
            put("description", "A thief steals secrets through dream-sharing.")
            put("releaseInfo", "2010")
            put("released", "2010-07-16T00:00:00.000Z")
            put("imdbRating", "8.8")
            putJsonArray("genres") { add("Action"); add("Sci-Fi") }
        }

        val preview = CinemetaApi.toMetaPreview(movieItem, "movie")
        assertNotNull(preview)
        assertEquals("tt1375666", preview.id)
        assertEquals("movie", preview.type)
        assertEquals("Inception", preview.name)
        assertEquals("8.8", preview.imdbRating)
        assertEquals("2010-07-16", preview.rawReleaseDate)
        assertEquals(listOf("Action", "Sci-Fi"), preview.genres)
        assertFalse(CinemetaApi.isLikelyJapaneseAnime(movieItem))

        val animeItem = buildJsonObject {
            put("id", "tt2560140")
            put("country", "Japan")
            putJsonArray("genres") { add("Animation"); add("Action") }
        }
        assertTrue(CinemetaApi.isLikelyJapaneseAnime(animeItem))

        val liveActionJp = buildJsonObject {
            put("id", "tt23289160")
            put("country", "Japan")
            putJsonArray("genres") { add("Action"); add("Sci-Fi") }
        }
        assertFalse(CinemetaApi.isLikelyJapaneseAnime(liveActionJp))

        val metaJson = CinemetaApi.normalizeMetaResponse(
            raw = buildJsonObject {
                put("id", "tt0944947")
                put("name", "Game of Thrones")
                put("imdbRating", "")
                putJsonArray("genres") { add("Drama") }
                putJsonArray("videos") {
                    addJsonObject {
                        put("id", "tt0944947:1:1")
                        put("name", "Winter Is Coming")
                        put("season", 1)
                        put("number", 1)
                        put("firstAired", "2011-04-18T05:00:00.000Z")
                        put("description", "Pilot episode.")
                    }
                }
            },
            type = "series",
            moreLikeThis = listOf(
                buildJsonObject {
                    put("id", "tt0903747")
                    put("name", "Breaking Bad")
                    put("poster", "https://images.metahub.space/poster/small/tt0903747/img")
                    put("imdbRating", "9.5")
                    putJsonArray("genres") { add("Drama") }
                },
            ),
        )["meta"] as JsonObject
        assertFalse(metaJson.containsKey("imdbRating"))
        val ep = (metaJson["videos"] as JsonArray).first() as JsonObject
        assertEquals("Winter Is Coming", (ep["title"] as JsonPrimitive).contentOrNull)
        assertEquals("Pilot episode.", (ep["overview"] as JsonPrimitive).contentOrNull)
        assertEquals("2011-04-18T05:00:00.000Z", (ep["released"] as JsonPrimitive).contentOrNull)
        val recs = metaJson["moreLikeThis"] as JsonArray
        assertEquals(1, recs.size)
        assertEquals("Breaking Bad", ((recs.first() as JsonObject)["name"] as JsonPrimitive).contentOrNull)
    }

    @Test
    fun tasteRecommendationsScoreGenresDeduplicateAndExcludePicks() {
        val picks = listOf(
            TastePick(tmdbId = 27205, type = "movie", name = "Inception", genres = listOf("Sci-Fi", "Action"), imdbId = "tt1375666"),
            TastePick(tmdbId = 157336, type = "movie", name = "Interstellar", genreIds = listOf(878)),
        )
        val weights = TasteTmdb.genreWeightsFromPicks("movie", picks)
        assertEquals(2, weights["Sci-Fi"])
        assertEquals(1, weights["Action"])

        fun item(imdb: String, tmdb: Int, genres: List<String>, rating: String) = buildJsonObject {
            put("id", imdb)
            put("imdb_id", imdb)
            put("moviedb_id", tmdb)
            put("name", imdb)
            put("imdbRating", rating)
            put("poster", "https://img.example/$imdb.jpg")
            putJsonArray("genres") { genres.forEach { add(it) } }
        }

        val ranked = TasteTmdb.scoreCinemetaRecommendations(
            pools = listOf(
                listOf(
                    item("tt1375666", 27205, listOf("Sci-Fi", "Action"), "8.8"),
                    item("tt0816692", 157336, listOf("Sci-Fi", "Drama"), "8.7"),
                    item("tt0133093", 603, listOf("Sci-Fi", "Action"), "8.7"),
                    item("tt0000001", 999, listOf("Comedy"), "6.5"),
                ),
                listOf(
                    item("tt0133093", 603, listOf("Sci-Fi", "Action"), "8.7"),
                ),
            ),
            genreWeights = weights,
            pickedImdbIds = setOf("tt1375666"),
            pickedTmdbIds = setOf(157336),
        )
        assertEquals(
            listOf("tt0133093", "tt0000001"),
            ranked.mapNotNull { CinemetaApi.itemImdbId(it) },
        )
        assertEquals(setOf("Horror", "Crime", "Thriller"), MoodPolicy.excludedCinemetaGenres("mood:comfort"))
    }
}
