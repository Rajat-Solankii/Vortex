package com.rajatsolankii.vortex.features.player

import com.rajatsolankii.vortex.core.deeplink.VortexShareLinks
import com.rajatsolankii.vortex.core.share.shareText

/** Shares a watchvortex.me link that opens the player on the title (and episode) playing now. */
internal fun PlayerScreenRuntime.sharePlaybackLink() {
    val id = parentMetaId.takeIf { it.isNotBlank() } ?: return
    val type = parentMetaType.ifBlank { contentType ?: "movie" }
    val isMovie = type.equals("movie", ignoreCase = true)
    val season = activeSeasonNumber.takeIf { !isMovie }
    val episode = activeEpisodeNumber.takeIf { !isMovie }
    val url = VortexShareLinks.watchUrl(type, id, season, episode)
    shareText(VortexShareLinks.shareText(title, url, season, episode), subject = title)
}
