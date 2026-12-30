package com.rajatsolankii.vortex.features.downloads

import com.rajatsolankii.vortex.core.ui.NuvioToastController
import com.rajatsolankii.vortex.features.details.MetaVideo
import com.rajatsolankii.vortex.features.player.VideoQualityOption
import com.rajatsolankii.vortex.features.vortex.AnimeProviderOptimizer
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import com.rajatsolankii.vortex.features.vortex.VortexAnimeServerRegistry
import com.rajatsolankii.vortex.features.vortex.VortexExtractedMedia
import com.rajatsolankii.vortex.features.vortex.VortexMediaExtractor
import com.rajatsolankii.vortex.features.vortex.VortexServer
import com.rajatsolankii.vortex.features.vortex.VortexServers
import com.rajatsolankii.vortex.features.vortex.raceAnimeBackups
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
    val audioBucket: String = "multi",
    val isAuto: Boolean = false,
    val supportsMultiQuality: Boolean = false,
    val maxQualityHeight: Int = 1080,
    val streamType: String? = null,
    val adultOnly: Boolean = false,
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

    private const val ANIME_PREFIX = "vortexanime|"
    private const val VORTEX_PREFIX = "vortex|"
    private const val AUTO_PROVIDER = "auto"

    fun isAnimeTitle(title: DownloadTitleRef, sampleVideoId: String? = null): Boolean =
        VortexAnimeBackend.isAnilistId(title.metaId) || VortexAnimeBackend.isAnilistId(sampleVideoId)

    /** Filters download servers by Sub/Dub bucket while keeping Auto and multi-audio servers in both tabs. */
    internal fun filterDownloadServersByAudio(
        servers: List<DownloadServerOption>,
        dubSelected: Boolean,
    ): List<DownloadServerOption> {
        val wanted = if (dubSelected) "dub" else "sub"
        return servers.filter { server ->
            server.isAuto || server.audioBucket == "multi" || server.audioBucket == wanted
        }
    }

    /**
     * Arranges download servers for [quality], matching [VortexAnimeServerRegistry.sortByQuality]
     * while keeping `Auto (Fastest)` pinned at the top.
     */
    internal fun sortDownloadServersByQuality(
        servers: List<DownloadServerOption>,
        quality: VideoQualityOption,
    ): List<DownloadServerOption> {
        if (quality == VideoQualityOption.AUTO) return servers
        val targetHeight = quality.maxHeight ?: return servers
        val (autoEntries, concreteEntries) = servers.partition { it.isAuto }
        val sortedConcrete = concreteEntries.withIndex().sortedWith(
            compareBy<IndexedValue<DownloadServerOption>>(
                { (_, option) ->
                    if (targetHeight >= 1080) {
                        when {
                            option.maxQualityHeight >= 1080 && option.supportsMultiQuality -> 0
                            option.maxQualityHeight >= 1080 -> 1
                            else -> 2
                        }
                    } else {
                        when {
                            option.supportsMultiQuality -> 0
                            option.maxQualityHeight <= targetHeight -> 1
                            else -> 2
                        }
                    }
                },
                { (_, option) ->
                    val provider = option.id.takeIf { it.startsWith(ANIME_PREFIX) }
                        ?.removePrefix(ANIME_PREFIX)
                        ?.substringBefore('|')
                        ?: return@compareBy Int.MAX_VALUE
                    AnimeProviderOptimizer.expectedWaitMs(provider).toInt()
                },
                { it.index },
            ),
        ).map { it.value }
        return autoEntries + sortedConcrete
    }

    /**
     * Returns fallback anime descriptors preserving the requested Sub/Dub audio lane
     * (`multi` servers remain eligible in both Sub and Dub lanes).
     */
    internal fun fallbackDownloadCandidates(
        provider: String,
        anilistId: Int,
        episode: Int,
        selectedAudio: String,
        preferredAudio: String,
    ): List<String> {
        val wantedAudio = if (preferredAudio.equals("dub", ignoreCase = true)) "dub" else "sub"
        val effectiveAudio = when {
            selectedAudio.equals("dub", ignoreCase = true) -> "dub"
            selectedAudio.equals("sub", ignoreCase = true) -> "sub"
            else -> wantedAudio
        }
        val pickedDescriptor = "vortexanime://$provider/$anilistId/${episode.coerceAtLeast(1)}/$selectedAudio"
        val seedDescriptor = "vortexanime://$provider/$anilistId/${episode.coerceAtLeast(1)}/$effectiveAudio"
        return VortexAnimeBackend.fallbackCandidatesFor(seedDescriptor)
            .filterNot { it.equals(pickedDescriptor, ignoreCase = true) }
            .filter { candidate ->
                val spec = VortexAnimeBackend.parseStreamUrl(candidate) ?: return@filter false
                spec.audio.equals("multi", ignoreCase = true) || spec.audio.equals(effectiveAudio, ignoreCase = true)
            }
    }

    /** Servers offered for [title], in the same order the player offers them. */
    fun serverOptions(title: DownloadTitleRef, sampleVideoId: String? = null): List<DownloadServerOption> =
        if (isAnimeTitle(title, sampleVideoId)) {
            val anilistId = VortexAnimeBackend.parseAnilistId(title.metaId)
                ?: VortexAnimeBackend.parseAnilistId(sampleVideoId)
                ?: 1
            val autoOption = DownloadServerOption(
                id = "$ANIME_PREFIX$AUTO_PROVIDER|auto",
                label = "Auto (Fastest)",
                description = "Picks the fastest working server for Sub/Dub with automatic fallback",
                audioBucket = "multi",
                isAuto = true,
                supportsMultiQuality = true,
                maxQualityHeight = 1080,
            )
            val concrete = VortexAnimeBackend.instantStreamsFor(anilistId = anilistId, episode = 1)
                .mapNotNull { stream ->
                    val spec = VortexAnimeBackend.parseStreamUrl(stream.url) ?: return@mapNotNull null
                    val def = VortexAnimeServerRegistry.find(spec.provider, spec.audio)
                    DownloadServerOption(
                        id = "$ANIME_PREFIX${spec.provider}|${spec.audio}",
                        label = VortexAnimeServerRegistry.compactLabelFor(stream),
                        description = def?.description ?: stream.description,
                        audioBucket = VortexAnimeServerRegistry.audioBucketOf(stream),
                        supportsMultiQuality = def?.supportsMultiQuality
                            ?: (stream.streamType == "hls" || stream.streamType == "dash"),
                        maxQualityHeight = def?.maxQualityHeight ?: 1080,
                        streamType = def?.streamType ?: stream.streamType,
                        adultOnly = def?.adultOnly ?: false,
                    )
                }
            listOf(autoOption) + concrete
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
        preferredAudio: String = "sub",
        allowFallback: Boolean = true,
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
        val audioLabel = if (preferredAudio.equals("dub", ignoreCase = true)) "Dub" else "Sub"
        val displayTarget = if (server.isAuto) "Auto · $audioLabel" else server.label
        _running.update { it + title.metaId }
        NuvioToastController.show(
            if (pending.size == 1) "Fetching stream from $displayTarget…"
            else "Fetching ${pending.size} episodes from $displayTarget…",
        )
        scope.launch {
            var queued = 0
            val failed = mutableListOf<DownloadEpisodeRef>()
            try {
                for (ep in pending) {
                    val media = try {
                        resolve(title, ep, server, preferredAudio = preferredAudio, allowFallback = allowFallback)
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

    private fun isDownloadableMedia(media: VortexExtractedMedia?): Boolean {
        if (media == null) return false
        val url = media.url.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return false
        return isSupportedDownloadSource(url, media.streamType)
    }

    private suspend fun resolve(
        title: DownloadTitleRef,
        ep: DownloadEpisodeRef,
        server: DownloadServerOption,
        preferredAudio: String,
        allowFallback: Boolean,
    ): VortexExtractedMedia? {
        if (server.id.startsWith(ANIME_PREFIX)) {
            val (provider, audio) = server.id.removePrefix(ANIME_PREFIX).split('|').let {
                it.getOrNull(0).orEmpty() to (it.getOrNull(1) ?: "sub")
            }
            val target = VortexAnimeBackend.parseAnilistTarget(
                videoId = ep.videoId,
                parentMetaId = title.metaId,
                episode = if (VortexAnimeBackend.isAnilistId(ep.videoId)) null else ep.episode,
            ) ?: return null
            val effectiveAudio = when {
                server.isAuto || audio == "multi" || audio == "auto" ->
                    if (preferredAudio.equals("dub", ignoreCase = true)) "dub" else "sub"
                audio.equals("dub", ignoreCase = true) -> "dub"
                else -> "sub"
            }
            val preferDub = effectiveAudio == "dub"
            val primary = if (server.isAuto) {
                VortexAnimeBackend.extractBestForTarget(
                    anilistId = target.anilistId,
                    episode = target.episode,
                    preferDub = preferDub,
                )
            } else {
                // Direct extractUrl bypasses auto-race cooldowns so manual server picks always try first.
                VortexAnimeBackend.extractUrl("vortexanime://$provider/${target.anilistId}/${target.episode}/$audio")
            }
            if (isDownloadableMedia(primary)) return primary
            if (!allowFallback) return null
            val candidates = fallbackDownloadCandidates(
                provider = if (server.isAuto) AUTO_PROVIDER else provider,
                anilistId = target.anilistId,
                episode = target.episode,
                selectedAudio = if (server.isAuto) effectiveAudio else audio,
                preferredAudio = effectiveAudio,
            )
            return raceAnimeBackups(
                candidates = candidates,
                failedMedia = setOfNotNull(primary?.url),
            ) { candidate ->
                VortexAnimeBackend.extractUrl(candidate)?.takeIf(::isDownloadableMedia)
            }
        }
        val media = when {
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
        return media.takeIf(::isDownloadableMedia)
    }
}
