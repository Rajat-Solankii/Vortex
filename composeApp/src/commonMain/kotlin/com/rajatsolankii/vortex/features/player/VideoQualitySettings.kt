package com.rajatsolankii.vortex.features.player

import com.rajatsolankii.vortex.core.storage.ProfileScopedKey
import com.rajatsolankii.vortex.features.profiles.ProfileRepository
import com.rajatsolankii.vortex.features.streams.StreamItem
import com.rajatsolankii.vortex.features.taste.TasteStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val STREAM_HEIGHT_REGEX = Regex("""(?<!\d)(2160|1440|1080|720|576|480|360|240)p?(?!\d)""", RegexOption.IGNORE_CASE)
private val STREAM_4K_REGEX = Regex("""\b(4k|uhd)\b""", RegexOption.IGNORE_CASE)
private val STREAM_2K_REGEX = Regex("""\b(2k|qhd)\b""", RegexOption.IGNORE_CASE)
private val STREAM_FHD_REGEX = Regex("""\bfhd\b""", RegexOption.IGNORE_CASE)
private val STREAM_HD_REGEX = Regex("""\bhd\b""", RegexOption.IGNORE_CASE)
private val STREAM_SD_REGEX = Regex("""\bsd\b""", RegexOption.IGNORE_CASE)

/** Extracts vertical resolution height (e.g. 2160, 1080, 720, 480, 360) from stream metadata. */
internal fun detectStreamQualityHeight(stream: StreamItem): Int? {
    val parsed = stream.clientResolve?.stream?.raw?.parsed?.resolution
    val candidates = listOfNotNull(
        parsed,
        stream.name,
        stream.title,
        stream.behaviorHints.filename,
        stream.description,
    )
    for (raw in candidates) {
        val text = raw.trim()
        if (text.isEmpty()) continue
        STREAM_HEIGHT_REGEX.find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        when {
            STREAM_4K_REGEX.containsMatchIn(text) -> return 2160
            STREAM_2K_REGEX.containsMatchIn(text) -> return 1440
            STREAM_FHD_REGEX.containsMatchIn(text) -> return 1080
        }
    }
    val combined = candidates.joinToString(" ")
    return when {
        STREAM_HD_REGEX.containsMatchIn(combined) -> 720
        STREAM_SD_REGEX.containsMatchIn(combined) -> 480
        else -> null
    }
}

/** Short display badge label for a stream's detected resolution (e.g. `4K`, `1080p`, `720p`). */
internal fun detectStreamQualityLabel(stream: StreamItem): String? {
    val height = detectStreamQualityHeight(stream) ?: return null
    return if (height >= 2160) "4K" else "${height}p"
}

/**
 * Strictly keeps only streams matching [quality]:
 * - [VideoQualityOption.AUTO] keeps all streams.
 * - Any explicit quality (`4K`, `1080p`, `720p`, `480p`, `360p`) keeps only streams whose
 *   detected height matches that target, or [currentStream] when [currentStreamHeights]
 *   confirms its live playback exposes that rendition.
 */
internal fun filterStreamsByExactQuality(
    streams: List<StreamItem>,
    quality: VideoQualityOption,
    currentStream: StreamItem? = null,
    currentStreamHeights: Set<Int> = emptySet(),
): List<StreamItem> {
    val target = quality.maxHeight ?: return streams
    return filterStreamsByExactHeight(streams, target, currentStream, currentStreamHeights)
}

internal fun filterStreamsByExactHeight(
    streams: List<StreamItem>,
    targetHeight: Int?,
    currentStream: StreamItem? = null,
    currentStreamHeights: Set<Int> = emptySet(),
): List<StreamItem> {
    val target = targetHeight ?: return streams
    return streams.filter { stream ->
        val detected = detectStreamQualityHeight(stream)
        if (detected != null) {
            detected == target
        } else {
            stream == currentStream && target in currentStreamHeights
        }
    }
}

/**
 * Arranges addon/PenguPlay streams according to the chosen [quality]:
 * - `AUTO`: keeps original order (sorting streams with explicit heights cleanly highest-first within
 *   identical priority when multiple resolutions are offered).
 * - Explicit target (e.g. `720p`, `480p`): exact match first, then highest <= target, then unknown
 *   (adaptive/unspecified), then closest above target.
 */
internal fun sortStreamsByQuality(
    streams: List<StreamItem>,
    quality: VideoQualityOption,
): List<StreamItem> {
    if (streams.size <= 1) return streams
    val target = quality.maxHeight
    if (target == null) {
        val hasExplicitHeights = streams.count { detectStreamQualityHeight(it) != null } >= 2
        if (!hasExplicitHeights) return streams
        return streams.withIndex().sortedWith(
            compareBy<IndexedValue<StreamItem>>(
                { if (detectStreamQualityHeight(it.value) != null) 0 else 1 },
                { -(detectStreamQualityHeight(it.value) ?: 0) },
                { it.index },
            ),
        ).map { it.value }
    }
    return streams.withIndex().sortedWith(
        compareBy<IndexedValue<StreamItem>>(
            { (_, stream) ->
                val h = detectStreamQualityHeight(stream) ?: return@compareBy 2
                when {
                    h == target -> 0
                    h < target -> 1
                    else -> 3
                }
            },
            { (_, stream) ->
                val h = detectStreamQualityHeight(stream) ?: return@compareBy Int.MAX_VALUE
                when {
                    h == target -> 0
                    h < target -> target - h
                    else -> h - target
                }
            },
            { it.index },
        ),
    ).map { it.value }
}

/** User-selectable video playback quality cap, persisted per profile. */
enum class VideoQualityOption(
    val key: String,
    val label: String,
    val maxHeight: Int?,
) {
    AUTO("auto", "Auto", null),
    Q2160("4k", "4K", 2160),
    Q1080("1080p", "1080p", 1080),
    Q720("720p", "720p", 720),
    Q480("480p", "480p", 480),
    Q360("360p", "360p", 360),
    ;

    companion object {
        fun fromKey(key: String?): VideoQualityOption =
            entries.firstOrNull {
                it.key.equals(key, ignoreCase = true) ||
                    (it == Q2160 && key.equals("2160p", ignoreCase = true))
            } ?: AUTO
    }
}

object VideoQualitySettings {
    private const val PREF_KEY = "preferred_video_quality"
    private var loadedForProfile: Int? = null
    private val _quality = MutableStateFlow(VideoQualityOption.AUTO)
    val quality: StateFlow<VideoQualityOption> = _quality.asStateFlow()

    fun ensureLoaded() {
        val profileId = ProfileRepository.activeProfileId
        if (loadedForProfile == profileId) return
        loadedForProfile = profileId
        _quality.value = VideoQualityOption.fromKey(
            TasteStorage.load(ProfileScopedKey.of(PREF_KEY, profileId)),
        )
    }

    fun setQuality(option: VideoQualityOption) {
        loadedForProfile = ProfileRepository.activeProfileId
        if (_quality.value == option) return
        _quality.value = option
        TasteStorage.save(ProfileScopedKey.of(PREF_KEY), option.key)
    }
}
