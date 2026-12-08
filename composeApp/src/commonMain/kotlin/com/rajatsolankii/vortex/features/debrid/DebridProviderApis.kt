package com.rajatsolankii.vortex.features.debrid

import com.rajatsolankii.vortex.features.streams.StreamClientResolve
import com.rajatsolankii.vortex.features.streams.StreamItem
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

internal interface DebridProviderApi {
    val provider: DebridProvider

    suspend fun validateApiKey(apiKey: String): Boolean

    suspend fun startDeviceAuthorization(appName: String): DebridDeviceAuthorization? = null

    suspend fun redeemDeviceAuthorization(deviceCode: String): DebridDeviceAuthorizationTokenResult =
        DebridDeviceAuthorizationTokenResult.Unsupported

    suspend fun resolveClientStream(
        stream: StreamItem,
        apiKey: String,
        season: Int?,
        episode: Int?,
    ): DirectDebridResolveResult
}

internal object DebridProviderApis {
    private val registered = listOf(
        RealDebridProviderApi(),
    )

    fun apiFor(providerId: String?): DebridProviderApi? {
        val normalized = DebridProviders.byId(providerId)?.id ?: return null
        return registered.firstOrNull { it.provider.id == normalized }
    }
}

@Serializable
internal data class DebridDeviceAuthorization(
    val providerId: String,
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val friendlyVerificationUrl: String,
    val intervalSeconds: Int,
    val expiresAt: String?,
)

internal sealed interface DebridDeviceAuthorizationTokenResult {
    data class Authorized(val accessToken: String) : DebridDeviceAuthorizationTokenResult
    data object Pending : DebridDeviceAuthorizationTokenResult
    data object Expired : DebridDeviceAuthorizationTokenResult
    data object Unsupported : DebridDeviceAuthorizationTokenResult
    data class Failed(val message: String?) : DebridDeviceAuthorizationTokenResult
}

private class RealDebridProviderApi(
    private val fileSelector: RealDebridFileSelector = RealDebridFileSelector(),
) : DebridProviderApi {
    override val provider: DebridProvider = DebridProviders.RealDebrid

    override suspend fun validateApiKey(apiKey: String): Boolean =
        RealDebridApiClient.validateApiKey(apiKey)

    override suspend fun resolveClientStream(
        stream: StreamItem,
        apiKey: String,
        season: Int?,
        episode: Int?,
    ): DirectDebridResolveResult {
        val resolve = stream.clientResolve ?: return DirectDebridResolveResult.Error
        val magnet = resolve.magnetUri?.takeIf { it.isNotBlank() }
            ?: buildMagnetUri(resolve)
            ?: return DirectDebridResolveResult.Stale

        return try {
            val add = RealDebridApiClient.addMagnet(apiKey, magnet)
            val torrentId = add.body?.id?.takeIf { add.isSuccessful && it.isNotBlank() }
                ?: return add.toFailureForAdd()
            var resolved = false
            try {
                val infoBefore = RealDebridApiClient.getTorrentInfo(apiKey, torrentId)
                if (!infoBefore.isSuccessful) {
                    return DirectDebridResolveResult.Stale
                }
                val filesBefore = infoBefore.body?.files.orEmpty()
                val file = fileSelector.selectFile(
                    files = filesBefore,
                    resolve = resolve,
                    season = season,
                    episode = episode,
                ) ?: return DirectDebridResolveResult.Stale
                val fileId = file.id ?: return DirectDebridResolveResult.Stale
                val select = RealDebridApiClient.selectFiles(apiKey, torrentId, fileId.toString())
                if (!select.isSuccessful && select.status != 202) {
                    return DirectDebridResolveResult.Stale
                }

                val infoAfter = RealDebridApiClient.getTorrentInfo(apiKey, torrentId)
                if (!infoAfter.isSuccessful) {
                    return DirectDebridResolveResult.Stale
                }
                val link = infoAfter.body?.firstDownloadLink()
                    ?: return DirectDebridResolveResult.Stale
                val unrestrict = RealDebridApiClient.unrestrictLink(apiKey, link)
                if (!unrestrict.isSuccessful) {
                    return DirectDebridResolveResult.Stale
                }
                val url = unrestrict.body?.download?.takeIf { it.isNotBlank() }
                    ?: return DirectDebridResolveResult.Stale
                resolved = true
                DirectDebridResolveResult.Success(
                    url = url,
                    filename = unrestrict.body.filename?.takeIf { it.isNotBlank() }
                        ?: file.displayName().takeIf { it.isNotBlank() },
                    videoSize = unrestrict.body.filesize ?: file.bytes,
                )
            } finally {
                if (!resolved) {
                    runCatching { RealDebridApiClient.deleteTorrent(apiKey, torrentId) }
                }
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            DirectDebridResolveResult.Error
        }
    }
}

private fun buildMagnetUri(resolve: StreamClientResolve): String? {
    val hash = resolve.infoHash?.takeIf { it.isNotBlank() } ?: return null
    return buildString {
        append("magnet:?xt=urn:btih:")
        append(hash)
        resolve.sources
            .mapNotNull { it.toTrackerUrlOrNull() }
            .distinct()
            .forEach { source ->
                append("&tr=")
                append(encodePathSegment(source))
            }
    }
}

private fun String.toTrackerUrlOrNull(): String? {
    val value = trim()
    if (value.isBlank() || value.startsWith("dht:", ignoreCase = true)) return null
    return value.removePrefix("tracker:").trim().takeIf { it.isNotBlank() }
}

private fun DebridApiResponse<RealDebridAddTorrentDto>.toFailureForAdd(): DirectDebridResolveResult =
    when (status) {
        401, 403 -> DirectDebridResolveResult.Error
        else -> DirectDebridResolveResult.Stale
    }

private fun RealDebridTorrentInfoDto.firstDownloadLink(): String? {
    if (!status.equals("downloaded", ignoreCase = true)) return null
    return links.orEmpty().firstOrNull { it.isNotBlank() }
}
