package com.rajatsolankii.vortex.features.library

import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryDisplaySettingsTest {

    @Test
    fun `title sorting ignores leading English articles`() {
        val input = listOf(
            item("batman", name = "The Batman"),
            item("arrival", name = "Arrival"),
            item("quiet", name = "A Quiet Place"),
        )

        assertEquals(
            listOf("arrival", "batman", "quiet"),
            sortLibraryItems(input, LibrarySortOption.TITLE_ASC, LibrarySourceMode.LOCAL).map { it.id },
        )
        assertEquals(
            listOf("quiet", "batman", "arrival"),
            sortLibraryItems(input, LibrarySortOption.TITLE_DESC, LibrarySourceMode.LOCAL).map { it.id },
        )
    }

    @Test
    fun `horizontal sections sort independently without changing section order`() {
        val sections = listOf(
            LibrarySection(
                type = "movie",
                displayTitle = "Movies",
                items = listOf(item("z", name = "Zulu"), item("a", name = "Alpha")),
            ),
            LibrarySection(
                type = "series",
                displayTitle = "Series",
                items = listOf(item("y", type = "series", name = "Yellow"), item("b", type = "series", name = "Beta")),
            ),
        )

        val sorted = sortLibrarySections(sections, LibrarySortOption.TITLE_ASC, LibrarySourceMode.LOCAL)

        assertEquals(listOf("movie", "series"), sorted.map { it.type })
        assertEquals(listOf("a", "z"), sorted[0].items.map { it.id })
        assertEquals(listOf("b", "y"), sorted[1].items.map { it.id })
    }

    @Test
    fun `vertical projection keeps only watched or unwatched items for the watched filter`() {
        val section = LibrarySection(
            type = "local",
            displayTitle = "Library",
            items = listOf(
                item("seen", name = "Seen"),
                item("unseen", name = "Unseen"),
                item("show", type = "series", name = "Show"),
            ),
        )
        val watchedIds = setOf("seen", "show")
        fun projectionFor(filter: LibraryWatchedFilter) = buildLibraryVerticalProjection(
            sections = listOf(section),
            sourceMode = LibrarySourceMode.LOCAL,
            selectedSectionKey = null,
            selectedType = null,
            sortOption = LibrarySortOption.TITLE_ASC,
            watchedFilter = filter,
            isWatched = { it.id in watchedIds },
        ).entries.map { it.item.id }

        assertEquals(listOf("seen", "show", "unseen"), projectionFor(LibraryWatchedFilter.ALL))
        assertEquals(listOf("seen", "show"), projectionFor(LibraryWatchedFilter.WATCHED))
        assertEquals(listOf("unseen"), projectionFor(LibraryWatchedFilter.UNWATCHED))
    }

    @Test
    fun `vertical projection filters by genre and year with faceted counts`() {
        val section = LibrarySection(
            type = "local",
            displayTitle = "Library",
            items = listOf(
                item("a", name = "A", releaseInfo = "2020").copy(genres = listOf("Drama", "Comedy")),
                item("b", name = "B", releaseInfo = "2020").copy(genres = listOf("Drama")),
                item("c", name = "C", releaseInfo = "2018-2021").copy(genres = listOf("Comedy")),
                item("d", name = "D"),
            ),
        )
        fun projectionFor(genre: String?, year: String?) = buildLibraryVerticalProjection(
            sections = listOf(section),
            sourceMode = LibrarySourceMode.LOCAL,
            selectedSectionKey = null,
            selectedType = null,
            sortOption = LibrarySortOption.TITLE_ASC,
            selectedGenre = genre,
            selectedYear = year,
        )

        val all = projectionFor(genre = null, year = null)
        assertEquals(listOf("Comedy" to 2, "Drama" to 2), all.availableGenres.map { it.key to it.count })
        assertEquals(listOf("2020" to 2, "2018" to 1), all.availableYears.map { it.key to it.count })

        val comedy = projectionFor(genre = "comedy", year = null)
        assertEquals(listOf("a", "c"), comedy.entries.map { it.item.id })
        assertEquals(listOf("2020" to 1, "2018" to 1), comedy.availableYears.map { it.key to it.count })

        assertEquals(4, all.allTypesCount)
        assertEquals(mapOf("movie" to 2), comedy.typeCounts)
        assertEquals(2, comedy.allTypesCount)

        val drama2020 = projectionFor(genre = "Drama", year = "2020")
        assertEquals(listOf("a", "b"), drama2020.entries.map { it.item.id })
        assertEquals(listOf("Comedy" to 1, "Drama" to 2), drama2020.availableGenres.map { it.key to it.count })

        val missing = projectionFor(genre = "Horror", year = "1999")
        assertEquals(null, missing.selectedGenre)
        assertEquals(null, missing.selectedYear)
        assertEquals(listOf("a", "b", "c", "d"), missing.entries.map { it.item.id })
    }

    @Test
    fun `display settings payload round trips and invalid values fall back safely`() {
        val state = LibraryDisplaySettingsUiState(
            layoutMode = LibraryLayoutMode.VERTICAL,
            sortOption = LibrarySortOption.TITLE_DESC,
            selectedSectionKey = "personal:1",
            selectedType = "series",
        )

        assertEquals(state, decodeLibraryDisplaySettings(encodeLibraryDisplaySettings(state)))
        assertEquals(
            LibraryDisplaySettingsUiState(),
            decodeLibraryDisplaySettings("""{"layout_mode":"unknown","sort_option":"unknown"}"""),
        )
    }

    private fun item(
        id: String,
        type: String = "movie",
        name: String = id,
        savedAt: Long = 0L,
        traktRank: Int? = null,
        releaseInfo: String? = null,
    ): LibraryItem =
        LibraryItem(
            id = id,
            type = type,
            name = name,
            releaseInfo = releaseInfo,
            savedAtEpochMs = savedAt,
            traktRank = traktRank,
        )
}
