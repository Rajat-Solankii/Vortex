package com.rajatsolankii.vortex.features.player

import com.rajatsolankii.vortex.core.ui.NuvioToastController
import com.rajatsolankii.vortex.features.downloads.DownloadsRepository
import com.rajatsolankii.vortex.features.streams.StreamBehaviorHints
import com.rajatsolankii.vortex.features.streams.StreamItem
import com.rajatsolankii.vortex.features.streams.StreamProxyHeaders

/**
 * Downloads the stream that is playing right now, using the exact URL and headers the player
 * resolved (for extracted servers that is the .m3u8 playlist, which the downloader saves as a
 * single file).
 */
internal fun PlayerScreenRuntime.downloadCurrentStream() {
    val url = activeSourceUrl.trim()
    when {
        isExtractingStream -> {
            NuvioToastController.show("Wait for the stream to load, then try again")
            return
        }
        url.startsWith("file:", ignoreCase = true) || url.startsWith("/") -> {
            NuvioToastController.show("This video is already downloaded")
            return
        }
        webFallbackEmbedUrl != null || url == activeVortexEmbedUrl || activeTorrentInfoHash != null ||
            !(url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) -> {
            NuvioToastController.show("This server can't be downloaded. Try another server")
            return
        }
    }

    val base = activeStream
    val stream = (base ?: StreamItem(addonName = activeProviderName, addonId = activeProviderAddonId.orEmpty())).copy(
        url = url,
        streamType = activeStreamType ?: base?.streamType,
        name = activeStreamTitle.ifBlank { base?.name.orEmpty() }.ifBlank { null },
        description = activeStreamSubtitle ?: base?.description,
        externalSubtitles = (externalSubtitles + (base?.externalSubtitles ?: emptyList())).distinctBy { it.url },
        behaviorHints = (base?.behaviorHints ?: StreamBehaviorHints()).copy(
            proxyHeaders = StreamProxyHeaders(
                request = activeSourceHeaders,
                response = activeSourceResponseHeaders,
            ),
        ),
    )
    val type = parentMetaType.ifBlank { contentType ?: "movie" }
    val isMovie = type.equals("movie", ignoreCase = true)
    val result = DownloadsRepository.enqueueFromStream(
        contentType = contentType ?: type,
        videoId = activeVideoId ?: parentMetaId,
        parentMetaId = parentMetaId,
        parentMetaType = type,
        title = title,
        logo = logo,
        poster = poster,
        background = background,
        seasonNumber = activeSeasonNumber.takeIf { !isMovie },
        episodeNumber = activeEpisodeNumber.takeIf { !isMovie },
        episodeTitle = activeEpisodeTitle.takeIf { !isMovie },
        episodeThumbnail = activeEpisodeThumbnail.takeIf { !isMovie },
        stream = stream,
    )
    NuvioToastController.show(result.toastMessage())
}
