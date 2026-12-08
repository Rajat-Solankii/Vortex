package com.rajatsolankii.vortex.features.catalog

import com.rajatsolankii.vortex.features.library.LibraryItem
import com.rajatsolankii.vortex.features.library.LibrarySection
import com.rajatsolankii.vortex.features.library.LibrarySortOption
import com.rajatsolankii.vortex.features.library.LibrarySourceMode
import com.rajatsolankii.vortex.features.library.LibraryUiState
import com.rajatsolankii.vortex.features.library.LibraryProviderOrders
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryCatalogStateTest {
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

    @Test
    fun `open catalog updates after removal including the last item`() = runBlocking {
        val first = item("first")
        val second = item("second")
        val library = MutableStateFlow(state(listOf(first, second)))
        val emissions = mutableListOf<CatalogUiState>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            library.libraryCatalogStates(target()).collect { emissions.add(it) }
        }
        try {
            assertEquals(listOf("first", "second"), emissions.last().items.map { it.id })

            library.value = state(listOf(second))
            yield()
            assertEquals(listOf("second"), emissions.last().items.map { it.id })

            library.value = LibraryUiState(isLoaded = true)
            yield()
            assertTrue(emissions.last().items.isEmpty())
            assertFalse(emissions.last().isLoading)
            assertFalse(emissions.last().canLoadMore)
            assertEquals(3, emissions.size)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun `catalog follows library loading and recovery without reopening`() = runBlocking {
        val library = MutableStateFlow(LibraryUiState(isLoading = true))
        val emissions = mutableListOf<CatalogUiState>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            library.libraryCatalogStates(target()).collect { emissions.add(it) }
        }
        try {
            assertTrue(emissions.last().isLoading)

            library.value = LibraryUiState(errorMessage = "Unable to load library")
            yield()
            assertFalse(emissions.last().isLoading)
            assertEquals("Unable to load library", emissions.last().errorMessage)

            library.value = state(listOf(item("recovered")))
            yield()
            assertEquals(listOf("recovered"), emissions.last().items.map { it.id })
            assertNull(emissions.last().errorMessage)
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun target(sectionType: String = "movie") = CatalogTarget.Library(
        contentType = "movie",
        sectionType = sectionType,
        sortOption = LibrarySortOption.TITLE_ASC,
    )

    private fun item(id: String) = LibraryItem(
        id = id,
        type = "movie",
        name = id,
        savedAtEpochMs = 1L,
    )

    private fun state(items: List<LibraryItem>, sectionType: String = "movie") = LibraryUiState(
        items = items,
        sections = listOf(LibrarySection(sectionType, "Library", items)),
        isLoaded = true,
    )
}
