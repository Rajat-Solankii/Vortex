package com.rajatsolankii.vortex.features.addons

import com.rajatsolankii.vortex.core.time.CalendarMath
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** Raw file storage for cached catalog responses. */
internal expect object CatalogDiskStore {
    fun read(name: String): String?
    fun write(name: String, value: String)
}

/**
 * Keeps built-in catalog and metadata responses on disk so Home and Details open
 * instantly and avoid refetching on every launch. When a refresh fails, the last good copy is used.
 */
internal object CatalogDiskCache {
    const val TTL_MS: Long = 12L * 60 * 60 * 1000
    const val META_TTL_MS: Long = 6L * 60 * 60 * 1000

    private val lock = SynchronizedObject()
    private val memory = HashMap<String, Pair<Long, String>>()

    /** Catalog and metadata requests worth caching (excludes live search). */
    fun isCacheable(url: String): Boolean =
        ("/catalog/" in url || "/meta/" in url) &&
            "search=" !in url &&
            "vortex.search" !in url

    private fun ttlFor(url: String): Long = if ("/meta/" in url) META_TTL_MS else TTL_MS

    private fun fileName(url: String): String {
        var h1 = 1125899906842597L
        url.forEach { h1 = 31 * h1 + it.code }
        return "c_${h1.toULong().toString(16)}_${url.length}.json"
    }

    /** The cached body and when it was saved, from memory or disk. */
    fun get(url: String): Pair<Long, String>? {
        synchronized(lock) { memory[url]?.let { return it } }
        val raw = runCatching { CatalogDiskStore.read(fileName(url)) }.getOrNull() ?: return null
        val savedAt = raw.substringBefore('\n').toLongOrNull() ?: return null
        val entry = savedAt to raw.substringAfter('\n')
        synchronized(lock) { memory[url] = entry }
        return entry
    }

    fun isFresh(entry: Pair<Long, String>, url: String = ""): Boolean =
        CalendarMath.nowMillis() - entry.first < ttlFor(url)

    fun put(url: String, body: String) {
        // Only keep answers that actually have titles or metadata in them.
        if ("\"metas\":[]" in body.replace(" ", "")) return
        val now = CalendarMath.nowMillis()
        synchronized(lock) { memory[url] = now to body }
        runCatching { CatalogDiskStore.write(fileName(url), "$now\n$body") }
    }
}
