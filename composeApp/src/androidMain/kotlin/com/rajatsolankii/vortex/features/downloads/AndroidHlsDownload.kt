package com.rajatsolankii.vortex.features.downloads

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Downloads an HLS stream (.m3u8) into a single file: picks the highest-bandwidth variant,
 * fetches every media segment in order (decrypting AES-128 segments), and appends them to
 * `<fileName>.part`. MPEG-TS segments concatenate into a playable .ts file; fMP4 streams get
 * their EXT-X-MAP init segment written first, which yields a playable fragmented MP4.
 *
 * Progress is checkpointed to `<fileName>.part.hls` after every segment so a paused or
 * interrupted download resumes from the last finished segment.
 */
internal suspend fun CoroutineScope.transferHlsDownload(
    item: DownloadItem,
    directory: File,
    client: OkHttpClient,
    registerCall: (Call) -> Unit,
    onHeaders: (totalBytes: Long?, validator: String?) -> Unit,
    onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
): File {
    val partial = File(directory, "${item.fileName}.part")
    val checkpoint = hlsCheckpointFile(directory, item.fileName)

    fun execute(url: HttpUrl, range: LongRange? = null): Response {
        val request = Request.Builder().url(url).apply {
            item.sourceHeaders.forEach { (key, value) ->
                if (!key.equals("Range", true) && !key.equals("If-Range", true) &&
                    !key.equals("Accept-Encoding", true)) header(key, value)
            }
            header("Accept-Encoding", "identity")
            if (range != null) header("Range", "bytes=${range.first}-${range.last}")
        }.build()
        val call = client.newCall(request)
        registerCall(call)
        ensureActive()
        val response = call.execute()
        if (!response.isSuccessful) {
            response.close()
            throw DownloadHttpException(response.code)
        }
        return response
    }

    fun fetchText(url: HttpUrl): Pair<HttpUrl, String> = execute(url).use { response ->
        response.request.url to (response.body?.string() ?: throw IOException("Playlist response is empty"))
    }

    fun fetchBytes(url: HttpUrl, range: LongRange? = null): ByteArray = execute(url, range).use { response ->
        response.body?.bytes() ?: throw IOException("Segment response is empty")
    }

    val sourceUrl = item.sourceUrl.toHttpUrlOrNull() ?: throw IOException("Invalid HLS playlist URL")
    var (playlistUrl, playlist) = fetchText(sourceUrl)
    if (!playlist.trimStart().startsWith("#EXTM3U")) throw IOException("Stream is not a valid HLS playlist")
    if (playlist.contains("#EXT-X-STREAM-INF")) {
        val variant = selectHlsVariant(playlist, playlistUrl)
            ?: throw IOException("HLS playlist has no playable variants")
        val fetched = fetchText(variant)
        playlistUrl = fetched.first
        playlist = fetched.second
    }
    val media = parseHlsMediaPlaylist(playlist, playlistUrl)
    if (media.segments.isEmpty()) throw IOException("HLS playlist has no segments")

    onHeaders(null, null)

    // Resume from the last checkpoint when the partial file still holds that many bytes.
    var doneSegments = 0
    var written = 0L
    val saved = readHlsCheckpoint(checkpoint)
    if (saved != null && partial.isFile && partial.length() >= saved.second && saved.first <= media.segments.size) {
        doneSegments = saved.first
        written = saved.second
        RandomAccessFile(partial, "rw").use { it.setLength(written) }
    } else {
        partial.delete()
        checkpoint.delete()
    }

    fun estimatedTotal(): Long? =
        if (doneSegments == 0) null else written * media.segments.size / doneSegments

    onProgress(written, estimatedTotal())
    val keyCache = mutableMapOf<String, ByteArray>()

    suspend fun downloadSegment(segment: HlsSegment): ByteArray {
        var attempt = 0
        while (true) {
            try {
                val raw = fetchBytes(segment.url, segment.byteRange)
                val key = segment.key ?: return raw
                val keyBytes = keyCache.getOrPut(key.url.toString()) { fetchBytes(key.url) }
                return decryptAes128(raw, keyBytes, key.iv ?: sequenceIv(segment.sequence))
            } catch (error: IOException) {
                ensureActive()
                val retryable = error !is DownloadHttpException ||
                    error.statusCode == 408 || error.statusCode == 429 || error.statusCode in 500..599
                if (!retryable || ++attempt >= 3) throw error
                delay(1_000L * attempt)
            }
        }
    }

    FileOutputStream(partial, true).use { output ->
        if (doneSegments == 0) {
            media.initSegment?.let { init ->
                val bytes = fetchBytes(init.url, init.byteRange)
                output.write(bytes)
                written += bytes.size
            }
        }
        while (doneSegments < media.segments.size) {
            ensureActive()
            val segment = media.segments[doneSegments]
            val data = downloadSegment(segment)
            output.write(data)
            written += data.size
            doneSegments += 1
            if (doneSegments % 10 == 0 || doneSegments == media.segments.size) output.fd.sync()
            writeHlsCheckpoint(checkpoint, doneSegments, written)
            onProgress(written, if (doneSegments == media.segments.size) written else estimatedTotal())
        }
        output.fd.sync()
    }
    ensureActive()
    checkpoint.delete()
    return partial
}

internal fun hlsCheckpointFile(directory: File, fileName: String) = File(directory, "$fileName.part.hls")

/** True when a response announces an HLS playlist through its Content-Type. */
internal fun Response.isHlsPlaylistResponse(): Boolean {
    val type = header("Content-Type")?.lowercase().orEmpty()
    return "mpegurl" in type || "m3u8" in type
}

internal data class HlsKey(val url: HttpUrl, val iv: ByteArray?)

internal data class HlsSegment(
    val url: HttpUrl,
    val sequence: Long,
    val byteRange: LongRange?,
    val key: HlsKey?,
)

internal data class HlsInitSegment(val url: HttpUrl, val byteRange: LongRange?)

internal data class HlsMediaPlaylist(
    val segments: List<HlsSegment>,
    val initSegment: HlsInitSegment?,
)

/** Picks the variant with the highest BANDWIDTH (ties broken by resolution). */
internal fun selectHlsVariant(playlist: String, baseUrl: HttpUrl): HttpUrl? {
    var best: Pair<Long, HttpUrl>? = null
    var pending: Long? = null
    for (line in playlist.lineSequence().map(String::trim)) {
        when {
            line.startsWith("#EXT-X-STREAM-INF:") -> {
                val attrs = parseHlsAttributes(line.substringAfter(':'))
                val bandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: attrs["AVERAGE-BANDWIDTH"]?.toLongOrNull() ?: 0L
                val pixels = attrs["RESOLUTION"]?.split('x')?.let { parts ->
                    (parts.getOrNull(0)?.toLongOrNull() ?: 0L) * (parts.getOrNull(1)?.toLongOrNull() ?: 0L)
                } ?: 0L
                pending = bandwidth * 1_000_000L + pixels.coerceAtMost(999_999L)
            }
            line.isNotEmpty() && !line.startsWith("#") && pending != null -> {
                val url = baseUrl.resolve(line)
                val score = pending ?: 0L
                pending = null
                val current = best
                if (url != null && (current == null || score > current.first)) best = score to url
            }
        }
    }
    return best?.second
}

internal fun parseHlsMediaPlaylist(playlist: String, baseUrl: HttpUrl): HlsMediaPlaylist {
    val segments = mutableListOf<HlsSegment>()
    var initSegment: HlsInitSegment? = null
    var sequence = 0L
    var key: HlsKey? = null
    var pendingRange: LongRange? = null
    var nextRangeStart = 0L
    var expectSegment = false

    fun parseRange(spec: String, defaultStart: Long): LongRange? {
        val length = spec.substringBefore('@').trim().toLongOrNull() ?: return null
        val start = spec.substringAfter('@', "").trim().toLongOrNull() ?: defaultStart
        return start until start + length
    }

    for (line in playlist.lineSequence().map(String::trim)) {
        when {
            line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
            line.startsWith("#EXT-X-KEY:") -> {
                val attrs = parseHlsAttributes(line.substringAfter(':'))
                key = when (attrs["METHOD"]?.uppercase()) {
                    null, "NONE" -> null
                    "AES-128" -> {
                        val uri = attrs["URI"] ?: throw IOException("HLS key has no URI")
                        HlsKey(
                            url = baseUrl.resolve(uri) ?: throw IOException("Invalid HLS key URI"),
                            iv = attrs["IV"]?.let(::parseHexIv),
                        )
                    }
                    else -> throw IOException("This stream uses ${attrs["METHOD"]} encryption and can't be downloaded")
                }
            }
            line.startsWith("#EXT-X-MAP:") -> if (initSegment == null) {
                val attrs = parseHlsAttributes(line.substringAfter(':'))
                val uri = attrs["URI"]
                if (uri != null) {
                    initSegment = HlsInitSegment(
                        url = baseUrl.resolve(uri) ?: throw IOException("Invalid HLS init segment URI"),
                        byteRange = attrs["BYTERANGE"]?.let { parseRange(it, 0L) },
                    )
                }
            }
            line.startsWith("#EXT-X-BYTERANGE:") ->
                pendingRange = parseRange(line.substringAfter(':'), nextRangeStart)
            line.startsWith("#EXTINF") -> expectSegment = true
            line.isNotEmpty() && !line.startsWith("#") && expectSegment -> {
                val url = baseUrl.resolve(line) ?: throw IOException("Invalid HLS segment URI")
                segments += HlsSegment(url = url, sequence = sequence, byteRange = pendingRange, key = key)
                val range = pendingRange
                if (range != null) nextRangeStart = range.last + 1
                pendingRange = null
                sequence += 1
                expectSegment = false
            }
        }
    }
    return HlsMediaPlaylist(segments, initSegment)
}

/** Parses an HLS attribute list (`KEY=value,KEY="quoted, value"`). */
internal fun parseHlsAttributes(text: String): Map<String, String> {
    val result = mutableMapOf<String, String>()
    Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""").findAll(text).forEach { match ->
        result[match.groupValues[1]] = match.groupValues[2].trim().removeSurrounding("\"")
    }
    return result
}

private fun parseHexIv(value: String): ByteArray? {
    val hex = value.removePrefix("0x").removePrefix("0X").padStart(32, '0')
    if (hex.length != 32) return null
    return ByteArray(16) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

private fun sequenceIv(sequence: Long): ByteArray =
    ByteArray(16).also { iv -> for (i in 0 until 8) iv[15 - i] = (sequence ushr (8 * i)).toByte() }

private fun decryptAes128(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
    if (key.size != 16) throw IOException("Invalid HLS AES-128 key")
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
    return cipher.doFinal(data)
}

private fun readHlsCheckpoint(file: File): Pair<Int, Long>? = runCatching {
    val parts = file.readText().trim().split(' ')
    parts[0].toInt() to parts[1].toLong()
}.getOrNull()

private fun writeHlsCheckpoint(file: File, segments: Int, bytes: Long) {
    val temp = File(file.parentFile, "${file.name}.tmp")
    temp.writeText("$segments $bytes")
    if (!temp.renameTo(file)) {
        file.delete()
        temp.renameTo(file)
    }
}
