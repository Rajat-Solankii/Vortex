package com.rajatsolankii.vortex.features.vortex

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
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
