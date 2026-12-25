package com.rajatsolankii.vortex.features.player

import com.rajatsolankii.vortex.core.storage.ProfileScopedKey
import com.rajatsolankii.vortex.features.profiles.ProfileRepository
import com.rajatsolankii.vortex.features.taste.TasteStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** User-selectable video playback quality cap, persisted per profile. */
enum class VideoQualityOption(
    val key: String,
    val label: String,
    val maxHeight: Int?,
) {
    AUTO("auto", "Auto", null),
    Q1080("1080p", "1080p", 1080),
    Q720("720p", "720p", 720),
    Q480("480p", "480p", 480),
    Q360("360p", "360p", 360),
    ;

    companion object {
        fun fromKey(key: String?): VideoQualityOption =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: AUTO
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
