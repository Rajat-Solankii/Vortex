package com.rajatsolankii.vortex.features.downloads

import com.rajatsolankii.vortex.core.network.IPv4FirstDns
import com.rajatsolankii.vortex.core.network.SecureDns
import com.rajatsolankii.vortex.features.player.PlayerPlaybackNetworking
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request

internal val downloadHttpClient = OkHttpClient.Builder()
    .dispatcher(
        Dispatcher().apply {
            maxRequests = 16
            maxRequestsPerHost = 6
        },
    )
    .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
    .dns(IPv4FirstDns(SecureDns))
    .connectTimeout(60, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()

internal class DownloadHttpException(val statusCode: Int) : IOException("Download failed: HTTP $statusCode")

/** Permanent format, DRM, or invalid-response failure that should not be retried automatically. */
internal class NonRetryableDownloadException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

internal suspend fun transferAndroidDownload(
    item: DownloadItem,
    directory: File,
    validator: String?,
    client: OkHttpClient = downloadHttpClient,
    workDirectory: File = directory,
    onHeaders: (totalBytes: Long?, validator: String?) -> Unit,
    onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
): File = coroutineScope {
    val activeCalls = ConcurrentHashMap.newKeySet<Call>()
    val transfer = async(Dispatchers.IO) {
        try {
            require(File(item.fileName).name == item.fileName && item.fileName.isNotBlank())
            check(directory.isDirectory || directory.mkdirs()) { "Cannot create downloads directory" }
            check(workDirectory.isDirectory || workDirectory.mkdirs()) { "Cannot create download work directory" }
            val runHls: suspend () -> File = {
                transferHlsDownload(
                    item = item,
                    directory = directory,
                    workDirectory = workDirectory,
                    client = client,
                    registerCall = { call -> activeCalls.add(call) },
                    unregisterCall = { call -> activeCalls.remove(call) },
                    onHeaders = onHeaders,
                    onProgress = onProgress,
                )
            }
            val runDash: suspend () -> File = {
                transferDashDownload(
                    item = item,
                    directory = directory,
                    workDirectory = workDirectory,
                    client = client,
                    registerCall = { call -> activeCalls.add(call) },
                    unregisterCall = { call -> activeCalls.remove(call) },
                    onHeaders = onHeaders,
                    onProgress = onProgress,
                )
            }
            if (item.sourceUrl.isHlsDownloadUrl() || item.streamType.equals("hls", ignoreCase = true)) {
                return@async runHls()
            }
            if (item.sourceUrl.isDashDownloadUrl() ||
                item.streamType.equals("dash", ignoreCase = true) ||
                item.streamType.equals("mpd", ignoreCase = true)
            ) {
                return@async runDash()
            }
            val partial = File(workDirectory, "${item.fileName}.part")
            var offset = partial.takeIf(File::isFile)?.length() ?: 0L
            var restarted = false

            while (true) {
                ensureActive()
                val request = Request.Builder().url(item.sourceUrl).apply {
                    val hasUserAgent = item.sourceHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }
                    item.sourceHeaders.forEach { (key, value) ->
                        if (!key.equals("Range", true) && !key.equals("If-Range", true) &&
                            !key.equals("Accept-Encoding", true)) header(key, value)
                    }
                    if (!hasUserAgent) header("User-Agent", PlayerPlaybackNetworking.DEFAULT_USER_AGENT)
                    header("Accept-Encoding", "identity")
                    if (offset > 0L) {
                        header("Range", "bytes=$offset-")
                        validator?.let { header("If-Range", it) }
                    }
                }.build()
                val call = client.newCall(request)
                activeCalls.add(call)
                ensureActive()
                var hlsDetected = false
                var dashDetected = false
                try {
                    call.execute().use { response ->
                        if (response.code == 416 && offset > 0L && !restarted) {
                            offset = 0L
                            restarted = true
                            return@use
                        }
                        if (!response.isSuccessful) throw DownloadHttpException(response.code)
                        if (response.isHlsPlaylistResponse()) {
                            hlsDetected = true
                            return@use
                        }
                        if (response.isDashManifestResponse()) {
                            dashDetected = true
                            return@use
                        }
                        val range = response.header("Content-Range")?.let(::parseDownloadContentRange)
                        val resumed = response.code == 206
                        if (resumed && (range == null || range.first != offset)) {
                            throw IOException("Server returned an invalid download range")
                        }
                        val startingBytes = if (resumed) offset else 0L
                        val body = response.body ?: throw IOException("Download response is empty")
                        val contentType = response.header("Content-Type")?.lowercase().orEmpty()
                        val contentLength = body.contentLength().takeIf { it >= 0L }
                        val totalBytes = range?.second ?: contentLength?.let { startingBytes + it }
                        val responseValidator = response.header("ETag")?.takeUnless { it.startsWith("W/") }
                            ?: response.header("Last-Modified")
                        var downloaded = startingBytes
                        body.byteStream().use { input ->
                            // Peek the start of fresh responses to catch disguised HLS playlists (.txt, no Content-Type),
                            // disguised DASH manifests (<MPD), and block pages (HTML served with HTTP 200).
                            var peekBytes: ByteArray? = null
                            var peekLength = 0
                            if (!resumed) {
                                // Stop peeking on the first non-BOM/whitespace byte unless it starts with '#' or '<',
                                // so normal/throttled binary downloads flush bytes immediately without stalling.
                                val peek = ByteArray(512)
                                while (peekLength < peek.size) {
                                    ensureActive()
                                    val n = input.read(peek, peekLength, peek.size - peekLength)
                                    if (n == -1) break
                                    peekLength += n
                                    val prefix = String(peek, 0, peekLength, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
                                    if (prefix.isNotEmpty()) {
                                        val couldBeManifest = prefix.startsWith('#') || prefix.startsWith('<')
                                        if (!couldBeManifest) break
                                        if (prefix.startsWith("#EXTM3U") || prefix.contains("<MPD")) break
                                        if (prefix.startsWith("<!doctype html", true) || prefix.startsWith("<html", true)) break
                                    }
                                }
                                val headText = String(peek, 0, peekLength, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
                                if (headText.startsWith("#EXTM3U")) {
                                    hlsDetected = true
                                    return@use
                                }
                                if (headText.startsWith("<MPD") || (headText.startsWith("<?xml", true) && "<MPD" in headText)) {
                                    dashDetected = true
                                    return@use
                                }
                                if ("text/html" in contentType || "application/xhtml" in contentType ||
                                    headText.startsWith("<!doctype html", true) || headText.startsWith("<html", true)
                                ) {
                                    throw NonRetryableDownloadException("Server returned a web page instead of a video. Try another server")
                                }
                                peekBytes = peek
                            }
                            onHeaders(totalBytes, responseValidator)
                            onProgress(downloaded, totalBytes)
                            FileOutputStream(partial, resumed && offset > 0L).use { output ->
                                if (peekBytes != null && peekLength > 0) {
                                    output.write(peekBytes, 0, peekLength)
                                    downloaded += peekLength
                                    onProgress(downloaded, totalBytes)
                                }
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    ensureActive()
                                    val size = input.read(buffer)
                                    if (size == -1) break
                                    output.write(buffer, 0, size)
                                    downloaded += size
                                    onProgress(downloaded, totalBytes)
                                }
                                output.fd.sync()
                            }
                        }
                        if (!hlsDetected && !dashDetected) {
                            ensureActive()
                            if (totalBytes != null && downloaded != totalBytes) {
                                throw IOException("Download ended before all bytes were received")
                            }
                            return@async partial
                        }
                    }
                } finally {
                    activeCalls.remove(call)
                }
                if (hlsDetected) return@async runHls()
                if (dashDetected) return@async runDash()
            }
            @Suppress("UNREACHABLE_CODE")
            partial
        } catch (error: Exception) {
            // Closing a cancelled HTTP call throws IOException from its blocking read.
            ensureActive()
            throw error
        }
    }
    try {
        transfer.await()
    } finally {
        activeCalls.forEach(Call::cancel)
        activeCalls.clear()
    }
}

/** Moves a finalized file to [destination], falling back to copy+delete across filesystems (e.g. private -> Download/Vortex). */
internal fun moveDownloadFile(source: File, destination: File): Boolean {
    if (source.absolutePath == destination.absolutePath) return source.isFile
    val parent = destination.parentFile ?: return false
    if (!parent.isDirectory && !parent.mkdirs()) return false
    if (source.renameTo(destination)) return true
    if (destination.exists() && destination.delete() && source.renameTo(destination)) return true
    val siblingTemp = File(parent, ".${destination.name}.moving")
    return try {
        FileInputStream(source).use { input ->
            FileOutputStream(siblingTemp).use { output ->
                input.copyTo(output, bufferSize = 128 * 1024)
                output.fd.sync()
            }
        }
        if (destination.exists()) destination.delete()
        if (!siblingTemp.renameTo(destination)) {
            siblingTemp.delete()
            return false
        }
        source.delete()
        true
    } catch (_: IOException) {
        siblingTemp.delete()
        false
    }
}

internal fun parseDownloadContentRange(value: String): Pair<Long, Long?>? {
    val match = Regex("bytes (\\d+)-(\\d+)/(\\d+|\\*)").matchEntire(value.trim()) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    val total = match.groupValues[3].toLongOrNull()
    if (end < start || (total != null && end >= total)) return null
    return start to total
}
