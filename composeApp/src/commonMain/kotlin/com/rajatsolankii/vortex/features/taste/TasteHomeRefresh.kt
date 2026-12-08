package com.rajatsolankii.vortex.features.taste

import com.rajatsolankii.vortex.features.addons.AddonRepository
import com.rajatsolankii.vortex.features.addons.enabledAddons
import com.rajatsolankii.vortex.features.home.HomeRepository

/** Reloads Home so the For You rows reflect the latest picks. */
internal fun refreshHomeForTaste() {
    HomeRepository.refresh(AddonRepository.uiState.value.addons.enabledAddons(), force = true)
}
