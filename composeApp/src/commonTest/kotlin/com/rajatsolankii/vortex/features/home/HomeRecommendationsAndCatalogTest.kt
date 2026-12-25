package com.rajatsolankii.vortex.features.home

import com.rajatsolankii.vortex.features.catalog.CatalogSortOption
import com.rajatsolankii.vortex.features.catalog.extractTopCatalogGenres
import com.rajatsolankii.vortex.features.catalog.filterAndSortCatalogItems
import com.rajatsolankii.vortex.features.taste.TastePick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeRecommendationsAndCatalogTest {

    private fun preview(
        id: String,
        name: String = id,
        year: String = "2024",
        rating: String = "7.5",
        genres: List<String> = listOf("Sci-Fi"),
    ) = MetaPreview(
        id = id,
        type = "movie",
        name = name,
        poster = "https://img.example/$id.jpg",
        banner = "https://img.example/${id}_bg.jpg",
        releaseInfo = year,
        imdbRating = rating,
        genres = genres,
    )

    @Test
    fun buildsMultipleDeduplicatedRecommendationShelvesFromTaste() {
        val picks = listOf(
            TastePick(tmdbId = 27205, type = "movie", name = "Inception", genres = listOf("Sci-Fi", "Action"), imdbId = "tt1375666"),
        )
        val recPool = (1..20).map { idx ->
            preview(
                id = "tt100$idx",
                name = "Title $idx",
                year = if (idx % 3 == 0) "2026" else "2022",
                rating = (6.5 + (idx % 4) * 0.6).toString().take(3),
                genres = if (idx % 2 == 0) listOf("Sci-Fi", "Action") else listOf("Action", "Drama"),
            )
        }
        val shelves = buildHomeRecommendationShelves(
            mode = HomeContentMode.Movies,
            picks = picks,
            recommendedPool = recPool,
            acclaimedPool = emptyList(),
            freshPool = emptyList(),
            topGenres = listOf("Sci-Fi", "Action"),
        )

        assertTrue(shelves.size >= 3)
        assertEquals("Because You Liked Inception", shelves.first().title)
        assertEquals(RecommendationShelfStyle.EditorialSpotlight, shelves.first().style)
        val allIds = shelves.flatMap { shelf -> shelf.items.map { it.id } }
        assertEquals(allIds.size, allIds.toSet().size)
    }

    @Test
    fun catalogPresentationFiltersGenresAndSortsClientSide() {
        val items = listOf(
            preview("a", name = "Zebra", year = "2022", rating = "7.1", genres = listOf("Drama", "Sci-Fi")),
            preview("b", name = "Alpha", year = "2025", rating = "8.9", genres = listOf("Action", "Sci-Fi")),
            preview("c", name = "Middle", year = "2024", rating = "8.2", genres = listOf("Comedy")),
        )

        val topGenres = extractTopCatalogGenres(items, limit = 3)
        assertEquals("Sci-Fi", topGenres.first())

        assertEquals(
            listOf("b", "c", "a"),
            filterAndSortCatalogItems(items, null, CatalogSortOption.TopRated).map { it.id },
        )
        assertEquals(
            listOf("b", "c", "a"),
            filterAndSortCatalogItems(items, null, CatalogSortOption.Newest).map { it.id },
        )
        assertEquals(
            listOf("b", "c", "a"),
            filterAndSortCatalogItems(items, null, CatalogSortOption.Title).map { it.id },
        )
        assertEquals(
            listOf("a", "b"),
            filterAndSortCatalogItems(items, "Sci-Fi", CatalogSortOption.Featured).map { it.id },
        )
    }
}
