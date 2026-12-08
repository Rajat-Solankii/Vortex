package com.rajatsolankii.vortex.features.addons

import com.rajatsolankii.vortex.core.time.CalendarMath

/** Raw file storage for cached catalog responses. */
internal expect object CatalogDiskStore {
    fun read(name: String): String?
    fun write(name: String, value: String)
}

/**
 * Keeps built-in catalog responses (Home rows, Discover pages) on disk for [TTL_MS], so Home opens
 * instantly and only refreshes twice a day. When a refresh fails, the last good copy is used.
 */
internal object CatalogDiskCache {
    const val TTL_MS: Long = 12L * 60 * 60 * 1000

    private val memory = HashMap<String, Pair<Long, String>>()

    /** Catalog requests worth caching: not search, not the per-viewer For You row. */
    fun isCacheable(url: String): Boolean =
        "/catalog/" in url &&
            "search=" !in url &&
            "vortex.for_you" !in url &&
            "vortex.search" !in url

    private fun fileName(url: String): String {
        var h1 = 1125899906842597L
        url.forEach { h1 = 31 * h1 + it.code }
        return "c_${h1.toULong().toString(16)}_${url.length}.json"
    }

    /** The cached body and when it was saved, from memory or disk. */
    fun get(url: String): Pair<Long, String>? {
        memory[url]?.let { return it }
        val raw = runCatching { CatalogDiskStore.read(fileName(url)) }.getOrNull() ?: return null
        val savedAt = raw.substringBefore('\n').toLongOrNull() ?: return null
        val entry = savedAt to raw.substringAfter('\n')
        memory[url] = entry
        return entry
    }

    fun isFresh(entry: Pair<Long, String>): Boolean = CalendarMath.nowMillis() - entry.first < TTL_MS

    fun put(url: String, body: String) {
        // Only keep answers that actually have titles in them.
        if ("\"metas\":[]" in body.replace(" ", "")) return
        val now = CalendarMath.nowMillis()
        memory[url] = now to body
        runCatching { CatalogDiskStore.write(fileName(url), "$now\n$body") }
    }
}
