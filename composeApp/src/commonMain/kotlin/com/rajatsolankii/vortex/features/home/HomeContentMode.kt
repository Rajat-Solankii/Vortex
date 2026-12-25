package com.rajatsolankii.vortex.features.home

import com.rajatsolankii.vortex.core.storage.ProfileScopedKey
import com.rajatsolankii.vortex.features.catalog.CatalogTarget
import com.rajatsolankii.vortex.features.taste.TasteStorage
import com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend
import com.rajatsolankii.vortex.features.vortex.AnilumosAnimeBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Movies / Series / Anime switch on Home. Anime is a section of its own: its rows,
 * Discover and calendar come from AniList, while Movies and Series come from TMDB.
 */
enum class HomeContentMode(val key: String) {
    Movies("movies"),
    Series("series"),
    Anime("anime"),
    Manga("manga"),
    ;

    val isAnime: Boolean get() = this == Anime
    val isManga: Boolean get() = this == Manga

    /** The catalog content type Discover and genre rows use for this mode. */
    val catalogType: String
        get() = when (this) {
            Movies -> "movie"
            Series -> "series"
            Anime -> "anime"
            Manga -> "manga"
        }

    companion object {
        fun fromKey(key: String?): HomeContentMode = entries.firstOrNull { it.key == key } ?: Movies
    }
}

object HomeContentModeRepository {
    private const val MODE_KEY = "home_content_mode"
    private var loadedForProfile: Int? = null
    private val _mode = MutableStateFlow(HomeContentMode.Movies)
    val mode: StateFlow<HomeContentMode> = _mode.asStateFlow()

    fun ensureLoaded() {
        val profileId = com.rajatsolankii.vortex.features.profiles.ProfileRepository.activeProfileId
        if (loadedForProfile == profileId) return
        loadedForProfile = profileId
        _mode.value = HomeContentMode.fromKey(TasteStorage.load(ProfileScopedKey.of(MODE_KEY, profileId)))
    }

    fun setMode(mode: HomeContentMode) {
        ensureLoaded()
        if (_mode.value == mode) return
        _mode.value = mode
        TasteStorage.save(ProfileScopedKey.of(MODE_KEY), mode.key)
    }
}

/** Which mode a Home row belongs to, from its settings key `addonId:type:catalogId`. */
internal fun homeModeForCatalogKey(key: String): HomeContentMode? {
    val parts = key.split(':')
    if (parts.size < 3) return null
    val type = parts[parts.size - 2]
    val catalogId = parts.last()
    return homeModeFor(type, catalogId)
}

internal fun homeModeFor(type: String, catalogId: String): HomeContentMode? = when {
    type == "manga" || catalogId.startsWith("vortex.manga") -> HomeContentMode.Manga
    type == "anime" || catalogId == "vortex.anime" || catalogId.startsWith("vortex.anime_") -> HomeContentMode.Anime
    type == "movie" -> HomeContentMode.Movies
    type == "series" -> HomeContentMode.Series
    else -> null
}

internal fun HomeCatalogSection.catalogIdOrNull(): String? = (target as? CatalogTarget.Addon)?.catalogId

internal fun MetaPreview.homeMode(): HomeContentMode = when {
    type == "manga" || MangaDiscoveryBackend.isAnilistMangaId(id) -> HomeContentMode.Manga
    AnilumosAnimeBackend.isAnilistId(id) -> HomeContentMode.Anime
    type == "series" -> HomeContentMode.Series
    else -> HomeContentMode.Movies
}

/** The row title without the " - Movies" type suffix, which the mode switch already says. */
internal fun HomeCatalogSection.modeTitle(): String {
    val label = target.contentType.displayLabel()
    return title.removeSuffix(" - $label").trim().ifBlank { title }
}
