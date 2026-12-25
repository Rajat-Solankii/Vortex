package com.rajatsolankii.vortex.features.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscoverAnimeSearchPlanTest {

    @Test
    fun hentaiQueryUsesGenreBrowseWhenAdultContentAllowed() {
        assertTrue(isHentaiGenreQuery("hentai"))
        assertTrue(isHentaiGenreQuery("  Hentai  "))
        assertFalse(isHentaiGenreQuery("hentai ouji"))
        assertFalse(isHentaiGenreQuery("overflow"))

        val plan = planAnimeSearchQuery("  Hentai ", hideAdult = false)
        assertNull(plan.search)
        assertEquals("Hentai", plan.genre)
        assertEquals(listOf("POPULARITY_DESC"), plan.sort)
    }

    @Test
    fun hentaiQueryStaysTitleSearchWhenAdultContentHidden() {
        val plan = planAnimeSearchQuery("hentai", hideAdult = true)
        assertEquals("hentai", plan.search)
        assertNull(plan.genre)
        assertEquals(listOf("SEARCH_MATCH"), plan.sort)
    }

    @Test
    fun normalAnimeQueryUsesSearchMatch() {
        val plan = planAnimeSearchQuery("  Overflow  ", hideAdult = false)
        assertEquals("Overflow", plan.search)
        assertNull(plan.genre)
        assertEquals(listOf("SEARCH_MATCH"), plan.sort)
    }
}
