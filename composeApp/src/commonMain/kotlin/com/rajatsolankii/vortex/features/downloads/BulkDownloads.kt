package com.rajatsolankii.vortex.features.downloads

import com.rajatsolankii.vortex.core.ui.NuvioToastController
import com.rajatsolankii.vortex.features.details.MetaVideo
import com.rajatsolankii.vortex.features.vortex.AnilumosAnimeBackend
import com.rajatsolankii.vortex.features.vortex.VortexExtractedMedia
import com.rajatsolankii.vortex.features.vortex.VortexMediaExtractor
import com.rajatsolankii.vortex.features.vortex.VortexServer
import com.rajatsolankii.vortex.features.vortex.VortexServers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A title the user wants to download from (movie, or a series some of whose episodes are picked). */
data class DownloadTitleRef(
    val type: String,
    val metaId: String,
    val title: String,
    val logo: String? = null,
    val poster: String? = null,
    val background: String? = null,
) {
    val isMovie: Boolean get() = type.equals("movie", ignoreCase = true)
}

/** One episode (or the movie itself) to fetch and download. */
data class DownloadEpisodeRef(
    val videoId: String,
    val season: Int? = null,
    val episode: Int? = null,
    val title: String? = null,
    val thumbnail: String? = null,
)

/** A server the user can pick before a download starts. */
data class DownloadServerOption(
    val id: String,
    val label: String,
    val description: String? = null,
)

internal fun MetaVideo.toDownloadEpisodeRef() = DownloadEpisodeRef(
    videoId = id,
    season = season,
    episode = episode,
    title = title.takeIf { it.isNotBlank() },
    thumbnail = thumbnail,
)

/**
 * Fetches a playable stream for each requested episode from the server the user picked and
 * queues it in [DownloadsRepository]. Runs in the background, one episode at a time, so a whole
 * season can be queued from the details or home screen without opening the player.
 */
object BulkDownloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _running = MutableStateFlow<Set<String>>(emptySet())

    /** Titles (meta ids) whose episodes are being fetched right now. */
    val running: StateFlow<Set<String>> = _running.asStateFlow()

    private const val ANIME_PREFIX = "anilumos|"
    private const val VORTEX_PREFIX = "vortex|"

    private fun isAnime(title: DownloadTitleRef, sampleVideoId: String?): Boolean =
        AnilumosAnimeBackend.isAnilistId(title.metaId) || AnilumosAnimeBackend.isAnilistId(sampleVideoId)

    /** Servers offered for [title], in the same order the player offers them. */
    fun serverOptions(title: DownloadTitleRef, sampleVideoId: String? = null): List<DownloadServerOption> =
        if (isAnime(title, sampleVideoId)) {
            AnilumosAnimeBackend.instantStreamsFor(anilistId = 1, episode = 1).mapNotNull { stream ->
                // anilumos://<provider>/<anilistId>/<episode>/<audio>
                val parts = stream.url.orEmpty().removePrefix("anilumos://").split('/')
                val provider = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val audio = parts.getOrNull(3)?.takeIf { it.isNotBlank() } ?: "sub"
                DownloadServerOption(
                    id = "$ANIME_PREFIX$provider|$audio",
                    label = stream.name ?: stream.streamLabel,
                    description = stream.description,
                )
            }
        } else {
            VortexServers.priorityOrder.map { server ->
                DownloadServerOption(id = "$VORTEX_PREFIX${server.name}", label = server.displayName)
            }
        }

    /**
     * Fetches and queues every episode in [episodes] using [server]. Episodes that are already
     * downloaded or downloading are skipped.
     */
    fun start(
        title: DownloadTitleRef,
        episodes: List<DownloadEpisodeRef>,
        server: DownloadServerOption,
    ) {
        if (episodes.isEmpty()) {
            NuvioToastController.show("Nothing to download")
            return
        }
        if (title.metaId in _running.value) {
            NuvioToastController.show("${title.title} is already being prepared")
            return
        }
        DownloadsRepository.ensureLoaded()
        val pending = episodes.filterNot { ep ->
            DownloadsRepository.hasDownload(
                parentMetaId = title.metaId,
                seasonNumber = ep.season.takeIf { !title.isMovie },
                episodeNumber = ep.episode.takeIf { !title.isMovie },
            )
        }
        if (pending.isEmpty()) {
            NuvioToastController.show(if (episodes.size == 1) "Already downloaded" else "All episodes are already downloaded")
            return
        }
        _running.update { it + title.metaId }
        NuvioToastController.show(
            if (pending.size == 1) "Fetching stream from ${server.label}…"
            else "Fetching ${pending.size} episodes from ${server.label}…",
        )
        scope.launch {
            var queued = 0
            val failed = mutableListOf<DownloadEpisodeRef>()
            try {
                for (ep in pending) {
                    val media = try {
                        resolve(title, ep, server)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        null
                    }
                    if (media == null) {
                        failed += ep
                        continue
                    }
                    val result = DownloadsRepository.enqueueFromStream(
                        contentType = title.type,
                        videoId = ep.videoId,
                        parentMetaId = title.metaId,
                        parentMetaType = title.type,
                        title = title.title,
                        logo = title.logo,
                        poster = title.poster,
                        background = title.background,
                        seasonNumber = ep.season.takeIf { !title.isMovie },
                        episodeNumber = ep.episode.takeIf { !title.isMovie },
                        episodeTitle = ep.title.takeIf { !title.isMovie },
                        episodeThumbnail = ep.thumbnail.takeIf { !title.isMovie },
                        stream = VortexMediaExtractor.toDirectStreamItem(media),
                    )
                    if (result == DownloadEnqueueResult.Started || result == DownloadEnqueueResult.Replaced) {
                        queued += 1
                    } else {
                        failed += ep
                    }
                }
            } finally {
                _running.update { it - title.metaId }
            }
            NuvioToastController.show(summary(title, pending.size, queued, failed, server), durationMillis = 4_000L)
        }
    }

    private fun summary(
        title: DownloadTitleRef,
        total: Int,
        queued: Int,
        failed: List<DownloadEpisodeRef>,
        server: DownloadServerOption,
    ): String = when {
        total == 1 && queued == 1 -> "Download started"
        total == 1 -> "${server.label} has no downloadable stream for this. Try another server"
        failed.isEmpty() -> "Downloading $queued episodes of ${title.title}"
        queued == 0 -> "${server.label} has no downloadable streams for these episodes. Try another server"
        else -> "Downloading $queued of $total episodes. Not available: " +
            failed.joinToString(limit = 5) { ep -> ep.episode?.let { "E$it" } ?: ep.videoId }
    }

    private suspend fun resolve(
        title: DownloadTitleRef,
        ep: DownloadEpisodeRef,
        server: DownloadServerOption,
    ): VortexExtractedMedia? {
        val media = when {
            server.id.startsWith(ANIME_PREFIX) -> {
                val (provider, audio) = server.id.removePrefix(ANIME_PREFIX).split('|').let {
                    it.getOrNull(0).orEmpty() to (it.getOrNull(1) ?: "sub")
                }
                val target = AnilumosAnimeBackend.parseAnilistTarget(
                    videoId = ep.videoId,
                    parentMetaId = title.metaId,
                    episode = if (AnilumosAnimeBackend.isAnilistId(ep.videoId)) null else ep.episode,
                ) ?: return null
                VortexMediaExtractor.extract("anilumos://$provider/${target.anilistId}/${target.episode}/$audio")
            }
            server.id.startsWith(VORTEX_PREFIX) -> {
                val vortexServer = VortexServer.entries
                    .firstOrNull { it.name == server.id.removePrefix(VORTEX_PREFIX) } ?: return null
                val target = VortexServers.resolveTarget(
                    videoId = ep.videoId,
                    parentMetaId = title.metaId,
                    type = title.type,
                    season = ep.season,
                    episode = ep.episode,
                ) ?: return null
                VortexMediaExtractor.extract(vortexServer.embedUrl(target))
            }
            else -> null
        } ?: return null
        val url = media.url.trim()
        return media.takeIf { url.startsWith("http://", true) || url.startsWith("https://", true) }
    }
}
