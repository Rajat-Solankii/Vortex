package com.rajatsolankii.vortex.features.mood

import com.rajatsolankii.vortex.features.taste.TasteAnime
import com.rajatsolankii.vortex.features.taste.TastePick
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MoodDiscoveryTest {
    private fun card(id: String, title: String = id) = MoodDiscoveryCard(
        id = id,
        type = "series",
        title = title,
        poster = "https://img.example.com/$id.jpg",
        isAnime = true,
    )

    @Test
    fun moodPolicyExcludesConflictingGenresAndUnreleasedShows() {
        assertTrue(MoodPolicy.matchesAnime(listOf("Slice of Life", "Comedy"), "FINISHED", "Slice of Life"))
        assertFalse(MoodPolicy.matchesAnime(listOf("Slice of Life", "Horror"), "FINISHED", "Slice of Life"))
        assertFalse(MoodPolicy.matchesAnime(listOf("Slice of Life", "Action"), "RELEASING", "Slice of Life"))
        assertFalse(MoodPolicy.matchesAnime(listOf("Romance", "Drama"), "NOT_YET_RELEASED", "Romance"))
        assertFalse(MoodPolicy.matchesAnime(listOf("Comedy", "Thriller"), "FINISHED", "Comedy"))
        assertEquals("27,53", MoodPolicy.excludedTmdbGenres("mood:romance", isSeries = false))
    }

    @Test
    fun deckCyclesPoolWithoutImmediateRepeatsAndSkipsWatchedWhenPossible() = runTest {
        val pool = listOf(card("a"), card("b"), card("c"), card("d"))
        val deck = MoodDiscoveryDeck(
            fetchPage = { page -> if (page == 1) pool else emptyList() },
            pageCount = 1,
            random = Random(42),
            skip = { it.id == "a" },
        )

        val firstCycle = listOfNotNull(deck.draw(), deck.draw(), deck.draw())
        assertEquals(setOf("b", "c", "d"), firstCycle.map { it.id }.toSet())
        // Next cycle must not repeat the card just dealt immediately.
        val next = deck.draw()
        assertNotEquals(firstCycle.last().id, next?.id)
    }

    @Test
    fun deckFallsBackToSkippedItemsIfEveryItemIsWatched() = runTest {
        val pool = listOf(card("a"), card("b"))
        val deck = MoodDiscoveryDeck(
            fetchPage = { pool },
            pageCount = 1,
            random = Random(7),
            skip = { true },
        )
        assertTrue(deck.draw()?.id in setOf("a", "b"))
    }

    @Test
    fun deckPrioritizesFirstPageWhenRequested() = runTest {
        val requestedPages = mutableListOf<Int>()
        val deck = MoodDiscoveryDeck(
            fetchPage = { page ->
                requestedPages += page
                listOf(card("p${page}_a"))
            },
            pageCount = 5,
            random = Random(1),
            prioritizeFirstPage = true,
        )
        assertEquals("p1_a", deck.draw()?.id)
        assertEquals(1, requestedPages.first())
    }

    @Test
    fun blendTasteCardsPrioritizesTasteDeduplicatesAndExcludes() {
        val taste = listOf(card("t1"), card("t2"), card("picked"))
        val fallback = listOf(card("t2"), card("f1"), card("picked"), card("f2"))
        val merged = MoodDiscoveryRepository.blendTasteCards(
            tasteCards = taste,
            fallbackCards = fallback,
            excludedIds = setOf("picked"),
        )
        assertEquals(listOf("t1", "t2", "f1", "f2"), merged.map { it.id })
    }

    @Test
    fun tasteAnimeScoresRecommendationsAndFindsTopGenres() {
        val picks = listOf(
            TastePick(tmdbId = 1, type = "anime", name = "A", genres = listOf("Action", "Fantasy")),
            TastePick(tmdbId = 2, type = "anime", name = "B", genres = listOf("Action", "Adventure")),
        )
        assertEquals(listOf("Action", "Fantasy"), TasteAnime.topGenresFromPicks(picks, limit = 2))

        fun media(id: Int, score: Int, genres: List<String>, status: String = "FINISHED") = buildJsonObject {
            put("id", id)
            put("averageScore", score)
            put("status", status)
            put("genres", buildJsonArray { genres.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }

        val ranked = TasteAnime.scoreAnimeRecommendations(
            recommendationLists = listOf(
                listOf(media(10, 80, listOf("Action")), media(1, 95, listOf("Action")), media(20, 75, listOf("Drama"))),
                listOf(media(20, 75, listOf("Drama")), media(30, 90, listOf("Fantasy"), status = "NOT_YET_RELEASED")),
            ),
            pickedIds = setOf(1),
            preferredGenres = setOf("Action", "Fantasy"),
        )
        // 1 is already picked, 30 is unreleased, 20 was recommended by both picks so it outranks 10.
        assertEquals(listOf(20, 10), ranked.mapNotNull { (it["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() })
    }

    @Test
    fun deckPushBackPreservesExactForwardSequenceAfterUndo() = runTest {
        val pool = listOf(card("a"), card("b"), card("c"), card("d"))
        val deck = MoodDiscoveryDeck(
            fetchPage = { page -> if (page == 1) pool else emptyList() },
            pageCount = 1,
            random = Random(123),
        )
        val first = deck.draw()!!
        val second = deck.draw()!!
        val third = deck.draw()!!
        val fourth = deck.draw()!!

        // Simulate two consecutive Undo steps: 4 -> 3 -> 2.
        deck.pushBack(fourth)
        assertEquals(fourth.id, deck.peekOrRefill()?.id)
        deck.pushBack(third)
        assertEquals(third.id, deck.peekOrRefill()?.id)

        // Stepping forward again must replay exact same slides (3, then 4) — not skip ahead.
        assertEquals(third.id, deck.draw()?.id)
        assertEquals(fourth.id, deck.peekOrRefill()?.id)
        assertEquals(fourth.id, deck.draw()?.id)
        // Sanity check original sequence wasn't lost.
        assertTrue(setOf(first.id, second.id, third.id, fourth.id).size == 4)
    }
}
