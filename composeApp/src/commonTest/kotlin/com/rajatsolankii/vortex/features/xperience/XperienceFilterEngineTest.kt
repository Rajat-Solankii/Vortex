package com.rajatsolankii.vortex.features.xperience

import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.watched.watchedItemKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class XperienceFilterEngineTest {

    private val today = "2026-12-25"

    private val items = listOf(
        MetaPreview(id = "tt1", type = "movie", name = "Watched Classic", imdbRating = "8.5", rawReleaseDate = "2010-05-01", language = "English"),
        MetaPreview(id = "tt2", type = "movie", name = "Low Rated", imdbRating = "4.2", rawReleaseDate = "2022-01-10", language = "English"),
        MetaPreview(id = "tt3", type = "movie", name = "Future Film", imdbRating = "8.0", rawReleaseDate = "2027-03-15", language = "English"),
        MetaPreview(id = "tt4", type = "series", name = "Korean Drama", imdbRating = "8.8", rawReleaseDate = "2024-06-01", language = "Korean"),
        MetaPreview(id = "tt5", type = "movie", name = "Great Sci-Fi", imdbRating = "8.1", rawReleaseDate = "2024-11-01", language = "English"),
        MetaPreview(id = "tt6", type = "movie", name = "Solid Thriller", imdbRating = "7.4", rawReleaseDate = "2025-07-12", language = "English, French"),
    )

    @Test
    fun defaultsLeaveAllItemsUntouched() {
        val result = XperienceFilterEngine.applyFilters(
            items = items,
            settings = XperienceSettingsState(),
            watchedKeys = setOf(watchedItemKey("movie", "tt1")),
            todayIsoDate = today,
        )
        assertEquals(items.map { it.id }, result.map { it.id })
    }

    @Test
    fun hideWatchedRemovesOnlyWatchedEntries() {
        val result = XperienceFilterEngine.applyFilters(
            items = items,
            settings = XperienceSettingsState(hideWatched = true),
            watchedKeys = setOf(watchedItemKey("movie", "tt1")),
            todayIsoDate = today,
        )
        assertFalse(result.any { it.id == "tt1" })
        assertEquals(5, result.size)
    }

    @Test
    fun hideUnreleasedMinRatingAndExcludedRegionsCombineIndependently() {
        val result = XperienceFilterEngine.applyFilters(
            items = items,
            settings = XperienceSettingsState(
                hideUnreleased = true,
                minRating = 7.0,
                excludedRegions = setOf("korean", "french"),
            ),
            todayIsoDate = today,
        )
        assertEquals(listOf("tt1", "tt5"), result.map { it.id })
    }

    @Test
    fun dailyShuffleIsDeterministicWithinDayAndChangesAcrossDays() {
        val day1A = XperienceFilterEngine.shuffleDeterministically(
            items = items,
            mode = XperienceShuffleMode.DAILY,
            rowKey = "movies:top",
            todayIsoDate = "2026-12-25",
            sessionSeed = 1,
        )
        val day1B = XperienceFilterEngine.shuffleDeterministically(
            items = items,
            mode = XperienceShuffleMode.DAILY,
            rowKey = "movies:top",
            todayIsoDate = "2026-12-25",
            sessionSeed = 999,
        )
        val day2 = XperienceFilterEngine.shuffleDeterministically(
            items = items,
            mode = XperienceShuffleMode.DAILY,
            rowKey = "movies:top",
            todayIsoDate = "2026-12-26",
            sessionSeed = 1,
        )
        assertEquals(day1A.map { it.id }, day1B.map { it.id })
        assertNotEquals(day1A.map { it.id }, day2.map { it.id })
    }

    @Test
    fun franchiseHubCardsReuseWatchOrderUniverses() {
        val cards = XperienceHubRepository.franchiseHubCards()
        assertTrue(cards.isNotEmpty())
        assertEquals("universe:marvel-cinematic-universe", cards.first().id)
        assertEquals("Marvel Cinematic Universe", cards.first().title)
        assertTrue(cards.first().posterUrls.isNotEmpty())
    }

    @Test
    fun streamingProviderHubCardsContainAllSevenProvidersWithOfficialGifs() {
        val cards = XperienceHubRepository.streamingProviderHubCards()
        assertEquals(
            listOf(
                "provider:netflix",
                "provider:appletv",
                "provider:prime",
                "provider:paramount",
                "provider:disney",
                "provider:max",
                "provider:hulu",
            ),
            cards.map { it.id },
        )
        assertTrue(cards.all { !it.gifUrl.isNullOrBlank() && !it.logoUrl.isNullOrBlank() && it.hasEmbeddedTitle })
    }

    @Test
    fun categoryHubCardsUseAnimatedClipsWithOverlayTitles() {
        val movieCats = XperienceHubRepository.categoryHubCards(com.rajatsolankii.vortex.features.home.HomeContentMode.Movies)
        val animeCats = XperienceHubRepository.categoryHubCards(com.rajatsolankii.vortex.features.home.HomeContentMode.Anime)
        val allCats = movieCats + animeCats
        assertTrue(allCats.isNotEmpty())
        assertTrue(allCats.all { !it.gifUrl.isNullOrBlank() && !it.hasEmbeddedTitle })
        assertTrue(allCats.none { it.gifUrl.orEmpty().contains("ImKaptain/nuvio-assets") })
    }

    @Test
    fun animeStreamingProviderHubCardsAllHaveOfficialAnimatedGifs() {
        val animeProviders = XperienceHubRepository.animeStreamingProviderHubCards()
        assertTrue(animeProviders.size >= 6)
        assertEquals("provider:anime:crunchyroll", animeProviders.first().id)
        assertTrue(animeProviders.all { !it.gifUrl.isNullOrBlank() && !it.logoUrl.isNullOrBlank() && it.hasEmbeddedTitle })
    }

    @Test
    fun aniListPlatformFilteringMatchesSitesAndReturnsAniListIdsOnly() {
        val entries = listOf(
            XperienceHubRepository.AniListPlatformEntry(
                preview = MetaPreview(id = "anilist:1", type = "series", name = "Attack on Titan"),
                sitesLower = setOf("crunchyroll", "hulu"),
                isMovie = false,
                score = 88,
            ),
            XperienceHubRepository.AniListPlatformEntry(
                preview = MetaPreview(id = "anilist:2", type = "movie", name = "Spirited Away"),
                sitesLower = setOf("max"),
                isMovie = true,
                score = 90,
            ),
        )
        val crunchyTv = XperienceHubRepository.filterAniListPlatformItems(entries, listOf("Crunchyroll"), isMovie = false)
        assertEquals(listOf("anilist:1"), crunchyTv.map { it.id })
        val maxMovies = XperienceHubRepository.filterAniListPlatformItems(entries, listOf("Max", "HBO Max"), isMovie = true)
        assertEquals(listOf("anilist:2"), maxMovies.map { it.id })
        assertTrue(XperienceHubRepository.filterAniListPlatformItems(entries, listOf("Disney Plus"), isMovie = false).isEmpty())
    }

    @Test
    fun artworkEffectDefaultsAndSpeedIntensityOrderAreConsistent() {
        val defaults = XperienceSettingsState()
        assertFalse(defaults.hubAnimationsEnabled)
        assertFalse(defaults.canvasProvidersEnabled)
        assertFalse(defaults.canvasUniversesEnabled)
        assertFalse(defaults.canvasCategoriesEnabled)
        assertFalse(defaults.canvasContinueWatchingEnabled)
        assertFalse(defaults.canvasArtworkEnabled)
        assertFalse(defaults.canvasCollectionsEnabled)
        assertEquals(XperienceArtworkEffect.STATIC, defaults.artworkEffect)
        assertEquals(XperienceEffectSpeed.NORMAL, defaults.artworkEffectSpeed)
        assertEquals(XperienceEffectIntensity.NORMAL, defaults.artworkEffectIntensity)
        assertTrue(XperienceEffectSpeed.SLOW.shimmerDurationMs > XperienceEffectSpeed.NORMAL.shimmerDurationMs)
        assertTrue(XperienceEffectSpeed.NORMAL.shimmerDurationMs > XperienceEffectSpeed.FAST.shimmerDurationMs)
        assertTrue(XperienceEffectIntensity.SUBTLE.shineAlpha < XperienceEffectIntensity.NORMAL.shineAlpha)
        assertTrue(XperienceEffectIntensity.NORMAL.shineAlpha < XperienceEffectIntensity.BRIGHT.shineAlpha)
    }
}
