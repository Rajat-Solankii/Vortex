package com.rajatsolankii.vortex.features.details

import com.rajatsolankii.vortex.core.storage.ProfileScopedKey
import platform.Foundation.NSUserDefaults

actual object SeasonViewModeStorage {
    private const val key = "season_view_mode"

    actual fun load(): SeasonViewMode? =
        NSUserDefaults.standardUserDefaults.stringForKey(ProfileScopedKey.of(key))
            ?.let(SeasonViewMode::parse)

    actual fun save(mode: SeasonViewMode) {
        NSUserDefaults.standardUserDefaults.setObject(
            SeasonViewMode.persist(mode),
            forKey = ProfileScopedKey.of(key),
        )
    }

    actual fun loadRaw(key: String): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(ProfileScopedKey.of(key))

    actual fun saveRaw(key: String, value: String) {
        NSUserDefaults.standardUserDefaults.setObject(value, forKey = ProfileScopedKey.of(key))
    }
}
