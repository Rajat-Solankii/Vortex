package com.rajatsolankii.vortex.features.tmdb

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DirectTmdbApiTest {
    @Test
    fun isBearerTokenDetectsV4JwtVersusV3ApiKey() {
        val sampleJwt = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiJ0ZXN0In0.signature12345"
        val sampleV3 = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
        assertTrue(DirectTmdbApi.isBearerToken(sampleJwt))
        assertTrue(DirectTmdbApi.isBearerToken("  $sampleJwt  "))
        assertFalse(DirectTmdbApi.isBearerToken(sampleV3))
        assertFalse(DirectTmdbApi.isBearerToken(""))
    }

    @Test
    fun genreIdForMapsMovieAndSeriesIdsProperly() {
        assertEquals(28, DirectTmdbApi.genreIdFor("Action", "movie"))
        assertEquals(10759, DirectTmdbApi.genreIdFor("Action", "series"))
        assertEquals(878, DirectTmdbApi.genreIdFor("Sci-Fi", "movie"))
        assertEquals(10765, DirectTmdbApi.genreIdFor("Sci-Fi", "tv"))
        assertEquals(16, DirectTmdbApi.genreIdFor("animation", "movie"))
        assertEquals(16, DirectTmdbApi.genreIdFor("Animation", "series"))
        assertNull(DirectTmdbApi.genreIdFor("NonexistentGenre", "movie"))
    }

    @Test
    fun streamingProviderIdsCoverAllSevenProviders() {
        val expected = mapOf(
            "netflix" to 8,
            "appletv" to 350,
            "prime" to 9,
            "paramount" to 531,
            "disney" to 337,
            "max" to 1899,
            "hulu" to 15,
        )
        assertEquals(expected, DirectTmdbApi.STREAMING_PROVIDER_IDS)
    }

    @Test
    fun canonicalImdbIdNormalizesAndRejectsNonImdbIds() {
        assertEquals("tt0133093", DirectTmdbApi.canonicalImdbIdOrNull("TT0133093"))
        assertEquals("tt0108778", DirectTmdbApi.canonicalImdbIdOrNull("  tt0108778:1:2 "))
        assertNull(DirectTmdbApi.canonicalImdbIdOrNull("tmdb:603"))
        assertNull(DirectTmdbApi.canonicalImdbIdOrNull("ttabc"))
        assertNull(DirectTmdbApi.canonicalImdbIdOrNull(""))
        assertNull(DirectTmdbApi.canonicalImdbIdOrNull(null))
    }

    @Test
    fun tmdbPageForSkipAdvancesProperlyOnPartialPages() {
        assertEquals(1, DirectTmdbApi.tmdbPageForSkip(0))
        assertEquals(2, DirectTmdbApi.tmdbPageForSkip(15))
        assertEquals(2, DirectTmdbApi.tmdbPageForSkip(18))
        assertEquals(2, DirectTmdbApi.tmdbPageForSkip(20))
        assertEquals(3, DirectTmdbApi.tmdbPageForSkip(21))
        assertEquals(3, DirectTmdbApi.tmdbPageForSkip(40))
    }

    @Test
    fun mergeWatchProvidersDeduplicatesAndSortsByRegionPriority() {
        val movieJson = """
            {"results":[
              {"provider_id":8,"provider_name":"Netflix","logo_path":"/n.png","display_priorities":{"US":1}},
              {"provider_id":10,"provider_name":"Amazon Video","logo_path":"/av.png","display_priorities":{"US":2}},
              {"provider_id":1825,"provider_name":"HBO Max Amazon Channel","logo_path":"/hm.png","display_priorities":{"US":3}},
              {"provider_id":999,"provider_name":"JustWatch TV Free","logo_path":"/jw.png","display_priorities":{"US":4}},
              {"provider_id":582,"provider_name":"Paramount Plus Amazon Channel","logo_path":"/pm.png","display_priorities":{"US":6}},
              {"provider_id":386,"provider_name":"Peacock","logo_path":"/p.png","display_priorities":{"US":12}}
            ]}
        """.trimIndent()
        val tvJson = """
            {"results":[
              {"provider_id":8,"provider_name":"Netflix","logo_path":"/n.png","display_priorities":{"US":2}},
              {"provider_id":283,"provider_name":"Crunchyroll","logo_path":"/c.png","display_priorities":{"US":5}},
              {"provider_id":1968,"provider_name":"Crunchyroll Amazon Channel","logo_path":"/ca.png","display_priorities":{"US":7}},
              {"provider_id":350,"provider_name":"Apple TV Store","logo_path":"/as.png","display_priorities":{"US":8}}
            ]}
        """.trimIndent()
        val merged = DirectTmdbApi.mergeWatchProviders(movieJson, tvJson, watchRegion = "US", limit = 10)
        assertEquals(listOf(8, 283, 386), merged.map { it.providerId })
        assertEquals("https://image.tmdb.org/t/p/w300/c.png", merged[1].logoUrl)
        assertEquals(1, merged[0].displayPriority)
    }
}
