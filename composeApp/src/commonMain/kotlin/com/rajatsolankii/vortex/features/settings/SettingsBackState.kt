package com.rajatsolankii.vortex.features.settings

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * True while a settings sub-page is open inside the Settings tab. The tab bar's own Back
 * (which switches to Home) is disabled meanwhile, so Back returns to the parent settings page.
 */
object SettingsBackState {
    val subPageOpen = MutableStateFlow(false)
}
