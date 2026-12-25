package com.rajatsolankii.vortex.features.taste

import com.rajatsolankii.vortex.features.addons.AddonRepository
import com.rajatsolankii.vortex.features.addons.enabledAddons
import com.rajatsolankii.vortex.features.home.HomeRepository
import com.rajatsolankii.vortex.features.mood.MoodDiscoveryRepository

/** Reloads Home and invalidates Pick so For You suggestions reflect the latest picks. */
internal fun refreshHomeForTaste() {
    MoodDiscoveryRepository.onTasteChanged()
    HomeRepository.refresh(AddonRepository.uiState.value.addons.enabledAddons(), force = true)
}
