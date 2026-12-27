package com.rajatsolankii.vortex.features.downloads

import com.rajatsolankii.vortex.features.player.PlayerPlaybackNetworking
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal const val MAX_CONCURRENT_SEGMENTS = 4
internal const val MAX_AUTO_HEIGHT_PIXELS = 1920L * 1080L
internal const val MAX_AUTO_BANDWIDTH_BPS = 5_000_000L
private const val MAX_SUBTITLE_RENDITIONS = 3

/**
 * Downloads an HLS stream (.m3u8 or disguised playlist) and rebuilds it as one regular MP4:
 * - picks the best variant up to 1080p / 5 Mbps (avoiding accidental multi-GB 4K downloads on mobile)
 *   plus its separate audio rendition and up to [MAX_SUBTITLE_RENDITIONS] matching subtitle tracks;
 * - stores every media segment as its own file in [workDirectory] (decrypting AES-128), downloading
 *   up to [MAX_CONCURRENT_SEGMENTS] at a time so transfers are fast and resumable;
 * - remuxes the segments with MediaExtractor/MediaMuxer into a real seekable MP4 with audio.
 */
internal suspend fun CoroutineScope.transferHlsDownload(
    item: DownloadItem,
    directory: File,
    client: OkHttpClient,
    registerCall: (Call) -> Unit,
    onHeaders: (totalBytes: Long?, validator: String?) -> Unit,
    onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    workDirectory: File = directory,
    unregisterCall: (Call) -> Unit = {},
): File {
    val partial = File(workDirectory, "${item.fileName}.part")
    val workDir = hlsWorkDirectory(workDirectory, item.fileName)
    val hasUserAgent = item.sourceHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }

    fun <T> useCall(url: HttpUrl, range: LongRange? = null, block: (Response) -> T): T {
        val request = Request.Builder().url(url).apply {
            item.sourceHeaders.forEach { (key, value) ->
                if (!key.equals("Range", true) && !key.equals("If-Range", true) &&
                    !key.equals("Accept-Encoding", true)) header(key, value)
            }
            if (!hasUserAgent) header("User-Agent", PlayerPlaybackNetworking.DEFAULT_USER_AGENT)
            header("Accept-Encoding", "identity")
            if (range != null) header("Range", "bytes=${range.first}-${range.last}")
        }.build()
        val call = client.newCall(request)
        registerCall(call)
        return try {
            ensureActive()
            call.execute().use { response ->
                if (!response.isSuccessful) throw DownloadHttpException(response.code)
                block(response)
            }
        } finally {
            unregisterCall(call)
        }
    }

    suspend fun <T> withRetry(block: () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (error: IOException) {
                ensureActive()
                val retryable = error !is DownloadHttpException ||
                    error.statusCode == 408 || error.statusCode == 429 || error.statusCode in 500..599
                if (!retryable || ++attempt >= 3) throw error
                delay(1_000L * attempt)
            }
        }
    }

    suspend fun fetchText(url: HttpUrl): Pair<HttpUrl, String> = withRetry {
        useCall(url) { response ->
            response.request.url to (response.body?.string() ?: throw IOException("Playlist response is empty"))
        }
    }

    suspend fun fetchBytes(url: HttpUrl, range: LongRange? = null): ByteArray = withRetry {
        useCall(url, range) { response ->
            val raw = response.body?.bytes() ?: throw IOException("Segment response is empty")
            if (range != null && response.code == 200) {
                val start = range.first.toInt().coerceIn(0, raw.size)
                val endInclusive = range.last.toInt().coerceIn(start, (raw.size - 1).coerceAtLeast(start))
                if (start < raw.size) raw.copyOfRange(start, endInclusive + 1) else ByteArray(0)
            } else {
                raw
            }
        }
    }

    val sourceUrl = item.sourceUrl.toHttpUrlOrNull() ?: throw NonRetryableDownloadException("Invalid HLS playlist URL")
    var (playlistUrl, playlist) = fetchText(sourceUrl)
    if (!playlist.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")) {
        throw NonRetryableDownloadException("Stream is not a valid HLS playlist")
    }
    var audioRendition: HlsRendition? = null
    var subtitleRenditions = emptyList<HlsRendition>()
    if (playlist.contains("#EXT-X-STREAM-INF")) {
        val master = parseHlsMasterPlaylist(playlist, playlistUrl)
        val variant = selectPreferredHlsVariant(master.variants)
            ?: throw NonRetryableDownloadException("HLS playlist has no playable variants")
        audioRendition = selectHlsAudioRendition(master, variant)
        runCatching {
            android.util.Log.i(
                "AndroidHlsDownload",
                "Selected variant audioGroup=${variant.audioGroup} " +
                    "externalAudio=${audioRendition?.url != null} " +
                    "audioLang=${audioRendition?.language} " +
                    "totalAudioRenditions=${master.renditions.count { it.type == "AUDIO" }}",
            )
        }
        subtitleRenditions = selectPreferredSubtitleRenditions(
            renditions = master.renditions,
            subtitleGroup = variant.subtitleGroup,
        )
        val fetched = fetchText(variant.url)
        playlistUrl = fetched.first
        playlist = fetched.second
    }
    val video = parseHlsMediaPlaylist(playlist, playlistUrl)
    if (video.segments.isEmpty()) throw NonRetryableDownloadException("HLS playlist has no segments")
    val audio = audioRendition?.url?.let { url ->
        val (audioUrl, audioText) = fetchText(url)
        parseHlsMediaPlaylist(audioText, audioUrl).takeIf { it.segments.isNotEmpty() }
            ?: throw NonRetryableDownloadException("HLS audio playlist has no segments")
    }

    onHeaders(null, null)
    check(workDir.isDirectory || workDir.mkdirs()) { "Cannot create download work folder" }
    // A single-file partial left by the previous downloader can't be resumed.
    partial.delete()
    hlsCheckpointFile(directory, item.fileName).delete()
    hlsCheckpointFile(workDirectory, item.fileName).delete()

    val tracks = listOfNotNull(HlsTrackSpec("v", video), audio?.let { HlsTrackSpec("a", it) })
    val totalSegments = tracks.sumOf { it.playlist.segments.size }
    val doneSegments = AtomicInteger(0)
    val written = AtomicLong(0L)
    tracks.forEach { track ->
        track.playlist.segments.indices.forEach { index ->
            val file = segmentFile(workDir, track.prefix, index)
            if (file.isFile) {
                doneSegments.incrementAndGet()
                written.addAndGet(file.length())
            }
        }
    }

    fun estimatedTotal(): Long? {
        val done = doneSegments.get()
        return if (done == 0) null else written.get() * totalSegments / done
    }
    onProgress(written.get(), estimatedTotal())

    val keyCache = ConcurrentHashMap<String, ByteArray>()
    suspend fun resolveKey(key: HlsKey): ByteArray =
        keyCache[key.url.toString()] ?: fetchBytes(key.url).also { keyCache[key.url.toString()] = it }

    suspend fun downloadSegment(segment: HlsSegment): ByteArray {
        val raw = fetchBytes(segment.url, segment.byteRange)
        val key = segment.key ?: return raw
        val keyBytes = resolveKey(key)
        return decryptAes128(raw, keyBytes, key.iv ?: sequenceIv(segment.sequence))
    }

    val cleanVideoInitBytes: ByteArray?
    var computedVideoInit: ByteArray? = null
    val semaphore = Semaphore(MAX_CONCURRENT_SEGMENTS)

    for (track in tracks) {
        val needsInit = track.playlist.initSegment != null &&
            track.playlist.segments.indices.any { !segmentFile(workDir, track.prefix, it).isFile }
        val cleanInit = if (needsInit || (track.prefix == "v" && track.playlist.initSegment != null)) {
            track.playlist.initSegment?.let { init ->
                val rawInit = fetchBytes(init.url, init.byteRange)
                val decrypted = init.key?.let { key ->
                    decryptAes128(rawInit, resolveKey(key), key.iv ?: sequenceIv(0L))
                } ?: rawInit
                decrypted.withoutJunkPrefix()
            }
        } else null
        if (track.prefix == "v") computedVideoInit = cleanInit

        coroutineScope {
            track.playlist.segments.withIndex().mapNotNull { (index, segment) ->
                val file = segmentFile(workDir, track.prefix, index)
                if (file.isFile) return@mapNotNull null
                async {
                    semaphore.withPermit {
                        ensureActive()
                        val data = downloadSegment(segment)
                        val temp = File(workDir, "${file.name}.tmp")
                        FileOutputStream(temp).use { output ->
                            // fMP4: each segment gets the init segment so every file decodes on its own.
                            cleanInit?.let(output::write)
                            output.write(data.withoutJunkPrefix())
                        }
                        if (!temp.renameTo(file)) {
                            if (file.exists()) file.delete()
                            if (!temp.renameTo(file)) {
                                temp.delete()
                                throw IOException("Could not save a downloaded segment")
                            }
                        }
                        val totalWritten = written.addAndGet(file.length())
                        val done = doneSegments.incrementAndGet()
                        onProgress(totalWritten, if (done == totalSegments) totalWritten else estimatedTotal())
                    }
                }
            }.awaitAll()
        }
    }
    cleanVideoInitBytes = computedVideoInit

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
    var remuxError: Exception? = null
    val remuxed = try {
        remuxHlsSegments(
            output = partial,
            video = HlsRemuxInput(videoFiles, video.segments.map { it.durationUs }, audioOnly = false),
            audio = audio?.let { HlsRemuxInput(audioFiles.orEmpty(), it.segments.map { s -> s.durationUs }, audioOnly = true) },
        )
        true
    } catch (error: Exception) {
        remuxError = error
        runCatching { android.util.Log.w("AndroidHlsDownload", "Remux failed for ${item.fileName}", error) }
        false
    }
    if (!remuxed) {
        if (audio != null) {
            partial.delete()
            throw NonRetryableDownloadException(
                "Could not combine video and audio tracks (${remuxError?.message ?: "unsupported codec"})",
                remuxError,
            )
        }
        // A codec the platform muxer can't write: join video segments cleanly.
        partial.delete()
        val initPrefix = cleanVideoInitBytes
        FileOutputStream(partial).use { output ->
            if (initPrefix != null) output.write(initPrefix)
            videoFiles.forEach { file ->
                file.inputStream().use { input ->
                    val skipBytes = if (initPrefix != null) initPrefix.size.toLong() else mediaDataOffset(file)
                    if (skipBytes > 0L) skipFully(input, skipBytes)
                    input.copyTo(output)
                }
            }
        }
    }
    // Give the file its final name before the slow cleanup: if the job is stopped during the
    // cleanup, the retry finds the finished file instead of starting the download again.
    val destination = File(directory, item.fileName)
    if (!moveDownloadFile(partial, destination)) throw IOException("Could not finalize the downloaded file")
    onProgress(destination.length(), destination.length())
    workDir.deleteRecursively()
    return destination
}

internal fun skipFully(input: java.io.InputStream, bytes: Long) {
    var remaining = bytes
    while (remaining > 0L) {
        val skipped = input.skip(remaining)
        if (skipped > 0L) {
            remaining -= skipped
        } else if (input.read() == -1) {
            break
        } else {
            remaining -= 1L
        }
    }
}

private fun selectPreferredSubtitleRenditions(
    renditions: List<HlsRendition>,
    subtitleGroup: String?,
): List<HlsRendition> {
    val deviceLang = runCatching { Locale.getDefault().language.lowercase() }.getOrDefault("en")
    return renditions
        .filter { it.type == "SUBTITLES" && it.url != null }
        .filter { subtitleGroup == null || it.groupId == subtitleGroup }
        .distinctBy { it.language to it.name }
        .sortedByDescending { sub ->
            val lang = sub.language?.lowercase().orEmpty()
            when {
                sub.isDefault -> 3
                lang == deviceLang || lang.startsWith("$deviceLang-") -> 2
                lang == "en" || lang.startsWith("en-") || lang == "eng" -> 1
                else -> 0
            }
        }
        .filterIndexed { index, sub ->
            val lang = sub.language?.lowercase().orEmpty()
            index < MAX_SUBTITLE_RENDITIONS && (
                sub.isDefault ||
                    lang == deviceLang || lang.startsWith("$deviceLang-") ||
                    lang == "en" || lang.startsWith("en-") || lang == "eng" ||
                    index == 0
                )
        }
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
    val bandwidth: Long = 0L,
    val pixels: Long = 0L,
)

internal data class HlsRendition(
    val type: String,
    val groupId: String?,
    val url: HttpUrl?,
    val language: String?,
    val name: String?,
    val isDefault: Boolean,
    val isAutoSelect: Boolean = false,
)

internal fun selectHlsAudioRendition(
    master: HlsMasterPlaylist,
    variant: HlsVariant,
    deviceLanguage: String = runCatching { Locale.getDefault().language.lowercase() }.getOrDefault("en"),
): HlsRendition? {
    val allAudio = master.renditions.filter { it.type == "AUDIO" }
    if (allAudio.isEmpty()) return null
    val groupMatches = if (!variant.audioGroup.isNullOrBlank()) {
        allAudio.filter { it.groupId == variant.audioGroup }
    } else {
        emptyList()
    }
    val candidates = when {
        groupMatches.isNotEmpty() -> {
            // A default rendition without a URI means the default audio is muxed into the variant.
            if (groupMatches.any { it.url == null && it.isDefault }) return null
            groupMatches.filter { it.url != null }
        }
        allAudio.any { it.url == null && it.isDefault } -> return null
        else -> allAudio.filter { it.url != null }
    }
    return candidates.maxByOrNull { audio ->
        val lang = audio.language?.lowercase().orEmpty()
        when {
            audio.isDefault -> 50
            audio.isAutoSelect && (lang == deviceLanguage || lang.startsWith("$deviceLanguage-")) -> 45
            lang == deviceLanguage || lang.startsWith("$deviceLanguage-") -> 40
            audio.isAutoSelect && (lang == "en" || lang.startsWith("en-") || lang == "eng") -> 35
            lang == "en" || lang.startsWith("en-") || lang == "eng" -> 30
            audio.isAutoSelect && (lang == "ja" || lang.startsWith("ja-") || lang == "jpn") -> 25
            lang == "ja" || lang.startsWith("ja-") || lang == "jpn" -> 20
            audio.isAutoSelect -> 10
            else -> 0
        }
    }
}

internal data class HlsMasterPlaylist(val variants: List<HlsVariant>, val renditions: List<HlsRendition>)

internal fun selectPreferredHlsVariant(variants: List<HlsVariant>): HlsVariant? {
    if (variants.isEmpty()) return null
    val capped = variants.filter { variant ->
        val fitsResolution = variant.pixels <= 0L || variant.pixels <= MAX_AUTO_HEIGHT_PIXELS
        val fitsBandwidth = variant.bandwidth <= 0L || variant.bandwidth <= MAX_AUTO_BANDWIDTH_BPS
        fitsResolution && fitsBandwidth
    }
    return if (capped.isNotEmpty()) {
        capped.maxByOrNull { it.score }
    } else {
        variants.minByOrNull { it.score }
    }
}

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
                    isAutoSelect = attrs["AUTOSELECT"].equals("YES", ignoreCase = true),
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
                    bandwidth = bandwidth,
                    pixels = pixels,
                )
            }
        }
    }
    return HlsMasterPlaylist(variants, renditions)
}

internal data class HlsInitSegment(val url: HttpUrl, val byteRange: LongRange?, val key: HlsKey? = null)

internal data class HlsMediaPlaylist(
    val segments: List<HlsSegment>,
    val initSegment: HlsInitSegment?,
)

/** Picks the best variant up to 1080p / 5 Mbps (or smallest above if none fit). */
internal fun selectHlsVariant(playlist: String, baseUrl: HttpUrl): HttpUrl? =
    selectPreferredHlsVariant(parseHlsMasterPlaylist(playlist, baseUrl).variants)?.url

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
                    else -> throw NonRetryableDownloadException("This stream uses ${attrs["METHOD"]} encryption and can't be downloaded")
                }
            }
            line.startsWith("#EXT-X-MAP:") -> if (initSegment == null) {
                val attrs = parseHlsAttributes(line.substringAfter(':'))
                val uri = attrs["URI"]
                if (uri != null) {
                    initSegment = HlsInitSegment(
                        url = baseUrl.resolve(uri) ?: throw IOException("Invalid HLS init segment URI"),
                        byteRange = attrs["BYTERANGE"]?.let { parseRange(it, 0L) },
                        key = key,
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
internal fun ByteArray.withoutJunkPrefix(): ByteArray {
    val offset = mediaDataOffset(copyOfRange(0, minOf(size, 256 * 1024)))
    return if (offset == 0) this else copyOfRange(offset, size)
}
