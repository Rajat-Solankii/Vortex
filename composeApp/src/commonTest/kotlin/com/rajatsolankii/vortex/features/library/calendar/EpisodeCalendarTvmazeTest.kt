package com.rajatsolankii.vortex.features.library.calendar

import com.rajatsolankii.vortex.core.time.SimpleDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class EpisodeCalendarTvmazeTest {

    @Test
    fun filtersNewsAndSortsByWeightDescending() {
        val raw = """
            [
              {
                "season": 2026,
                "number": 100,
                "airtime": "07:00",
                "_embedded": {
                  "show": {
                    "name": "Morning News",
                    "type": "News",
                    "weight": 100,
                    "externals": { "imdb": "tt0000001" },
                    "image": { "medium": "https://img/news.jpg" }
                  }
                }
              },
              {
                "season": 1,
                "number": 5,
                "airtime": "15:00",
                "_embedded": {
                  "show": {
                    "name": "JP Anime",
                    "type": "Animation",
                    "language": "Japanese",
                    "weight": 95,
                    "externals": { "imdb": "tt0000004" },
                    "image": { "medium": "https://img/anime.jpg" }
                  }
                }
              },
              {
                "season": 1,
                "number": 3,
                "airtime": "20:30",
                "_embedded": {
                  "show": {
                    "name": "Lower Show",
                    "type": "Scripted",
                    "weight": 60,
                    "externals": { "imdb": "tt0000002" },
                    "image": { "medium": "https://img/low.jpg" }
                  }
                }
              },
              {
                "season": 2,
                "number": 9,
                "airtime": "",
                "_embedded": {
                  "show": {
                    "name": "Top Show",
                    "type": "Scripted",
                    "weight": 99,
                    "externals": { "imdb": "tt0000003" },
                    "image": { "medium": "https://img/top.jpg" }
                  }
                }
              }
            ]
        """.trimIndent()
        val array = Json.parseToJsonElement(raw) as JsonArray
        val entries = EpisodeCalendarRepository.parseTvmazeSchedule(array, SimpleDate(2026, 12, 25))
        assertEquals(listOf("Top Show", "Lower Show"), entries.map { it.title })
        assertEquals(2, entries.first().season)
        assertEquals(9, entries.first().episode)
        assertEquals("tt0000003", entries.first().preview.id)
        assertEquals("8:30 PM", entries.last().time)
    }

    @Test
    fun parsesCinemetaMoviesAndBuildsReleaseLabelsAndMonthFallback() {
        val raw = """
            [
              {
                "imdb_id": "tt21357150",
                "name": "Avengers: Doomsday",
                "poster": "https://img/doomsday.jpg",
                "released": "2026-12-18T00:00:00.000Z"
              },
              {
                "imdb_id": "tt36408401",
                "name": "The Further Mis-Adventures of Cliff Booth",
                "poster": "https://img/cliff.jpg",
                "released": "2026-12-23T00:00:00.000Z"
              },
              {
                "imdb_id": "tt21357150",
                "name": "Avengers: Doomsday",
                "poster": "https://img/doomsday.jpg",
                "released": "2026-12-18T00:00:00.000Z"
              },
              {
                "imdb_id": "tt9999999",
                "name": "No Date Movie",
                "poster": "https://img/nodate.jpg"
              },
              {
                "imdb_id": "tt8888888",
                "name": "Anime Movie",
                "poster": "https://img/anime.jpg",
                "released": "2026-12-20T00:00:00.000Z",
                "genres": ["Animation"],
                "country": "Japan"
              }
            ]
        """.trimIndent()
        val items = (Json.parseToJsonElement(raw) as JsonArray).map { it as JsonObject }
        val entries = EpisodeCalendarRepository.parseCinemetaMovieEntries(items)
        assertEquals(2, entries.size)

        val today = SimpleDate(2026, 12, 25)
        assertEquals(
            "Movie released · Dec 18, 2026",
            formatMovieReleaseLabel(SimpleDate(2026, 12, 18), today),
        )
        assertEquals(
            "Releases today · Dec 25, 2026",
            formatMovieReleaseLabel(today, today),
        )
        assertEquals(
            "Releases · Dec 28, 2026",
            formatMovieReleaseLabel(SimpleDate(2026, 12, 28), today),
        )

        val fallback = assertNotNull(selectFallbackMonthMovies(entries, today, today))
        assertEquals("Released in December", fallback.first)
        assertEquals(
            listOf("The Further Mis-Adventures of Cliff Booth", "Avengers: Doomsday"),
            fallback.second.map { it.title },
        )

        val futureFallback = assertNotNull(
            selectFallbackMonthMovies(entries, SimpleDate(2026, 12, 1), SimpleDate(2026, 12, 1)),
        )
        assertEquals("Coming in December", futureFallback.first)
        assertEquals(
            listOf("Avengers: Doomsday", "The Further Mis-Adventures of Cliff Booth"),
            futureFallback.second.map { it.title },
        )
    }
}
