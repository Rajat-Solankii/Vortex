package com.rajatsolankii.vortex.features.vortex

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Platform web view for one embed server. It applies [VortexAdShield]: ad requests are
 * dropped, pop-ups are refused and navigation away from the player is blocked.
 */
@Composable
internal expect fun VortexEmbedWebView(
    url: String,
    modifier: Modifier,
    onLoadingChange: (Boolean) -> Unit,
    onBlocked: () -> Unit,
    onError: ((String) -> Unit)? = null,
    /** When set, the web player's `<video>` is driven by Vortex's native controls. */
    controller: VortexWebVideoController? = null,
)
