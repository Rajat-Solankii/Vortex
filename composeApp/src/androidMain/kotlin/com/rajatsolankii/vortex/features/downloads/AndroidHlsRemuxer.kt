package com.rajatsolankii.vortex.features.downloads

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** Segment files of one HLS playlist plus their EXTINF durations (microseconds). */
internal class HlsRemuxInput(
    val files: List<File>,
    val durationsUs: List<Long>,
    /** Only take audio tracks from these segments (a separate audio rendition). */
    val audioOnly: Boolean,
)

/**
 * Writes the samples of all segments into one MP4. Each segment is opened on its own, so this
 * works for MPEG-TS, fMP4 and streams whose segments are complete MP4 files. Timestamps that run
 * on across segments are kept; segments whose clock restarts are placed after the previous one
 * using the playlist's EXTINF durations.
 */
internal fun remuxHlsSegments(output: File, video: HlsRemuxInput, audio: HlsRemuxInput?) {
    output.delete()
    val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var started = false
    try {
        val streams = listOfNotNull(
            SegmentSampleStream(video, wantedKinds = if (audio == null) setOf("video", "audio") else setOf("video")),
            audio?.let { SegmentSampleStream(it, wantedKinds = setOf("audio")) },
        ).filter { it.prepare() }
        if (streams.none { stream -> stream.kinds().contains("video") }) throw IOException("No video track found")
        for (stream in streams) stream.addTracks(muxer)
        muxer.start()
        started = true
        // Write the streams interleaved by time so the MP4 plays smoothly from the start.
        while (true) {
            val next = streams.filter { it.hasSample() }.minByOrNull { it.currentTimeUs() } ?: break
            next.writeCurrent(muxer)
        }
        streams.forEach { it.close() }
    } finally {
        if (started) runCatching { muxer.stop() }
        muxer.release()
    }
}

private class SegmentSampleStream(
    private val input: HlsRemuxInput,
    private val wantedKinds: Set<String>,
) {
    private val buffer: ByteBuffer = ByteBuffer.allocateDirect(8 * 1024 * 1024)
    private val info = MediaCodec.BufferInfo()
    private val muxerTrackByKind = mutableMapOf<String, Int>()
    private val formatsByKind = linkedMapOf<String, MediaFormat>()

    private var segmentIndex = -1
    private var extractor: MediaExtractor? = null
    private val extractorKind = mutableMapOf<Int, String>()
    private var segmentOffsetUs = 0L
    private var lastOutputUs = 0L
    private var playlistStartUs = 0L

    private var pendingKind: String? = null
    private var pendingTimeUs = 0L
    private var pendingSize = 0
    private var pendingFlags = 0

    /** Reads the track formats from the first decodable segment. */
    fun prepare(): Boolean {
        for (file in input.files) {
            val probe = MediaExtractor()
            try {
                probe.setMediaSegment(file)
                for (i in 0 until probe.trackCount) {
                    val format = probe.getTrackFormat(i)
                    val kind = kindOf(format) ?: continue
                    if (kind in wantedKinds && kind !in formatsByKind) formatsByKind[kind] = format
                }
            } catch (_: Exception) {
                continue
            } finally {
                probe.release()
            }
            if (formatsByKind.isNotEmpty()) break
        }
        if (formatsByKind.isEmpty()) return false
        advance()
        return true
    }

    fun kinds(): Set<String> = formatsByKind.keys

    fun addTracks(muxer: MediaMuxer) {
        formatsByKind.forEach { (kind, format) -> muxerTrackByKind[kind] = muxer.addTrack(format) }
    }

    fun hasSample(): Boolean = pendingKind != null

    fun currentTimeUs(): Long = pendingTimeUs

    fun writeCurrent(muxer: MediaMuxer) {
        val kind = pendingKind ?: return
        info.set(0, pendingSize, pendingTimeUs, pendingFlags)
        buffer.position(0)
        buffer.limit(pendingSize)
        muxer.writeSampleData(muxerTrackByKind.getValue(kind), buffer, info)
        advance()
    }

    fun close() {
        extractor?.release()
        extractor = null
    }

    /** Loads the next sample into [buffer], opening the next segment when needed. */
    private fun advance() {
        pendingKind = null
        while (true) {
            val current = extractor ?: openNextSegment() ?: return
            val track = current.sampleTrackIndex
            if (track < 0) {
                current.release()
                extractor = null
                continue
            }
            val kind = extractorKind[track]
            if (kind == null) {
                current.advance()
                continue
            }
            buffer.clear()
            val size = current.readSampleData(buffer, 0)
            val time = current.sampleTime
            val flags = current.sampleFlags
            current.advance()
            if (size < 0) continue
            val outTime = (time + segmentOffsetUs).coerceAtLeast(0L)
            lastOutputUs = maxOf(lastOutputUs, outTime)
            pendingKind = kind
            pendingTimeUs = outTime
            pendingSize = size
            pendingFlags = if (flags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            return
        }
    }

    private fun openNextSegment(): MediaExtractor? {
        while (true) {
            if (segmentIndex >= 0) playlistStartUs += input.durationsUs.getOrElse(segmentIndex) { 0L }
            segmentIndex += 1
            val file = input.files.getOrNull(segmentIndex) ?: return null
            val next = MediaExtractor()
            try {
                next.setMediaSegment(file)
            } catch (_: Exception) {
                next.release()
                continue
            }
            extractorKind.clear()
            for (i in 0 until next.trackCount) {
                val kind = kindOf(next.getTrackFormat(i)) ?: continue
                if (kind in formatsByKind && kind !in extractorKind.values) {
                    next.selectTrack(i)
                    extractorKind[i] = kind
                }
            }
            if (extractorKind.isEmpty()) {
                next.release()
                continue
            }
            val firstTime = next.sampleTime.takeIf { it >= 0 } ?: 0L
            // Keep the stream's own clock when it carries on from the previous segment; when it
            // restarts (self-contained segments) place the segment by its playlist position.
            val continues = segmentIndex > 0 && firstTime + segmentOffsetUs >= lastOutputUs - 1_000_000L
            segmentOffsetUs = when {
                segmentIndex == 0 -> -firstTime
                continues -> segmentOffsetUs
                else -> playlistStartUs - firstTime
            }
            extractor = next
            return next
        }
    }

    private fun kindOf(format: MediaFormat): String? {
        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
        return when {
            mime.startsWith("video/") && !input.audioOnly -> "video"
            mime.startsWith("audio/") -> "audio"
            else -> null
        }
    }
}

/** Opens a segment, skipping junk some hosts put in front of the media (often a fake PNG). */
private fun MediaExtractor.setMediaSegment(file: File) {
    val offset = mediaDataOffset(file)
    java.io.FileInputStream(file).use { input ->
        setDataSource(input.fd, offset, file.length() - offset)
    }
}

/**
 * Byte offset where the real media starts: the first MPEG-TS sync byte that repeats every 188
 * bytes, or the first MP4 box (ftyp/styp/moof/moov). Zero when the file already starts cleanly.
 */
internal fun mediaDataOffset(file: File): Long {
    val head = ByteArray(minOf(file.length(), 256L * 1024L).toInt())
    java.io.FileInputStream(file).use { input ->
        var read = 0
        while (read < head.size) {
            val n = input.read(head, read, head.size - read)
            if (n < 0) break
            read += n
        }
    }
    return mediaDataOffset(head).toLong()
}

internal fun mediaDataOffset(head: ByteArray): Int {
    fun isTsSync(i: Int): Boolean =
        i + 376 < head.size && head[i] == 0x47.toByte() && head[i + 188] == 0x47.toByte() && head[i + 376] == 0x47.toByte()
    if (isTsSync(0)) return 0
    val boxTypes = listOf("ftyp", "styp", "moof", "moov").map { it.encodeToByteArray() }
    for (i in head.indices) {
        if (isTsSync(i)) return i
        if (i >= 4 && boxTypes.any { type -> type.indices.all { k -> i + k < head.size && head[i + k] == type[k] } }) {
            return i - 4
        }
    }
    return 0
}
