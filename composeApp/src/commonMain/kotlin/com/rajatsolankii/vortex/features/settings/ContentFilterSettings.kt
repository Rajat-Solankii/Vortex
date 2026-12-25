package com.rajatsolankii.vortex.features.settings

import com.rajatsolankii.vortex.core.storage.ProfileScopedKey
import com.rajatsolankii.vortex.features.profiles.ProfileRepository
import com.rajatsolankii.vortex.features.taste.TasteStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Per-profile content filter preference. Defaults to hiding adult (18+) entries.
 * Changing the value bumps [revision] and triggers registered cache invalidation listeners.
 */
object ContentFilterSettings {
    private const val HIDE_ADULT_KEY = "content_filter_hide_adult"

    private var loadedForProfile: Int? = null

    private val _hideAdultContent = MutableStateFlow(true)
    val hideAdultContent: StateFlow<Boolean> = _hideAdultContent.asStateFlow()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private val changeListeners = mutableListOf<() -> Unit>()

    fun registerChangeListener(listener: () -> Unit) {
        if (listener !in changeListeners) changeListeners += listener
    }

    fun ensureLoaded() {
        val profileId = ProfileRepository.activeProfileId
        if (loadedForProfile == profileId) return
        loadedForProfile = profileId
        val raw = TasteStorage.load(ProfileScopedKey.of(HIDE_ADULT_KEY, profileId))
        _hideAdultContent.value = raw?.toBooleanStrictOrNull() ?: true
    }

    fun isHidingAdultContent(): Boolean {
        ensureLoaded()
        return _hideAdultContent.value
    }

    fun setHideAdultContent(enabled: Boolean) {
        ensureLoaded()
        if (_hideAdultContent.value == enabled) return
        _hideAdultContent.value = enabled
        TasteStorage.save(ProfileScopedKey.of(HIDE_ADULT_KEY), enabled.toString())
        _revision.value = _revision.value + 1
        changeListeners.forEach { runCatching { it() } }
    }
}
