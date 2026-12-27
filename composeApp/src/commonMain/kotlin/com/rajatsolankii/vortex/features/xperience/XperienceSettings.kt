package com.rajatsolankii.vortex.features.xperience

import com.rajatsolankii.vortex.core.storage.ProfileScopedKey
import com.rajatsolankii.vortex.core.time.SimpleDate
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.profiles.ProfileRepository
import com.rajatsolankii.vortex.features.taste.TasteStorage
import com.rajatsolankii.vortex.features.watching.application.WatchingState
import com.rajatsolankii.vortex.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random

@Serializable
enum class XperienceShuffleMode(val label: String, val description: String) {
    OFF("Off", "Keep default row order"),
    DAILY("Daily", "Rotate rows once per day"),
    WEEKLY("Weekly", "Rotate rows once per week"),
    ALWAYS("Always", "Shuffle rows on every app launch"),
}

@Serializable
enum class XperienceCoverStyle(val label: String) {
    COLLAGE("Poster Wall"),
    DUOTONE("Duotone Split"),
}

@Serializable
enum class XperienceArtworkEffect(val label: String, val description: String) {
    SHIMMER_SWEEP("Diagonal Shine", "Sleek diagonal light beam sweeping across artwork"),
    KEN_BURNS("Ken Burns Drift", "Slow cinematic zoom and horizontal pan"),
    SHIMMER_AND_DRIFT("Shine + Drift", "Diagonal light beam combined with Ken Burns drift"),
    PULSE_GLOW("Border Glow", "Soft breathing luminous edge glow around cards"),
    STATIC("Static", "No continuous artwork animation (keeps press bounce)"),
}

@Serializable
enum class XperienceEffectSpeed(
    val label: String,
    val shimmerDurationMs: Int,
    val driftDurationMs: Int,
) {
    SLOW("Slow", 6_500, 18_000),
    NORMAL("Normal", 4_000, 14_000),
    FAST("Fast", 2_400, 9_000),
}

@Serializable
enum class XperienceEffectIntensity(
    val label: String,
    val shineAlpha: Float,
    val glowAlpha: Float,
) {
    SUBTLE("Subtle", 0.14f, 0.25f),
    NORMAL("Normal", 0.26f, 0.48f),
    BRIGHT("Bright", 0.42f, 0.72f),
}

@Serializable
data class XperienceSettingsState(
    val hideWatched: Boolean = false,
    val shuffleMode: XperienceShuffleMode = XperienceShuffleMode.OFF,
    val dynamicCollectionCovers: Boolean = true,
    val dynamicCoverStyle: XperienceCoverStyle = XperienceCoverStyle.COLLAGE,
    val franchiseHubsEnabled: Boolean = true,
    val streamingHubsEnabled: Boolean = true,
    val categoryHubsEnabled: Boolean = true,
    val hubAnimationsEnabled: Boolean = false,
    val canvasProvidersEnabled: Boolean = false,
    val canvasUniversesEnabled: Boolean = false,
    val canvasCategoriesEnabled: Boolean = false,
    val canvasContinueWatchingEnabled: Boolean = false,
    val canvasArtworkEnabled: Boolean = false,
    val canvasCollectionsEnabled: Boolean = false,
    val artworkEffect: XperienceArtworkEffect = XperienceArtworkEffect.STATIC,
    val artworkEffectSpeed: XperienceEffectSpeed = XperienceEffectSpeed.NORMAL,
    val artworkEffectIntensity: XperienceEffectIntensity = XperienceEffectIntensity.NORMAL,
    val hideUnreleased: Boolean = false,
    val minRating: Double = 0.0,
    val excludedRegions: Set<String> = emptySet(),
    val animationsDefaultOffApplied: Boolean = false,
)

/**
 * Per-profile Xperience feature toggles. Each feature can be enabled or disabled independently
 * from Settings -> Xperience features.
 */
object XperienceSettings {
    private const val STORAGE_KEY = "xperience_settings_v1"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val REGION_OPTIONS: List<Pair<String, String>> = listOf(
        "korean" to "Korean (K-Dramas / Films)",
        "hindi" to "Hindi",
        "japanese" to "Japanese",
        "chinese" to "Chinese",
        "spanish" to "Spanish",
        "french" to "French",
        "turkish" to "Turkish",
    )

    val RATING_OPTIONS: List<Pair<Double, String>> = listOf(
        0.0 to "Off",
        5.0 to "5.0+",
        6.0 to "6.0+",
        7.0 to "7.0+",
        7.5 to "7.5+",
        8.0 to "8.0+",
    )

    private var loadedForProfile: Int? = null
    private val _state = MutableStateFlow(XperienceSettingsState())
    val state: StateFlow<XperienceSettingsState> = _state.asStateFlow()

    /** Per-process random seed used when [XperienceShuffleMode.ALWAYS] is selected. */
    val sessionSeed: Int = Random.nextInt()

    fun ensureLoaded() {
        val profileId = ProfileRepository.activeProfileId
        if (loadedForProfile == profileId) return
        loadedForProfile = profileId
        val raw = TasteStorage.load(ProfileScopedKey.of(STORAGE_KEY, profileId))
        _state.value = if (raw.isNullOrBlank()) {
            XperienceSettingsState(animationsDefaultOffApplied = true)
        } else {
            val decoded = runCatching { json.decodeFromString<XperienceSettingsState>(raw) }
                .getOrDefault(XperienceSettingsState())
            if (!decoded.animationsDefaultOffApplied) {
                // One-time migration: turn all animations off by default while keeping other user settings intact.
                decoded.copy(
                    hubAnimationsEnabled = false,
                    canvasProvidersEnabled = false,
                    canvasUniversesEnabled = false,
                    canvasCategoriesEnabled = false,
                    canvasContinueWatchingEnabled = false,
                    canvasArtworkEnabled = false,
                    canvasCollectionsEnabled = false,
                    artworkEffect = XperienceArtworkEffect.STATIC,
                    animationsDefaultOffApplied = true,
                ).also { migrated ->
                    TasteStorage.save(ProfileScopedKey.of(STORAGE_KEY, profileId), json.encodeToString(migrated))
                }
            } else {
                decoded
            }
        }
    }

    fun onProfileChanged() {
        loadedForProfile = null
        ensureLoaded()
    }

    fun snapshot(): XperienceSettingsState {
        ensureLoaded()
        return _state.value
    }

    private fun update(transform: (XperienceSettingsState) -> XperienceSettingsState) {
        ensureLoaded()
        val next = transform(_state.value)
        if (next == _state.value) return
        _state.value = next
        TasteStorage.save(ProfileScopedKey.of(STORAGE_KEY), json.encodeToString(next))
    }

    fun setHideWatched(enabled: Boolean) = update { it.copy(hideWatched = enabled) }
    fun setShuffleMode(mode: XperienceShuffleMode) = update { it.copy(shuffleMode = mode) }
    fun setDynamicCollectionCovers(enabled: Boolean) = update { it.copy(dynamicCollectionCovers = enabled) }
    fun setDynamicCoverStyle(style: XperienceCoverStyle) = update { it.copy(dynamicCoverStyle = style) }
    fun setFranchiseHubsEnabled(enabled: Boolean) = update { it.copy(franchiseHubsEnabled = enabled) }
    fun setStreamingHubsEnabled(enabled: Boolean) = update { it.copy(streamingHubsEnabled = enabled) }
    fun setCategoryHubsEnabled(enabled: Boolean) = update { it.copy(categoryHubsEnabled = enabled) }
    fun setHubAnimationsEnabled(enabled: Boolean) = update { it.copy(hubAnimationsEnabled = enabled) }
    fun setCanvasProvidersEnabled(enabled: Boolean) = update { it.copy(canvasProvidersEnabled = enabled) }
    fun setCanvasUniversesEnabled(enabled: Boolean) = update { it.copy(canvasUniversesEnabled = enabled) }
    fun setCanvasCategoriesEnabled(enabled: Boolean) = update { it.copy(canvasCategoriesEnabled = enabled) }
    fun setCanvasContinueWatchingEnabled(enabled: Boolean) = update { it.copy(canvasContinueWatchingEnabled = enabled) }
    fun setCanvasArtworkEnabled(enabled: Boolean) = update { it.copy(canvasArtworkEnabled = enabled) }
    fun setCanvasCollectionsEnabled(enabled: Boolean) = update { it.copy(canvasCollectionsEnabled = enabled) }
    fun setArtworkEffect(effect: XperienceArtworkEffect) = update { it.copy(artworkEffect = effect) }
    fun setArtworkEffectSpeed(speed: XperienceEffectSpeed) = update { it.copy(artworkEffectSpeed = speed) }
    fun setArtworkEffectIntensity(intensity: XperienceEffectIntensity) = update { it.copy(artworkEffectIntensity = intensity) }
    fun setHideUnreleased(enabled: Boolean) = update { it.copy(hideUnreleased = enabled) }
    fun setMinRating(rating: Double) = update { it.copy(minRating = rating.coerceIn(0.0, 9.5)) }
    fun setRegionExcluded(regionKey: String, excluded: Boolean) = update { current ->
        val normalized = regionKey.trim().lowercase()
        val updated = if (excluded) current.excludedRegions + normalized else current.excludedRegions - normalized
        current.copy(excludedRegions = updated)
    }

    fun resetDefaults() {
        ensureLoaded()
        val defaults = XperienceSettingsState(animationsDefaultOffApplied = true)
        _state.value = defaults
        TasteStorage.save(ProfileScopedKey.of(STORAGE_KEY), json.encodeToString(defaults))
    }
}

/**
 * Pure filtering and shuffling pipeline applied to Home shelves and Discover grids.
 * All rules are controlled individually by [XperienceSettingsState].
 */
object XperienceFilterEngine {
    private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")

    private val REGION_TOKENS: Map<String, Set<String>> = mapOf(
        "korean" to setOf("ko", "kor", "korean", "korea", "south korea"),
        "hindi" to setOf("hi", "hin", "hindi", "india"),
        "japanese" to setOf("ja", "jpn", "japanese", "japan"),
        "chinese" to setOf("zh", "zho", "chi", "chinese", "mandarin", "cantonese", "china", "hong kong", "taiwan"),
        "spanish" to setOf("es", "spa", "spanish", "spain", "mexico", "argentina", "colombia"),
        "french" to setOf("fr", "fra", "fre", "french", "france"),
        "turkish" to setOf("tr", "tur", "turkish", "turkey"),
    )

    fun applyFilters(
        items: List<MetaPreview>,
        settings: XperienceSettingsState,
        watchedKeys: Set<String> = emptySet(),
        fullyWatchedSeriesKeys: Set<String> = emptySet(),
        todayIsoDate: String = CurrentDateProvider.todayIsoDate(),
        rowKey: String = "",
        sessionSeed: Int = XperienceSettings.sessionSeed,
        allowShuffle: Boolean = true,
    ): List<MetaPreview> {
        if (items.isEmpty()) return items
        val filtered = items.filter { item ->
            if (settings.hideWatched && WatchingState.isPosterWatched(watchedKeys, item, fullyWatchedSeriesKeys)) {
                return@filter false
            }
            if (settings.hideUnreleased && isUnreleased(item, todayIsoDate)) {
                return@filter false
            }
            if (settings.minRating > 0.0 && !meetsMinRating(item, settings.minRating)) {
                return@filter false
            }
            if (settings.excludedRegions.isNotEmpty() && isExcludedRegion(item, settings.excludedRegions)) {
                return@filter false
            }
            true
        }
        return if (allowShuffle && settings.shuffleMode != XperienceShuffleMode.OFF && filtered.size > 1) {
            shuffleDeterministically(
                items = filtered,
                mode = settings.shuffleMode,
                rowKey = rowKey,
                todayIsoDate = todayIsoDate,
                sessionSeed = sessionSeed,
            )
        } else {
            filtered
        }
    }

    fun isUnreleased(item: MetaPreview, todayIsoDate: String): Boolean {
        val today = SimpleDate.parseIso(todayIsoDate.take(10)) ?: return false
        val rawDate = item.rawReleaseDate?.trim()?.take(10)
        if (!rawDate.isNullOrBlank()) {
            val parsed = SimpleDate.parseIso(rawDate)
            if (parsed != null) return parsed > today
        }
        val year = item.releaseInfo?.let { info ->
            YEAR_REGEX.find(info)?.groupValues?.get(1)?.toIntOrNull()
        }
        if (year != null && year > today.year) return true
        val status = item.status?.lowercase().orEmpty()
        return status.contains("upcoming") || status.contains("not yet aired") || status.contains("unreleased")
    }

    fun meetsMinRating(item: MetaPreview, minRating: Double): Boolean {
        val score = item.imdbRating?.trim()?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return false
        return score >= minRating
    }

    fun isExcludedRegion(item: MetaPreview, excludedRegions: Set<String>): Boolean {
        val raw = item.language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        val parts = raw.split(',', '/', ';', '|', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        return excludedRegions.any { regionKey ->
            val tokens = REGION_TOKENS[regionKey.lowercase()] ?: setOf(regionKey.lowercase())
            tokens.any { token ->
                if (token.contains(' ')) raw.contains(token) else token in parts
            }
        }
    }

    fun shuffleDeterministically(
        items: List<MetaPreview>,
        mode: XperienceShuffleMode,
        rowKey: String,
        todayIsoDate: String,
        sessionSeed: Int,
    ): List<MetaPreview> {
        if (mode == XperienceShuffleMode.OFF || items.size <= 1) return items
        val epochDay = SimpleDate.parseIso(todayIsoDate.take(10))?.epochDay() ?: 0L
        val bucket = when (mode) {
            XperienceShuffleMode.OFF -> return items
            XperienceShuffleMode.DAILY -> epochDay.toInt()
            XperienceShuffleMode.WEEKLY -> (epochDay / 7L).toInt()
            XperienceShuffleMode.ALWAYS -> sessionSeed
        }
        val seed = rowKey.hashCode() * 31 + bucket
        return items.shuffled(Random(seed))
    }
}
