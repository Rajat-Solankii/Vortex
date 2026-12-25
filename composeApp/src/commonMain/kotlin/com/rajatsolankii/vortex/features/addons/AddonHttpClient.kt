package com.rajatsolankii.vortex.features.addons

import com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon

internal fun addonCatalogDiskCacheKey(url: String): String =
    if ("vortex.for_you" in url) {
        val taste = com.rajatsolankii.vortex.features.taste.TasteRepository.snapshot()
        "$url#p${com.rajatsolankii.vortex.features.profiles.ProfileRepository.activeProfileId}:${taste.picksSignature}"
    } else {
        url
    }

/**
 * Returns a cached catalog response body from memory or disk (even if stale) without
 * hitting the network, so Home can render immediately on app launch while refreshing.
 */
internal fun peekCachedAddonResponseText(url: String): String? {
    if (!VortexBuiltinAddon.handles(url) || !CatalogDiskCache.isCacheable(url)) return null
    return CatalogDiskCache.get(addonCatalogDiskCacheKey(url))?.second
}

internal suspend fun fetchAddonResponseText(
    url: String,
    forceRefresh: Boolean = false,
): String =
    when {
        // The built-in Vortex source is answered locally from the Vortex API; its catalogs (12h)
        // and metadata (6h) are cached on disk, and a failed refresh falls back to the last good copy.
        VortexBuiltinAddon.handles(url) -> if (CatalogDiskCache.isCacheable(url)) {
            val cacheKey = addonCatalogDiskCacheKey(url)
            val cached = CatalogDiskCache.get(cacheKey)
            if (!forceRefresh && cached != null && CatalogDiskCache.isFresh(cached, url)) {
                cached.second
            } else {
                try {
                    VortexBuiltinAddon.respond(url).also { body -> CatalogDiskCache.put(cacheKey, body) }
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
