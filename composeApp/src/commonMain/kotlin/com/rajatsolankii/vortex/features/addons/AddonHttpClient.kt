package com.rajatsolankii.vortex.features.addons

import com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon

internal suspend fun fetchAddonResponseText(
    url: String,
    forceRefresh: Boolean = false,
): String =
    when {
        // The built-in Vortex source is answered locally from the Vortex API; its catalogs are
        // cached for 12 hours, and a failed refresh falls back to the last good copy.
        VortexBuiltinAddon.handles(url) -> if (CatalogDiskCache.isCacheable(url)) {
            val cached = CatalogDiskCache.get(url)
            if (!forceRefresh && cached != null && CatalogDiskCache.isFresh(cached)) {
                cached.second
            } else {
                try {
                    VortexBuiltinAddon.respond(url).also { body -> CatalogDiskCache.put(url, body) }
                } catch (error: kotlin.coroutines.cancellation.CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    cached?.second ?: throw error
                }
            }
        } else {
            VortexBuiltinAddon.respond(url)
        }
        forceRefresh -> httpGetTextWithHeaders(
            url = url,
            headers = mapOf("Cache-Control" to "no-cache"),
        )
        else -> httpGetText(url)
    }
