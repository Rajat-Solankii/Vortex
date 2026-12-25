package com.rajatsolankii.vortex.features.mood

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/**
 * Shuffled draw pile adapted from Vortex Anime's `RandomAnimeDeck`:
 * - Fetches only 1 page at a time to keep data usage minimal.
 * - Never deals the same title twice until the entire pool has been cycled.
 * - Skips already-started/watched items unless that would leave a page empty.
 * - Exposes [upNext] so the screen can render the card behind & preload only that one poster.
 * - Supports lossless [pushBack] so Undo restores the exact previous forward sequence.
 */
class MoodDiscoveryDeck(
    private val fetchPage: suspend (page: Int) -> List<MoodDiscoveryCard>,
    pageCount: Int,
    private val random: Random = Random.Default,
    private val skip: (MoodDiscoveryCard) -> Boolean = { false },
    private val sparsePages: Boolean = false,
    private val prioritizeFirstPage: Boolean = false,
) {
    private val lock = Mutex()
    private val undoLock = SynchronizedObject()
    private var pageCount = pageCount.coerceAtLeast(1)
    private val dealtPages = mutableSetOf<Int>()
    private val shownIds = mutableSetOf<String>()
    private val pile = ArrayDeque<MoodDiscoveryCard>()
    private val pendingUndo = ArrayDeque<MoodDiscoveryCard>()
    private var lastDealtId: String? = null

    /** The next card in the pile, for rendering the underneath stack card & single-image preload. */
    val upNext: MoodDiscoveryCard?
        get() = synchronized(undoLock) { pendingUndo.firstOrNull() } ?: pile.firstOrNull()

    /** Puts a card displaced by Undo back at the exact front of the draw queue. */
    fun pushBack(card: MoodDiscoveryCard) {
        synchronized(undoLock) {
            if (pendingUndo.firstOrNull()?.id != card.id) {
                pendingUndo.addFirst(card)
            }
        }
    }

    suspend fun draw(): MoodDiscoveryCard? = lock.withLock {
        synchronized(undoLock) { pendingUndo.removeFirstOrNull() }?.let { card ->
            lastDealtId = card.id
            return@withLock card
        }
        val maxAttempts = if (sparsePages) pageCount.coerceAtMost(8) else MAX_FETCHES_PER_DRAW
        repeat(maxAttempts) {
            if (pile.isEmpty()) refill()
            pile.removeFirstOrNull()?.let { card ->
                shownIds += card.id
                lastDealtId = card.id
                return@withLock card
            }
        }
        null
    }

    suspend fun peekOrRefill(): MoodDiscoveryCard? = lock.withLock {
        synchronized(undoLock) { pendingUndo.firstOrNull() }?.let { return@withLock it }
        if (pile.isEmpty()) refill()
        pile.firstOrNull()
    }

    private suspend fun refill() {
        if (dealtPages.size >= pageCount) {
            dealtPages.clear()
            shownIds.clear()
        }
        val remaining = (1..pageCount).filterNot { it in dealtPages }
        val page = if (prioritizeFirstPage && 1 !in dealtPages) 1 else remaining.random(random)
        val items = fetchPage(page)
        if (items.isEmpty()) {
            if (sparsePages) {
                dealtPages += page
            } else {
                pageCount = (page - 1).coerceAtLeast(1)
                dealtPages.removeAll { it > pageCount }
                if (page == 1) dealtPages += page
            }
            return
        }
        dealtPages += page
        val fresh = items.filterNot { it.id in shownIds }
        val eligible = fresh.filterNot(skip)
        val wanted = eligible.ifEmpty { fresh }.ifEmpty { items }
        pile.addAll(wanted.shuffled(random))
        if (pile.size > 1 && pile.first().id == lastDealtId) {
            pile.addLast(pile.removeFirst())
        }
    }

    private companion object {
        const val MAX_FETCHES_PER_DRAW = 4
    }
}
