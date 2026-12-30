package com.rajatsolankii.vortex.features.streams

import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import com.rajatsolankii.vortex.features.vortex.VortexMediaExtractor
import com.rajatsolankii.vortex.features.vortex.VortexServers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Only warm the primary Play action while the details screen remains composed. */
object PlaybackPrewarm {
    suspend fun prewarmPlayback(
        type: String,
        videoId: String,
        parentId: String,
        season: Int?,
        episode: Int?,
    ) {
        delay(300)
        try {
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(3_000L) {
                    val anime = VortexAnimeBackend.parseAnilistTarget(videoId, parentId, episode)
                    if (anime != null) {
                        VortexAnimeBackend.prewarm(anime.anilistId, anime.episode)
                    } else if (videoId.startsWith("tmdb:") || parentId.startsWith("tmdb:") ||
                        videoId.startsWith("tt") || parentId.startsWith("tt")
                    ) {
                        val target = VortexServers.resolveTarget(videoId, parentId, type, season, episode)
                            ?: return@withTimeoutOrNull
                        VortexMediaExtractor.prewarmHttpForTarget(target)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Speculative failures must never prevent the normal Play action.
        }
    }
}
