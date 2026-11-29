package com.rajatsolankii.vortex.features.search

import com.rajatsolankii.vortex.features.catalog.CatalogTarget
import com.rajatsolankii.vortex.features.home.HomeCatalogSection
import com.rajatsolankii.vortex.features.home.MetaPreview
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchRankingTest {
    private fun item(id: String, name: String, year: String? = null, popularity: Double? = null) =
        MetaPreview(id = id, type = "movie", name = name, releaseInfo = year, popularity = popularity)

    private fun section(key: String, vararg items: MetaPreview) = HomeCatalogSection(
        key = key,
        title = key,
        subtitle = key,
        addonName = key,
        target = CatalogTarget.Addon(manifestUrl = key, contentType = "movie", catalogId = key, supportsPagination = false),
        items = items.toList(),
    )

    @Test
    fun exactTitleRanksAboveMorePopularPartialMatch() {
        val ranked = SearchRanking.rankSections(
            listOf(
                section(
                    "a",
                    item("1", "Dune: Part Two", "2024", popularity = 900.0),
                    item("2", "Dune", "2021", popularity = 300.0),
                ),
            ),
            "dune",
        )
        assertEquals(listOf("2", "1"), ranked.single().items.map { it.id })
    }

    @Test
    fun yearInQueryPicksMatchingRelease() {
        val ranked = SearchRanking.rankSections(
            listOf(section("a", item("old", "Dune", "1984"), item("new", "Dune", "2021"))),
            "Dune 2021",
        )
        assertEquals("new", ranked.single().items.first().id)
    }

    @Test
    fun accentsAndPunctuationAreIgnored() {
        val ranked = SearchRanking.rankSections(
            listOf(section("a", item("x", "Other Film"), item("amelie", "Amélie"))),
            "amelie",
        )
        assertEquals("amelie", ranked.single().items.first().id)
    }

    @Test
    fun duplicatesAcrossSectionsAreRemovedAndBestSectionComesFirst() {
        val ranked = SearchRanking.rankSections(
            listOf(
                section("weak", item("9", "Something Else"), item("1", "Interstellar")),
                section("strong", item("1", "Interstellar"), item("2", "Interstellar Wars")),
            ),
            "interstellar",
        )
        assertEquals(listOf("weak", "strong"), ranked.map { it.key })
        assertEquals(listOf("1", "9"), ranked[0].items.map { it.id })
        assertEquals(listOf("2"), ranked[1].items.map { it.id })
    }

    @Test
    fun yearOnlyQueryIsTreatedAsTitle() {
        val parsed = SearchRanking.parse("1917")
        assertEquals("1917", parsed.text)
        assertEquals(null, parsed.year)
    }

    @Test
    fun similarityIgnoresSpacesAndToleratesTypos() {
        kotlin.test.assertTrue(SearchRanking.similarity("blockclover", "Black Clover") > 0.85)
        kotlin.test.assertTrue(SearchRanking.similarity("blackclover", "Black Clover") > 0.95)
        kotlin.test.assertTrue(SearchRanking.similarity("blockclover", "Clover") < 0.72)
    }

    @Test
    fun fragmentQueriesIncludeTheRealWord() {
        kotlin.test.assertTrue("clover" in SearchRanking.fragmentQueries("blockclover"))
        kotlin.test.assertTrue("clover" in SearchRanking.fragmentQueries("block clover"))
        kotlin.test.assertTrue("one" in SearchRanking.fragmentQueries("onepie"))
        kotlin.test.assertTrue(SearchRanking.similarity("onepie", "One Piece") > 0.9)
    }
}
