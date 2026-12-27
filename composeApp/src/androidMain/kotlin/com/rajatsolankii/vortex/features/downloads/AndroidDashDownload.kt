package com.rajatsolankii.vortex.features.downloads

import com.rajatsolankii.vortex.features.player.PlayerPlaybackNetworking
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ceil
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
import org.w3c.dom.Element
import org.w3c.dom.Node

private const val MAX_DASH_SEGMENTS = 100_000

/** True when a response announces a DASH MPD manifest through its Content-Type. */
internal fun Response.isDashManifestResponse(): Boolean {
    val type = header("Content-Type")?.lowercase().orEmpty()
    return "dash+xml" in type || "application/mpd" in type
}

internal data class DashSegment(
    val url: HttpUrl,
    val byteRange: LongRange? = null,
    val durationUs: Long = 0L,
)

internal data class DashTrack(
    val id: String,
    val kind: String,
    val mimeType: String,
    val codecs: String,
    val language: String?,
    val bandwidth: Long,
    val pixels: Long,
    val hasContentProtection: Boolean,
    val initSegment: DashSegment?,
    val segments: List<DashSegment>,
    val singleFile: Boolean = false,
)

internal data class DashManifest(
    val isDynamic: Boolean,
    val videoTracks: List<DashTrack>,
    val audioTracks: List<DashTrack>,
)

/**
 * Downloads a non-DRM VOD DASH stream (.mpd or disguised XML manifest) and rebuilds it as one
 * seekable MP4:
 * - picks the best video representation up to 1080p / 5 Mbps (preferring H.264 MP4) plus the
 *   matching audio representation (preferring AAC MP4 and device/English language);
 * - stores segmented tracks resumable in [workDirectory] (up to [MAX_CONCURRENT_SEGMENTS] at once)
 *   and streams single-file `SegmentBase` tracks straight to disk with `Range` resume;
 * - remuxes video and audio with [remuxHlsSegments] into a single MP4.
 */
internal suspend fun CoroutineScope.transferDashDownload(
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

    fun <T> useCall(url: HttpUrl, rangeHeader: String? = null, block: (Response) -> T): T {
        val request = Request.Builder().url(url).apply {
            item.sourceHeaders.forEach { (key, value) ->
                if (!key.equals("Range", true) && !key.equals("If-Range", true) &&
                    !key.equals("Accept-Encoding", true)
                ) {
                    header(key, value)
                }
            }
            if (!hasUserAgent) header("User-Agent", PlayerPlaybackNetworking.DEFAULT_USER_AGENT)
            header("Accept-Encoding", "identity")
            if (rangeHeader != null) header("Range", rangeHeader)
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
                val retryable = error !is NonRetryableDownloadException &&
                    (error !is DownloadHttpException ||
                        error.statusCode == 408 || error.statusCode == 429 || error.statusCode in 500..599)
                if (!retryable || ++attempt >= 3) throw error
                delay(1_000L * attempt)
            }
        }
    }

    suspend fun fetchText(url: HttpUrl): Pair<HttpUrl, String> = withRetry {
        useCall(url) { response ->
            response.request.url to (response.body?.string() ?: throw IOException("Manifest response is empty"))
        }
    }

    suspend fun fetchBytes(url: HttpUrl, range: LongRange? = null): ByteArray = withRetry {
        useCall(url, range?.let { "bytes=${it.first}-${it.last}" }) { response ->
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

    suspend fun downloadSingleFile(
        segment: DashSegment,
        targetFile: File,
        onBytes: (downloaded: Long, total: Long?) -> Unit,
    ) {
        val partFile = File(workDir, "${targetFile.name}.part")
        if (targetFile.isFile) {
            val size = targetFile.length()
            onBytes(size, size)
            return
        }
        var offset = partFile.takeIf(File::isFile)?.length() ?: 0L
        var restarted = false
        withRetry {
            while (true) {
                ensureActive()
                val rangeHeader = if (offset > 0L) "bytes=$offset-" else null
                var retryFromZero = false
                try {
                    useCall(segment.url, rangeHeader) { response ->
                        val range = response.header("Content-Range")?.let(::parseDownloadContentRange)
                        val resumed = response.code == 206
                        if (resumed && (range == null || range.first != offset)) {
                            throw IOException("Server returned an invalid download range")
                        }
                        val startingBytes = if (resumed) offset else 0L
                        val body = response.body ?: throw IOException("Track response is empty")
                        val contentLength = body.contentLength().takeIf { it >= 0L }
                        val totalBytes = range?.second ?: contentLength?.let { startingBytes + it }
                        var downloaded = startingBytes
                        onBytes(downloaded, totalBytes)
                        FileOutputStream(partFile, resumed && offset > 0L).use { output ->
                            body.byteStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    ensureActive()
                                    val size = input.read(buffer)
                                    if (size == -1) break
                                    output.write(buffer, 0, size)
                                    downloaded += size
                                    onBytes(downloaded, totalBytes)
                                }
                            }
                            output.fd.sync()
                        }
                        if (totalBytes != null && downloaded != totalBytes) {
                            throw IOException("Download ended before all bytes were received")
                        }
                    }
                    break
                } catch (http: DownloadHttpException) {
                    if (http.statusCode == 416 && offset > 0L && !restarted) {
                        offset = 0L
                        restarted = true
                        retryFromZero = true
                    } else {
                        throw http
                    }
                }
                if (!retryFromZero) break
            }
        }
        if (!partFile.renameTo(targetFile)) {
            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.delete()
                throw IOException("Could not finalize downloaded track")
            }
        }
    }

    val sourceUrl = item.sourceUrl.toHttpUrlOrNull()
        ?: throw NonRetryableDownloadException("Invalid DASH manifest URL")
    val (manifestUrl, manifestXml) = fetchText(sourceUrl)
    val manifest = parseDashManifest(manifestXml, manifestUrl)
    if (manifest.isDynamic) {
        throw NonRetryableDownloadException("Live DASH streams can't be downloaded")
    }
    val video = selectPreferredDashVideoTrack(manifest.videoTracks)
        ?: if (manifest.videoTracks.any { it.hasContentProtection }) {
            throw NonRetryableDownloadException("This stream is DRM-protected and can't be downloaded")
        } else {
            throw NonRetryableDownloadException("DASH manifest has no playable video track")
        }
    val audio = selectPreferredDashAudioTrack(manifest.audioTracks)
    if (audio == null && manifest.audioTracks.isNotEmpty() && manifest.audioTracks.all { it.hasContentProtection }) {
        throw NonRetryableDownloadException("This stream's audio is DRM-protected and can't be downloaded")
    }

    onHeaders(null, null)
    check(workDir.isDirectory || workDir.mkdirs()) { "Cannot create download work folder" }
    partial.delete()

    val tracks = listOfNotNull(DashTrackSpec("v", video), audio?.let { DashTrackSpec("a", it) })
    val totalSegments = tracks.sumOf { it.track.segments.size }
    val doneSegments = AtomicInteger(0)
    val written = AtomicLong(0L)
    tracks.forEach { spec ->
        spec.track.segments.indices.forEach { index ->
            val file = dashSegmentFile(workDir, spec.prefix, index)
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

    var computedVideoInit: ByteArray? = null
    val semaphore = Semaphore(MAX_CONCURRENT_SEGMENTS)

    for (spec in tracks) {
        val track = spec.track
        if (track.singleFile && track.segments.size == 1) {
            val file = dashSegmentFile(workDir, spec.prefix, 0)
            val alreadyDone = file.isFile
            downloadSingleFile(track.segments.first(), file) { downloaded, total ->
                val priorCompletedBytes = tracks.filter { it.prefix != spec.prefix }.sumOf { other ->
                    other.track.segments.indices.sumOf { idx ->
                        dashSegmentFile(workDir, other.prefix, idx).takeIf(File::isFile)?.length() ?: 0L
                    }
                }
                val combinedTotal = if (tracks.size == 1) total else null
                onProgress(priorCompletedBytes + downloaded, combinedTotal)
            }
            if (!alreadyDone) {
                written.addAndGet(file.length())
                doneSegments.incrementAndGet()
            }
            continue
        }

        val needsInit = track.initSegment != null &&
            track.segments.indices.any { !dashSegmentFile(workDir, spec.prefix, it).isFile }
        val cleanInit = if (needsInit || (spec.prefix == "v" && track.initSegment != null)) {
            track.initSegment?.let { init ->
                fetchBytes(init.url, init.byteRange).withoutJunkPrefix()
            }
        } else {
            null
        }
        if (spec.prefix == "v") computedVideoInit = cleanInit

        coroutineScope {
            track.segments.withIndex().mapNotNull { (index, segment) ->
                val file = dashSegmentFile(workDir, spec.prefix, index)
                if (file.isFile) return@mapNotNull null
                async {
                    semaphore.withPermit {
                        ensureActive()
                        val data = fetchBytes(segment.url, segment.byteRange).withoutJunkPrefix()
                        val temp = File(workDir, "${file.name}.tmp")
                        FileOutputStream(temp).use { output ->
                            // fMP4: prepend the init segment unless the segment already includes its own ftyp box.
                            if (cleanInit != null && !startsWithFtypBox(data)) {
                                output.write(cleanInit)
                            }
                            output.write(data)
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

    ensureActive()
    val videoFiles = video.segments.indices.map { dashSegmentFile(workDir, "v", it) }
    val audioFiles = audio?.segments?.indices?.map { dashSegmentFile(workDir, "a", it) }
    val destination = File(directory, item.fileName)

    if (audio == null && video.singleFile && videoFiles.size == 1) {
        if (!moveDownloadFile(videoFiles.first(), destination)) {
            throw IOException("Could not finalize the downloaded file")
        }
        onProgress(destination.length(), destination.length())
        workDir.deleteRecursively()
        return destination
    }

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
        runCatching { android.util.Log.w("AndroidDashDownload", "Remux failed for ${item.fileName}", error) }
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
        partial.delete()
        val initPrefix = computedVideoInit
        FileOutputStream(partial).use { output ->
            if (initPrefix != null) output.write(initPrefix)
            videoFiles.forEach { file ->
                file.inputStream().use { input ->
                    val skipBytes = if (initPrefix != null && fileStartsWith(file, initPrefix)) {
                        initPrefix.size.toLong()
                    } else {
                        mediaDataOffset(file)
                    }
                    if (skipBytes > 0L) skipFully(input, skipBytes)
                    input.copyTo(output)
                }
            }
        }
    }

    if (!moveDownloadFile(partial, destination)) throw IOException("Could not finalize the downloaded file")
    onProgress(destination.length(), destination.length())
    workDir.deleteRecursively()
    return destination
}

private fun fileStartsWith(file: File, prefix: ByteArray): Boolean {
    if (file.length() < prefix.size) return false
    val head = ByteArray(prefix.size)
    file.inputStream().use { input ->
        var read = 0
        while (read < head.size) {
            val n = input.read(head, read, head.size - read)
            if (n < 0) return false
            read += n
        }
    }
    return head.contentEquals(prefix)
}

private data class DashTrackSpec(val prefix: String, val track: DashTrack)

private fun dashSegmentFile(workDir: File, prefix: String, index: Int): File =
    File(workDir, "$prefix${index.toString().padStart(6, '0')}.seg")

internal fun selectPreferredDashVideoTrack(tracks: List<DashTrack>): DashTrack? {
    val playable = tracks.filter { !it.hasContentProtection && it.segments.isNotEmpty() }
    if (playable.isEmpty()) return null
    val capped = playable.filter { track ->
        val fitsResolution = track.pixels <= 0L || track.pixels <= MAX_AUTO_HEIGHT_PIXELS
        val fitsBandwidth = track.bandwidth <= 0L || track.bandwidth <= MAX_AUTO_BANDWIDTH_BPS
        fitsResolution && fitsBandwidth
    }
    val pool = capped.ifEmpty { playable }
    return if (capped.isNotEmpty()) {
        pool.maxWithOrNull(
            compareBy<DashTrack> { videoCodecRank(it) }
                .thenBy { it.bandwidth }
                .thenBy { it.pixels },
        )
    } else {
        pool.minWithOrNull(
            compareBy<DashTrack> { it.bandwidth.takeIf { b -> b > 0L } ?: Long.MAX_VALUE }
                .thenBy { it.pixels.takeIf { p -> p > 0L } ?: Long.MAX_VALUE },
        )
    }
}

private fun videoCodecRank(track: DashTrack): Int {
    val codec = track.codecs.lowercase()
    val mime = track.mimeType.lowercase()
    return when {
        ("mp4" in mime || mime.isBlank()) && (codec.startsWith("avc") || codec.startsWith("h264")) -> 4
        "mp4" in mime && (codec.startsWith("hvc") || codec.startsWith("hev")) -> 3
        "mp4" in mime && codec.startsWith("av01") -> 2
        "mp4" in mime -> 1
        else -> 0
    }
}

internal fun selectPreferredDashAudioTrack(
    tracks: List<DashTrack>,
    deviceLanguage: String = runCatching { Locale.getDefault().language.lowercase() }.getOrDefault("en"),
): DashTrack? {
    val playable = tracks.filter { !it.hasContentProtection && it.segments.isNotEmpty() }
    if (playable.isEmpty()) return null
    return playable.maxWithOrNull(
        compareBy<DashTrack> { audioCodecRank(it) }
            .thenBy {
                val lang = it.language?.lowercase().orEmpty()
                when {
                    lang == deviceLanguage || lang.startsWith("$deviceLanguage-") -> 30
                    lang == "en" || lang.startsWith("en-") || lang == "eng" -> 20
                    lang == "ja" || lang.startsWith("ja-") || lang == "jpn" -> 10
                    else -> 0
                }
            }
            .thenBy { it.bandwidth },
    )
}

private fun audioCodecRank(track: DashTrack): Int {
    val codec = track.codecs.lowercase()
    val mime = track.mimeType.lowercase()
    return when {
        ("mp4" in mime || mime.isBlank()) && (codec.startsWith("mp4a") || codec.isBlank()) -> 3
        "mp4" in mime -> 2
        codec.startsWith("opus") -> 1
        else -> 0
    }
}

internal fun parseDashManifest(xml: String, baseUrl: HttpUrl): DashManifest {
    val trimmed = xml.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    if (trimmed.isEmpty() || ("<MPD" !in trimmed && !trimmed.startsWith("<?xml", ignoreCase = true))) {
        throw NonRetryableDownloadException("Stream is not a valid DASH manifest")
    }
    val document = try {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            runCatching { setFeature("http://javax.xml.XMLConstants/feature/secure-processing", true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        factory.newDocumentBuilder().parse(ByteArrayInputStream(trimmed.toByteArray(Charsets.UTF_8)))
    } catch (error: Exception) {
        throw NonRetryableDownloadException("Stream is not a valid DASH manifest", error)
    }

    val mpd = document.documentElement
        ?: throw NonRetryableDownloadException("Stream is not a valid DASH manifest")
    if (localTagName(mpd) != "MPD") {
        throw NonRetryableDownloadException("Stream is not a valid DASH manifest")
    }
    val isDynamic = mpd.getAttribute("type").equals("dynamic", ignoreCase = true)
    val mpdDurationUs = parseIso8601DurationUs(mpd.getAttribute("mediaPresentationDuration"))
    val mpdBaseUrl = resolveBaseUrl(mpd, baseUrl)

    val periods = directChildren(mpd, "Period")
    if (periods.isEmpty()) {
        throw NonRetryableDownloadException("DASH manifest has no playable periods")
    }
    // Prefer the longest period so bumper/ad periods are skipped on multi-period VOD manifests.
    val selectedPeriod = if (periods.size == 1) {
        periods.first()
    } else {
        periods.maxByOrNull { period ->
            parseIso8601DurationUs(period.getAttribute("duration")) ?: mpdDurationUs ?: 0L
        } ?: periods.first()
    }
    val periodDurationUs = parseIso8601DurationUs(selectedPeriod.getAttribute("duration"))
        ?: mpdDurationUs
        ?: 0L
    val periodBaseUrl = resolveBaseUrl(selectedPeriod, mpdBaseUrl)
    val periodTemplate = directChildren(selectedPeriod, "SegmentTemplate").firstOrNull()
    val periodList = directChildren(selectedPeriod, "SegmentList").firstOrNull()

    val videoTracks = mutableListOf<DashTrack>()
    val audioTracks = mutableListOf<DashTrack>()

    for (adaptation in directChildren(selectedPeriod, "AdaptationSet")) {
        val adaptBaseUrl = resolveBaseUrl(adaptation, periodBaseUrl)
        val adaptMime = adaptation.getAttribute("mimeType")
        val adaptContentType = adaptation.getAttribute("contentType")
        val adaptCodecs = adaptation.getAttribute("codecs")
        val adaptLang = adaptation.getAttribute("lang").takeIf { it.isNotBlank() }
        val adaptWidth = adaptation.getAttribute("width").toLongOrNull() ?: 0L
        val adaptHeight = adaptation.getAttribute("height").toLongOrNull() ?: 0L
        val adaptHasDrm = directChildren(adaptation, "ContentProtection").isNotEmpty()
        val adaptTemplate = mergeTemplateSpec(
            parseSegmentTemplate(periodTemplate),
            directChildren(adaptation, "SegmentTemplate").firstOrNull(),
        )
        val adaptList = directChildren(adaptation, "SegmentList").firstOrNull() ?: periodList

        for (rep in directChildren(adaptation, "Representation")) {
            val repBaseUrl = resolveBaseUrl(rep, adaptBaseUrl)
            val id = rep.getAttribute("id")
            val mimeType = rep.getAttribute("mimeType").ifBlank { adaptMime }
            val contentType = rep.getAttribute("contentType").ifBlank { adaptContentType }
            val codecs = rep.getAttribute("codecs").ifBlank { adaptCodecs }
            val kind = classifyDashKind(contentType, mimeType, codecs) ?: continue
            val bandwidth = rep.getAttribute("bandwidth").toLongOrNull() ?: 0L
            val width = rep.getAttribute("width").toLongOrNull() ?: adaptWidth
            val height = rep.getAttribute("height").toLongOrNull() ?: adaptHeight
            val hasDrm = adaptHasDrm || directChildren(rep, "ContentProtection").isNotEmpty()

            val repTemplate = mergeTemplateSpec(
                adaptTemplate,
                directChildren(rep, "SegmentTemplate").firstOrNull(),
            )
            val repList = directChildren(rep, "SegmentList").firstOrNull() ?: adaptList

            val parsed = when {
                repTemplate?.media != null -> buildTemplateSegments(
                    spec = repTemplate,
                    baseUrl = repBaseUrl,
                    repId = id,
                    bandwidth = bandwidth,
                    periodDurationUs = periodDurationUs,
                )
                repList != null -> buildListSegments(repList, repBaseUrl)
                else -> ParsedTrackSegments(
                    initSegment = null,
                    segments = listOf(DashSegment(url = repBaseUrl, durationUs = periodDurationUs)),
                    singleFile = true,
                )
            } ?: continue

            val track = DashTrack(
                id = id,
                kind = kind,
                mimeType = mimeType,
                codecs = codecs,
                language = adaptLang,
                bandwidth = bandwidth,
                pixels = if (width > 0L && height > 0L) width * height else 0L,
                hasContentProtection = hasDrm,
                initSegment = parsed.initSegment,
                segments = parsed.segments,
                singleFile = parsed.singleFile,
            )
            if (kind == "video") videoTracks += track else audioTracks += track
        }
    }

    return DashManifest(
        isDynamic = isDynamic,
        videoTracks = videoTracks,
        audioTracks = audioTracks,
    )
}

private data class ParsedTrackSegments(
    val initSegment: DashSegment?,
    val segments: List<DashSegment>,
    val singleFile: Boolean = false,
)

private data class DashTimelineEntry(
    val startTime: Long?,
    val duration: Long,
    val repeat: Long,
)

private data class SegmentTemplateSpec(
    val media: String?,
    val initialization: String?,
    val timescale: Long,
    val startNumber: Long,
    val duration: Long?,
    val timeline: List<DashTimelineEntry>?,
)

private fun parseSegmentTemplate(element: Element?): SegmentTemplateSpec? {
    if (element == null) return null
    val timeline = directChildren(element, "SegmentTimeline").firstOrNull()?.let { tl ->
        directChildren(tl, "S").mapNotNull { s ->
            val d = s.getAttribute("d").toLongOrNull()?.takeIf { it > 0L } ?: return@mapNotNull null
            DashTimelineEntry(
                startTime = s.getAttribute("t").toLongOrNull(),
                duration = d,
                repeat = s.getAttribute("r").toLongOrNull() ?: 0L,
            )
        }
    }
    return SegmentTemplateSpec(
        media = element.getAttribute("media").takeIf { it.isNotBlank() },
        initialization = element.getAttribute("initialization").takeIf { it.isNotBlank() },
        timescale = element.getAttribute("timescale").toLongOrNull()?.takeIf { it > 0L } ?: 1L,
        startNumber = element.getAttribute("startNumber").toLongOrNull() ?: 1L,
        duration = element.getAttribute("duration").toLongOrNull()?.takeIf { it > 0L },
        timeline = timeline,
    )
}

private fun mergeTemplateSpec(parent: SegmentTemplateSpec?, childElement: Element?): SegmentTemplateSpec? {
    val child = parseSegmentTemplate(childElement) ?: return parent
    if (parent == null) return child
    return SegmentTemplateSpec(
        media = child.media ?: parent.media,
        initialization = child.initialization ?: parent.initialization,
        timescale = if (childElement?.hasAttribute("timescale") == true) child.timescale else parent.timescale,
        startNumber = if (childElement?.hasAttribute("startNumber") == true) child.startNumber else parent.startNumber,
        duration = child.duration ?: parent.duration,
        timeline = child.timeline ?: parent.timeline,
    )
}

private fun buildTemplateSegments(
    spec: SegmentTemplateSpec,
    baseUrl: HttpUrl,
    repId: String,
    bandwidth: Long,
    periodDurationUs: Long,
): ParsedTrackSegments? {
    val mediaTemplate = spec.media ?: return null
    val initSegment = spec.initialization?.let { tpl ->
        val resolved = expandDashTemplate(tpl, repId = repId, bandwidth = bandwidth, number = spec.startNumber, time = 0L)
        baseUrl.resolve(resolved)?.let { DashSegment(it) }
    }
    val segments = mutableListOf<DashSegment>()
    val timeline = spec.timeline
    if (!timeline.isNullOrEmpty()) {
        var cursorTime = 0L
        var number = spec.startNumber
        val periodEndTicks = if (periodDurationUs > 0L) {
            (periodDurationUs.toDouble() * spec.timescale.toDouble() / 1_000_000.0).toLong()
        } else {
            0L
        }
        for (i in timeline.indices) {
            val entry = timeline[i]
            if (entry.startTime != null) cursorTime = entry.startTime
            val repeatCount = if (entry.repeat >= 0L) {
                entry.repeat
            } else {
                val endTick = timeline.getOrNull(i + 1)?.startTime ?: periodEndTicks
                val remaining = (endTick - cursorTime).coerceAtLeast(entry.duration)
                (ceil(remaining.toDouble() / entry.duration.toDouble()).toLong() - 1L).coerceAtLeast(0L)
            }
            val durationUs = entry.duration * 1_000_000L / spec.timescale
            for (r in 0L..repeatCount) {
                if (segments.size >= MAX_DASH_SEGMENTS) break
                val path = expandDashTemplate(mediaTemplate, repId = repId, bandwidth = bandwidth, number = number, time = cursorTime)
                val segUrl = baseUrl.resolve(path) ?: return null
                segments += DashSegment(url = segUrl, durationUs = durationUs)
                cursorTime += entry.duration
                number += 1L
            }
        }
    } else {
        val segDuration = spec.duration ?: return null
        if (periodDurationUs <= 0L) return null
        val totalTicks = periodDurationUs.toDouble() * spec.timescale.toDouble() / 1_000_000.0
        val count = ceil(totalTicks / segDuration.toDouble()).toInt().coerceIn(1, MAX_DASH_SEGMENTS)
        val durationUs = segDuration * 1_000_000L / spec.timescale
        for (i in 0 until count) {
            val number = spec.startNumber + i
            val time = i.toLong() * segDuration
            val path = expandDashTemplate(mediaTemplate, repId = repId, bandwidth = bandwidth, number = number, time = time)
            val segUrl = baseUrl.resolve(path) ?: return null
            segments += DashSegment(url = segUrl, durationUs = durationUs)
        }
    }
    if (segments.isEmpty()) return null
    return ParsedTrackSegments(initSegment = initSegment, segments = segments)
}

private fun buildListSegments(listElement: Element, baseUrl: HttpUrl): ParsedTrackSegments? {
    val timescale = listElement.getAttribute("timescale").toLongOrNull()?.takeIf { it > 0L } ?: 1L
    val segDuration = listElement.getAttribute("duration").toLongOrNull()?.takeIf { it > 0L }
    val durationUs = segDuration?.let { it * 1_000_000L / timescale } ?: 0L
    val initElement = directChildren(listElement, "Initialization").firstOrNull()
    val initSegment = initElement?.let { el ->
        val src = el.getAttribute("sourceURL").takeIf { it.isNotBlank() }?.let { baseUrl.resolve(it) } ?: baseUrl
        DashSegment(url = src, byteRange = parseDashByteRange(el.getAttribute("range")))
    }
    val segments = directChildren(listElement, "SegmentURL").mapNotNull { el ->
        val media = el.getAttribute("media").takeIf { it.isNotBlank() }
        val url = if (media != null) baseUrl.resolve(media) ?: return@mapNotNull null else baseUrl
        DashSegment(
            url = url,
            byteRange = parseDashByteRange(el.getAttribute("mediaRange")),
            durationUs = durationUs,
        )
    }
    if (segments.isEmpty()) return null
    return ParsedTrackSegments(initSegment = initSegment, segments = segments)
}

internal fun expandDashTemplate(
    template: String,
    repId: String,
    bandwidth: Long,
    number: Long,
    time: Long,
): String = buildString(template.length + 16) {
    var i = 0
    while (i < template.length) {
        val ch = template[i]
        if (ch != '$') {
            append(ch)
            i += 1
            continue
        }
        val end = template.indexOf('$', i + 1)
        if (end < 0) {
            append(template.substring(i))
            break
        }
        val token = template.substring(i + 1, end)
        when {
            token.isEmpty() -> append('$')
            token == "RepresentationID" -> append(repId)
            token.startsWith("Number") -> append(formatDashToken(number, token.removePrefix("Number")))
            token.startsWith("Time") -> append(formatDashToken(time, token.removePrefix("Time")))
            token.startsWith("Bandwidth") -> append(formatDashToken(bandwidth, token.removePrefix("Bandwidth")))
            else -> {
                append('$')
                append(token)
                append('$')
            }
        }
        i = end + 1
    }
}

private fun formatDashToken(value: Long, formatSpec: String): String {
    if (formatSpec.isEmpty()) return value.toString()
    val width = Regex("""^%0?(\d+)d$""").matchEntire(formatSpec)?.groupValues?.getOrNull(1)?.toIntOrNull()
    return if (width != null && width > 0) value.toString().padStart(width, '0') else value.toString()
}

private fun parseDashByteRange(spec: String): LongRange? {
    val clean = spec.trim()
    if (clean.isEmpty() || '-' !in clean) return null
    val start = clean.substringBefore('-').toLongOrNull() ?: return null
    val end = clean.substringAfter('-').toLongOrNull() ?: return null
    if (start < 0L || end < start) return null
    return start..end
}

private fun classifyDashKind(contentType: String, mimeType: String, codecs: String): String? {
    val ct = contentType.lowercase()
    val mime = mimeType.lowercase()
    val codec = codecs.lowercase()
    return when {
        ct == "video" || mime.startsWith("video/") -> "video"
        ct == "audio" || mime.startsWith("audio/") -> "audio"
        ct == "text" || ct == "image" || mime.startsWith("text/") || mime.startsWith("image/") -> null
        codec.startsWith("avc") || codec.startsWith("hev") || codec.startsWith("hvc") ||
            codec.startsWith("av01") || codec.startsWith("vp09") || codec.startsWith("vp9") -> "video"
        codec.startsWith("mp4a") || codec.startsWith("opus") || codec.startsWith("ac-3") ||
            codec.startsWith("ec-3") || codec.startsWith("flac") -> "audio"
        else -> null
    }
}

internal fun parseIso8601DurationUs(raw: String?): Long? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val match = Regex("""^P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?)?$""")
        .matchEntire(text) ?: return null
    val days = match.groupValues[1].toDoubleOrNull() ?: 0.0
    val hours = match.groupValues[2].toDoubleOrNull() ?: 0.0
    val minutes = match.groupValues[3].toDoubleOrNull() ?: 0.0
    val seconds = match.groupValues[4].toDoubleOrNull() ?: 0.0
    val totalSeconds = days * 86_400.0 + hours * 3_600.0 + minutes * 60.0 + seconds
    return if (totalSeconds > 0.0) (totalSeconds * 1_000_000.0).toLong() else null
}

private fun resolveBaseUrl(element: Element, parentBaseUrl: HttpUrl): HttpUrl {
    val base = directChildren(element, "BaseURL").firstOrNull()?.textContent?.trim()
    return if (!base.isNullOrEmpty()) parentBaseUrl.resolve(base) ?: parentBaseUrl else parentBaseUrl
}

private fun directChildren(parent: Element?, tagName: String): List<Element> {
    if (parent == null) return emptyList()
    val result = mutableListOf<Element>()
    val children = parent.childNodes
    for (i in 0 until children.length) {
        val node = children.item(i)
        if (node.nodeType == Node.ELEMENT_NODE && localTagName(node as Element) == tagName) {
            result += node
        }
    }
    return result
}

private fun localTagName(element: Element): String = element.tagName.substringAfter(':')

private fun startsWithFtypBox(data: ByteArray): Boolean {
    if (data.size < 8) return false
    return data[4] == 'f'.code.toByte() &&
        data[5] == 't'.code.toByte() &&
        data[6] == 'y'.code.toByte() &&
        data[7] == 'p'.code.toByte()
}
