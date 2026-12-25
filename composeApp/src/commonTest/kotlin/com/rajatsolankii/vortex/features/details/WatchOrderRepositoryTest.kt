package com.rajatsolankii.vortex.features.details

import com.rajatsolankii.vortex.features.home.MetaPreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchOrderRepositoryTest {

    @Test
    fun mcuMovieResolvesReleaseAndTimelineOrders() {
        val meta = MetaDetails(
            id = "tt0371746",
            type = "movie",
            name = "Iron Man",
            imdbId = "tt0371746",
        )
        val guide = assertNotNull(WatchOrderRepository.movieUniverseGuideFor(meta))
        assertEquals("Marvel Cinematic Universe", guide.title)
        assertTrue(guide.supportsTimelineToggle)
        assertEquals(38, guide.items.size)
        assertEquals(1, guide.currentPosition(WatchOrderSortMode.RELEASE))
        assertEquals(3, guide.currentPosition(WatchOrderSortMode.TIMELINE))
        assertEquals("Iron Man", guide.ordered(WatchOrderSortMode.RELEASE).first().title)
        assertEquals(
            "Captain America: The First Avenger",
            guide.ordered(WatchOrderSortMode.TIMELINE).first().title,
        )
    }

    @Test
    fun starWarsTimelineStartsWithPhantomMenace() {
        val meta = MetaDetails(
            id = "tt0076759",
            type = "movie",
            name = "A New Hope",
            imdbId = "tt0076759",
        )
        val guide = assertNotNull(WatchOrderRepository.movieUniverseGuideFor(meta))
        assertEquals("Star Wars", guide.title)
        assertTrue(guide.supportsTimelineToggle)
        assertEquals("A New Hope", guide.ordered(WatchOrderSortMode.RELEASE).first().title)
        assertEquals("The Phantom Menace", guide.ordered(WatchOrderSortMode.TIMELINE).first().title)
    }

    @Test
    fun collectionFallbackSortsByYearAndMarksCurrent() {
        val meta = MetaDetails(
            id = "tt2",
            type = "movie",
            name = "Part Two",
            imdbId = "tt2",
            collectionName = "Sample Collection",
            collectionItems = listOf(
                MetaPreview(id = "tt2", type = "movie", name = "Part Two", releaseInfo = "2024"),
                MetaPreview(id = "tt1", type = "movie", name = "Part One", releaseInfo = "2021"),
            ),
        )
        val guide = assertNotNull(WatchOrderRepository.collectionGuideFor(meta))
        assertEquals("Sample Collection", guide.title)
        assertEquals(listOf("Part One", "Part Two"), guide.ordered(WatchOrderSortMode.RELEASE).map { it.title })
        assertEquals(2, guide.currentPosition(WatchOrderSortMode.RELEASE))
    }

    @Test
    fun animeGraphTopologicallyOrdersPrequelBeforeMainSeriesAndFiltersAdult() {
        val nodes = mapOf(
            1 to WatchOrderRepository.RawAnimeNode(
                id = 1,
                title = "Main Series",
                format = "TV",
                year = 2020,
                sortDateKey = 20200401,
                poster = null,
                isAdult = false,
                prequels = listOf(2),
                sequels = listOf(3),
                related = listOf(2 to "PREQUEL", 3 to "SEQUEL", 4 to "SIDE_STORY"),
            ),
            2 to WatchOrderRepository.RawAnimeNode(
                id = 2,
                title = "Later Released Prequel",
                format = "MOVIE",
                year = 2022,
                sortDateKey = 20220501,
                poster = null,
                isAdult = false,
                prequels = emptyList(),
                sequels = listOf(1),
                related = listOf(1 to "SEQUEL"),
            ),
            3 to WatchOrderRepository.RawAnimeNode(
                id = 3,
                title = "Season 2",
                format = "TV",
                year = 2023,
                sortDateKey = 20230101,
                poster = null,
                isAdult = false,
                prequels = listOf(1),
                sequels = emptyList(),
                related = listOf(1 to "PREQUEL"),
            ),
            4 to WatchOrderRepository.RawAnimeNode(
                id = 4,
                title = "Adult Side Story",
                format = "OVA",
                year = 2021,
                sortDateKey = 20210101,
                poster = null,
                isAdult = true,
                prequels = emptyList(),
                sequels = emptyList(),
                related = listOf(1 to "PARENT"),
            ),
        )
        val hidden = assertNotNull(WatchOrderRepository.buildAnimeWatchOrderGuide(1, nodes, hideAdult = true))
        assertTrue(hidden.supportsTimelineToggle)
        assertEquals(
            listOf("Main Series", "Later Released Prequel", "Season 2"),
            hidden.ordered(WatchOrderSortMode.RELEASE).map { it.title },
        )
        assertEquals(
            listOf("Later Released Prequel", "Main Series", "Season 2"),
            hidden.ordered(WatchOrderSortMode.TIMELINE).map { it.title },
        )

        val shown = assertNotNull(WatchOrderRepository.buildAnimeWatchOrderGuide(1, nodes, hideAdult = false))
        assertEquals(4, shown.items.size)
        assertEquals("Adult Side Story", shown.ordered(WatchOrderSortMode.RELEASE)[1].title)

        assertNull(WatchOrderRepository.buildAnimeWatchOrderGuide(999, nodes, hideAdult = true))
    }
}
