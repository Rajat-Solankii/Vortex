package com.rajatsolankii.vortex.features.library

import com.rajatsolankii.vortex.features.tracking.TrackingLibrarySorter
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibraryProviderOrdersTest {
    private val firstKey = "mdblist:list:7"
    private val secondKey = "mdblist:list:8"
    private val items = listOf(
        LibraryItem("1", "movie", "Zulu", savedAtEpochMs = 0),
        LibraryItem("1", "series", "Alpha", savedAtEpochMs = 0),
        LibraryItem("2", "movie", "Bravo", savedAtEpochMs = 0),
    )
    private val keys = items.map(::libraryDisplayItemKey)

    @Test
    fun `title and provider sorts do not request remote added orders`() = runTest {
        val sorter = object : TrackingLibrarySorter {
            override fun observeAddedOrder(listKey: String, descending: Boolean) = error("Unexpected request")
        }
        for (option in listOf(LibrarySortOption.DEFAULT, LibrarySortOption.TITLE_ASC, LibrarySortOption.TITLE_DESC)) {
            assertEquals(LibraryProviderOrders(), observeLibraryProviderOrders(sorter, listOf(firstKey), option).first())
        }
        assertEquals(LibraryProviderOrders(), observeLibraryProviderOrders(sorter, emptyList(), LibrarySortOption.ADDED_DESC).first())
    }

    @Test
    fun `active orders update when the provider refreshes its cache`() = runTest {
        val keysFlow = MutableStateFlow<List<String>?>(keys)
        val sorter = object : TrackingLibrarySorter {
            override fun observeAddedOrder(listKey: String, descending: Boolean) = keysFlow
        }
        val seen = mutableListOf<LibraryProviderOrders>()
        backgroundScope.launch {
            observeLibraryProviderOrders(sorter, listOf(firstKey), LibrarySortOption.ADDED_ASC).collect { seen += it }
        }
        runCurrent()
        assertEquals(0, seen.last().ranks[firstKey]?.get(keys.first()))
        keysFlow.value = keys.reversed()
        runCurrent()
        assertEquals(2, seen.last().ranks[firstKey]?.get(keys.first()))
        keysFlow.value = null
        runCurrent()
        assertTrue(seen.last().ranks.isEmpty())
    }

    @Test
    fun `failed requests clear cached display ranks and signal fallback`() = runTest {
        val sorter = object : TrackingLibrarySorter {
            override fun observeAddedOrder(listKey: String, descending: Boolean) = flow {
                emit(keys)
                throw IllegalStateException("Unavailable")
            }
        }
        val failed = observeLibraryProviderOrders(sorter, listOf(firstKey), LibrarySortOption.ADDED_DESC).first { it.failed }
        assertTrue(failed.ranks.isEmpty())
    }

    @Test
    fun `changing sort cancels pending requests without reporting failure`() = runTest {
        var cancelled = false
        val sorter = object : TrackingLibrarySorter {
            override fun observeAddedOrder(listKey: String, descending: Boolean) = flow<List<String>?> {
                try { awaitCancellation() } finally { cancelled = true }
            }
        }
        val option = MutableStateFlow(LibrarySortOption.ADDED_DESC)
        val seen = mutableListOf<LibraryProviderOrders>()
        backgroundScope.launch {
            option.flatMapLatest { observeLibraryProviderOrders(sorter, listOf(firstKey), it) }.collect { seen += it }
        }
        runCurrent()
        option.value = LibrarySortOption.TITLE_ASC
        runCurrent()
        assertTrue(cancelled)
        assertFalse(seen.any { it.failed })
        assertEquals(LibraryProviderOrders(), seen.last())
    }
}
