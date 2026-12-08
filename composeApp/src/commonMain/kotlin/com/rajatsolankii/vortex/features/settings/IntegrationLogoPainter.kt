package com.rajatsolankii.vortex.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter

internal enum class IntegrationLogo {
    IntroDb,
}

@Composable
internal expect fun integrationLogoPainter(logo: IntegrationLogo): Painter
