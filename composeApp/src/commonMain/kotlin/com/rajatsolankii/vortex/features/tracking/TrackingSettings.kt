package com.rajatsolankii.vortex.features.tracking

import com.rajatsolankii.vortex.features.library.LibrarySourceMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracking source preferences. Vortex ships no external tracking providers, so the library is always
 * local and watch progress always comes from Vortex sync.
 */
data class TrackingSettingsUiState(
    val watchProgressSource: WatchProgressSource = DEFAULT_WATCH_PROGRESS_SOURCE,
    val librarySourceMode: LibrarySourceMode = DEFAULT_LIBRARY_SOURCE_MODE,
    val ratingSource: TrackingProviderId? = null,
)

object TrackingSettingsRepository {
    val uiState: StateFlow<TrackingSettingsUiState> =
        MutableStateFlow(TrackingSettingsUiState()).asStateFlow()
}
