package com.rajatsolankii.vortex.core.ui

import androidx.compose.runtime.Composable

/** Shows or hides the system status bar (clock, battery, notification icons) for the whole app. */
@Composable
internal expect fun ApplyAppStatusBarVisibility(visible: Boolean)
