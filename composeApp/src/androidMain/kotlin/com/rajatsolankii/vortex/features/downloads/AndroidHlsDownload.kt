package com.rajatsolankii.vortex.features.downloads

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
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
 * Downloads an HLS stream (.m3u8) and rebuilds it as one regular MP4:
 * - picks the highest-bandwidth variant plus its separate audio rendition (when the stream keeps
 *   audio in its own playlist) and its subtitle renditions;
 * - stores every media segment as its own file in a hidden work folder (decrypting AES-128), so a
 *   paused download resumes from the last finished segment;
 * - remuxes the segments with MediaExtractor/MediaMuxer, which gives the file a real duration,
 *   seeking and the audio track. Gluing segments together instead breaks streams whose segments
 *   are self-contained MP4 files: the player then only sees the first few seconds.
 * Subtitle renditions are saved next to the video for offline playback.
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
    val workDir = hlsWorkDirectory(directory, item.fileName)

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
    var audioRendition: HlsRendition? = null
    var subtitleRenditions = emptyList<HlsRendition>()
    if (playlist.contains("#EXT-X-STREAM-INF")) {
        val master = parseHlsMasterPlaylist(playlist, playlistUrl)
        val variant = master.variants.maxByOrNull { it.score }
            ?: throw IOException("HLS playlist has no playable variants")
        audioRendition = master.renditions
            .filter { it.type == "AUDIO" && it.url != null && it.groupId == variant.audioGroup }
            .sortedByDescending { it.isDefault }
            .firstOrNull()
        subtitleRenditions = master.renditions
            .filter { it.type == "SUBTITLES" && it.url != null }
            .filter { variant.subtitleGroup == null || it.groupId == variant.subtitleGroup }
            .distinctBy { it.language to it.name }
        val fetched = fetchText(variant.url)
        playlistUrl = fetched.first
        playlist = fetched.second
    }
    val video = parseHlsMediaPlaylist(playlist, playlistUrl)
    if (video.segments.isEmpty()) throw IOException("HLS playlist has no segments")
    val audio = audioRendition?.url?.let { url ->
        val (audioUrl, audioText) = fetchText(url)
        parseHlsMediaPlaylist(audioText, audioUrl).takeIf { it.segments.isNotEmpty() }
    }

    onHeaders(null, null)
    check(workDir.isDirectory || workDir.mkdirs()) { "Cannot create download work folder" }
    // A single-file partial left by the previous downloader can't be resumed.
    partial.delete()
    hlsCheckpointFile(directory, item.fileName).delete()

    val tracks = listOfNotNull(HlsTrackSpec("v", video), audio?.let { HlsTrackSpec("a", it) })
    val totalSegments = tracks.sumOf { it.playlist.segments.size }
    var doneSegments = 0
    var written = 0L
    tracks.forEach { track ->
        track.playlist.segments.indices.forEach { index ->
            val file = segmentFile(workDir, track.prefix, index)
            if (file.isFile) {
                doneSegments += 1
                written += file.length()
            }
        }
    }

    fun estimatedTotal(): Long? = if (doneSegments == 0) null else written * totalSegments / doneSegments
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

    for (track in tracks) {
        val init = track.playlist.initSegment?.let { fetchBytes(it.url, it.byteRange) }
        for ((index, segment) in track.playlist.segments.withIndex()) {
            ensureActive()
            val file = segmentFile(workDir, track.prefix, index)
            if (file.isFile) continue
            val data = downloadSegment(segment)
            val temp = File(workDir, "${file.name}.tmp")
            FileOutputStream(temp).use { output ->
                // fMP4: each segment gets the init segment so every file decodes on its own.
                init?.let { output.write(it.withoutJunkPrefix()) }
                output.write(data.withoutJunkPrefix())
            }
            if (!temp.renameTo(file)) throw IOException("Could not save a downloaded segment")
            written += file.length()
            doneSegments += 1
            onProgress(written, if (doneSegments == totalSegments) written else estimatedTotal())
        }
    }

    ensureActive()
    val localVideoUri = File(directory, item.fileName).toURI().toString()
    for (subtitle in subtitleRenditions) {
        try {
            val url = subtitle.url ?: continue
            val (subUrl, subText) = fetchText(url)
            val parts = parseHlsMediaPlaylist(subText, subUrl).segments
                .map { String(fetchBytes(it.url, it.byteRange), Charsets.UTF_8) }
            val body = mergeWebVtt(parts)
            if (body.contains("-->")) {
                DownloadSubtitles.addLocalTrack(
                    localVideoUri = localVideoUri,
                    sourceUrl = url.toString(),
                    language = subtitle.language ?: subtitle.name ?: "und",
                    name = subtitle.name,
                    body = body,
                    extension = "vtt",
                )
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
        }
    }

    ensureActive()
    val videoFiles = video.segments.indices.map { segmentFile(workDir, "v", it) }
    val audioFiles = audio?.segments?.indices?.map { segmentFile(workDir, "a", it) }
    val remuxed = try {
        remuxHlsSegments(
            output = partial,
            video = HlsRemuxInput(videoFiles, video.segments.map { it.durationUs }, audioOnly = false),
            audio = audio?.let { HlsRemuxInput(audioFiles.orEmpty(), it.segments.map { s -> s.durationUs }, audioOnly = true) },
        )
        true
    } catch (error: Exception) {
        false
    }
    if (!remuxed) {
        // A codec the platform muxer can't write: fall back to joining the video segments.
        partial.delete()
        FileOutputStream(partial).use { output ->
            videoFiles.forEach { file ->
                file.inputStream().use { input ->
                    input.skip(mediaDataOffset(file))
                    input.copyTo(output)
                }
            }
        }
    }
    // Give the file its final name before the slow cleanup: if the job is stopped during the
    // cleanup, the retry finds the finished file instead of starting the download again.
    val destination = File(directory, item.fileName)
    if (!partial.renameTo(destination)) throw IOException("Could not finalize the downloaded file")
    onProgress(destination.length(), destination.length())
    workDir.deleteRecursively()
    return destination
}

private data class HlsTrackSpec(val prefix: String, val playlist: HlsMediaPlaylist)

private fun segmentFile(workDir: File, prefix: String, index: Int): File =
    File(workDir, "$prefix${index.toString().padStart(6, '0')}.seg")

/** Hidden folder holding the segments of an HLS download until they are remuxed. */
internal fun hlsWorkDirectory(directory: File, fileName: String) = File(directory, ".$fileName.hls")

/** Joins WebVTT segments into one file, keeping only the first header. */
internal fun mergeWebVtt(parts: List<String>): String = buildString {
    parts.forEachIndexed { index, raw ->
        val lines = raw.replace("\r\n", "\n").trimStart('﻿').lines()
        val body = when {
            index == 0 -> lines.filterNot { it.startsWith("X-TIMESTAMP-MAP") }
            lines.firstOrNull()?.startsWith("WEBVTT") == true -> {
                val headerEnd = lines.indexOfFirst { it.isBlank() }.takeIf { it >= 0 } ?: lines.size
                lines.drop(headerEnd)
            }
            else -> lines
        }
        append(body.joinToString("\n").trim())
        append("\n\n")
    }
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
    val durationUs: Long = 0L,
)

internal data class HlsVariant(
    val url: HttpUrl,
    val score: Long,
    val audioGroup: String?,
    val subtitleGroup: String?,
)

internal data class HlsRendition(
    val type: String,
    val groupId: String?,
    val url: HttpUrl?,
    val language: String?,
    val name: String?,
    val isDefault: Boolean,
)

internal data class HlsMasterPlaylist(val variants: List<HlsVariant>, val renditions: List<HlsRendition>)

internal fun parseHlsMasterPlaylist(playlist: String, baseUrl: HttpUrl): HlsMasterPlaylist {
    val variants = mutableListOf<HlsVariant>()
    val renditions = mutableListOf<HlsRendition>()
    var pending: Map<String, String>? = null
    for (line in playlist.lineSequence().map(String::trim)) {
        when {
            line.startsWith("#EXT-X-MEDIA:") -> {
                val attrs = parseHlsAttributes(line.substringAfter(':'))
                renditions += HlsRendition(
                    type = attrs["TYPE"].orEmpty().uppercase(),
                    groupId = attrs["GROUP-ID"],
                    url = attrs["URI"]?.let { baseUrl.resolve(it) },
                    language = attrs["LANGUAGE"],
                    name = attrs["NAME"],
                    isDefault = attrs["DEFAULT"].equals("YES", ignoreCase = true),
                )
            }
            line.startsWith("#EXT-X-STREAM-INF:") -> pending = parseHlsAttributes(line.substringAfter(':'))
            line.isNotEmpty() && !line.startsWith("#") && pending != null -> {
                val attrs = pending ?: emptyMap()
                pending = null
                val url = baseUrl.resolve(line) ?: continue
                val bandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: attrs["AVERAGE-BANDWIDTH"]?.toLongOrNull() ?: 0L
                val pixels = attrs["RESOLUTION"]?.split('x')?.let { parts ->
                    (parts.getOrNull(0)?.toLongOrNull() ?: 0L) * (parts.getOrNull(1)?.toLongOrNull() ?: 0L)
                } ?: 0L
                variants += HlsVariant(
                    url = url,
                    score = bandwidth * 1_000_000L + pixels.coerceAtMost(999_999L),
                    audioGroup = attrs["AUDIO"],
                    subtitleGroup = attrs["SUBTITLES"],
                )
            }
        }
    }
    return HlsMasterPlaylist(variants, renditions)
}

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
    var pendingDurationUs = 0L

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
            line.startsWith("#EXTINF") -> {
                expectSegment = true
                pendingDurationUs = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull()
                    ?.let { (it * 1_000_000).toLong() } ?: 0L
            }
            line.isNotEmpty() && !line.startsWith("#") && expectSegment -> {
                val url = baseUrl.resolve(line) ?: throw IOException("Invalid HLS segment URI")
                segments += HlsSegment(
                    url = url,
                    sequence = sequence,
                    byteRange = pendingRange,
                    key = key,
                    durationUs = pendingDurationUs,
                )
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

/** Drops junk some hosts put in front of segments (often a fake PNG header). */
private fun ByteArray.withoutJunkPrefix(): ByteArray {
    val offset = mediaDataOffset(copyOfRange(0, minOf(size, 256 * 1024)))
    return if (offset == 0) this else copyOfRange(offset, size)
}
