package com.rajatsolankii.vortex.features.catalog

import com.rajatsolankii.vortex.features.home.MetaPreview

enum class CatalogSortOption(val label: String) {
    Featured("Featured"),
    TopRated("Top Rated"),
    Newest("Newest"),
    Title("A–Z"),
}

enum class CatalogViewMode {
    Grid,
    List,
}

/** Extracts the most common genres from the currently loaded catalog items for quick filtering. */
internal fun extractTopCatalogGenres(items: List<MetaPreview>, limit: Int = 8): List<String> =
    items.flatMap { it.genres }
        .map(String::trim)
        .filter(String::isNotEmpty)
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(limit)
        .map { it.key }

/** Applies client-side genre filtering and sorting without making extra network calls. */
internal fun filterAndSortCatalogItems(
    items: List<MetaPreview>,
    selectedGenre: String?,
    sort: CatalogSortOption,
): List<MetaPreview> {
    val filtered = if (selectedGenre.isNullOrBlank()) {
        items
    } else {
        items.filter { item ->
            item.genres.any { it.equals(selectedGenre, ignoreCase = true) }
        }
    }
    return when (sort) {
        CatalogSortOption.Featured -> filtered
        CatalogSortOption.TopRated -> filtered.sortedByDescending { it.imdbRating?.trim()?.toDoubleOrNull() ?: -1.0 }
        CatalogSortOption.Newest -> filtered.sortedByDescending { it.sortYear() }
        CatalogSortOption.Title -> filtered.sortedBy { it.name.lowercase() }
    }
}

private fun MetaPreview.sortYear(): Int =
    rawReleaseDate?.take(4)?.toIntOrNull()
        ?: releaseInfo?.take(4)?.toIntOrNull()
        ?: 0
