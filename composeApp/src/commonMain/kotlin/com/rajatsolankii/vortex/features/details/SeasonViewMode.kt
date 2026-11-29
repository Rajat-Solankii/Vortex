package com.rajatsolankii.vortex.features.details

/** How the season picker is laid out (same options as the website). */
enum class SeasonViewMode {
    Posters,
    List,
    Text,
    Numbers,
    ;

    fun toggled(): SeasonViewMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun parse(raw: String?): SeasonViewMode? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }

        fun persist(mode: SeasonViewMode): String = mode.name.lowercase()
    }
}

/** How a season's episodes are laid out (same options as the website). */
enum class EpisodeLayoutMode {
    Cards,
    List,
    Text,
    Numbers,
    ;

    companion object {
        private const val KEY = "episode_layout_mode"

        fun load(): EpisodeLayoutMode =
            SeasonViewModeStorage.loadRaw(KEY)
                ?.let { raw -> entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } }
                ?: Cards

        fun save(mode: EpisodeLayoutMode) = SeasonViewModeStorage.saveRaw(KEY, mode.name.lowercase())
    }
}

internal expect object SeasonViewModeStorage {
    fun load(): SeasonViewMode?
    fun save(mode: SeasonViewMode)
    fun loadRaw(key: String): String?
    fun saveRaw(key: String, value: String)
}
