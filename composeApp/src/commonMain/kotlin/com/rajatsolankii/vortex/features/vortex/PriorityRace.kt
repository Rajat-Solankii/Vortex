package com.rajatsolankii.vortex.features.vortex

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs [attempt] for each of [candidates] as a staggered race and returns the first non-null
 * result.
 *
 * Candidate `i` starts [staggerMs] after candidate `i - 1`, or straight away once every candidate
 * started so far has failed, so the highest-priority source gets a head start but a slow one
 * never blocks the rest. Remaining attempts are cancelled as soon as one succeeds.
 */
internal suspend fun <T : Any> raceInPriorityOrder(
    candidates: List<String>,
    staggerMs: Long,
    /** Head start for the first candidate only (e.g. the source that played last time). */
    leadHeadStartMs: Long = staggerMs,
    attempt: suspend (String) -> T?,
): T? {
    if (candidates.isEmpty()) return null
    return coroutineScope {
        val results = Channel<T>(Channel.UNLIMITED)
        val failures = Channel<Unit>(Channel.UNLIMITED)
        val jobs = mutableListOf<Job>()
        val runner = launch {
            // Attempts started and not yet known to have failed (only touched here).
            var running = 0
            for ((index, candidate) in candidates.withIndex()) {
                running++
                jobs += launch {
                    val value = runCatching { attempt(candidate) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrNull()
                    if (value != null) results.trySend(value) else failures.trySend(Unit)
                }
                if (index < candidates.lastIndex) {
                    val waitMs = if (index == 0) leadHeadStartMs else staggerMs
                    if (waitMs > 0L) {
                        // Wait the stagger, but start the next one early if all running attempts failed.
                        withTimeoutOrNull(waitMs) {
                            while (running > 0) {
                                failures.receive()
                                running--
                            }
                        }
                    }
                }
            }
            jobs.forEach { it.join() }
            results.close()
        }
        val winner = results.receiveCatching().getOrNull()
        runner.cancel()
        jobs.forEach { it.cancel() }
        winner
    }
}

/**
 * Start cheap HTTP requests and two web players together. A third worker joins only on
 * slow starts. Each worker takes another candidate immediately on failure. Android also
 * restricts actual WebViews to one on low-memory devices.
 */
internal suspend fun racePlayerSources(
    sources: List<VortexEmbedSource>,
    attempt: suspend (source: VortexEmbedSource, http: Boolean) -> VortexExtractedMedia?,
): VortexExtractedMedia? = coroutineScope {
    val results = Channel<VortexExtractedMedia>(capacity = 1)
    val queue = Channel<VortexEmbedSource>(Channel.UNLIMITED)
    sources.forEach { queue.trySend(it) }
    queue.close()
    val jobs = sources.filter { it.server.fetchStrategy.triesHttp }.map { source ->
        launch { attempt(source, true)?.let { results.trySend(it) } }
    }.toMutableList()
    val drained = CompletableDeferred<Unit>()
    repeat(minOf(3, sources.size)) { worker ->
        jobs += launch {
            if (worker == 2 && withTimeoutOrNull(400L) { drained.await() } != null) return@launch
            for (source in queue) {
                val media = attempt(source, false) ?: continue
                results.trySend(media)
                break
            }
            drained.complete(Unit)
        }
    }
    launch {
        jobs.joinAll()
        results.close()
    }
    val first = results.receiveCatching().getOrNull()
    jobs.forEach { it.cancel() }
    first
}

/** Bound recovery work and reject aliases of media that already failed in the player. */
internal suspend fun raceAnimeBackups(
    candidates: List<String>,
    failedMedia: Set<String>,
    resolve: suspend (String) -> VortexExtractedMedia?,
): VortexExtractedMedia? = withTimeoutOrNull(12_000L) {
    coroutineScope {
        val queue = Channel<String>(Channel.UNLIMITED)
        candidates.distinct().forEach { queue.trySend(it) }
        queue.close()
        val results = Channel<VortexExtractedMedia>(1)
        val workers = List(minOf(3, candidates.size)) {
            launch {
                for (candidate in queue) {
                    val media = withTimeoutOrNull(5_000L) { resolve(candidate) } ?: continue
                    if (media.url.isBlank() || media.url in failedMedia) continue
                    results.trySend(media)
                    break
                }
            }
        }
        launch {
            workers.joinAll()
            results.close()
        }
        val winner = results.receiveCatching().getOrNull()
        workers.forEach { it.cancel() }
        winner
    }
}
