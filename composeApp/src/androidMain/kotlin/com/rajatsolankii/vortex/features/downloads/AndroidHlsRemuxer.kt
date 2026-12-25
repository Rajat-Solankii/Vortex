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

internal const val MAX_TRACK_PROBE_SEGMENTS = 8

internal fun shouldStopTrackDiscovery(
    discoveredKinds: Set<String>,
    wantedKinds: Set<String>,
    probedSegments: Int,
    maxProbeSegments: Int = MAX_TRACK_PROBE_SEGMENTS,
): Boolean = discoveredKinds.containsAll(wantedKinds) ||
    (discoveredKinds.isNotEmpty() && probedSegments >= maxProbeSegments)

/** Returns the ADTS header size (7 or 9 bytes) when [data] is a single complete ADTS AAC frame. */
internal fun adtsHeaderSize(data: ByteArray, size: Int = data.size): Int {
    if (size < 7) return 0
    if (data[0] != 0xFF.toByte() || (data[1].toInt() and 0xF6) != 0xF0) return 0
    val protectionAbsent = data[1].toInt() and 0x01
    val headerLen = if (protectionAbsent == 1) 7 else 9
    if (size < headerLen) return 0
    val frameLength = ((data[3].toInt() and 0x03) shl 11) or
        ((data[4].toInt() and 0xFF) shl 3) or
        ((data[5].toInt() and 0xE0) ushr 5)
    return if (frameLength == size) headerLen else 0
}

/** Derives the 2-byte MPEG-4 AudioSpecificConfig (`csd-0`) from an ADTS AAC frame header. */
internal fun adtsToAudioSpecificConfig(data: ByteArray, size: Int = data.size): ByteArray? {
    if (adtsHeaderSize(data, size) == 0) return null
    val profile = ((data[2].toInt() and 0xC0) ushr 6) + 1
    val samplingFreqIndex = (data[2].toInt() and 0x3C) ushr 2
    if (samplingFreqIndex >= 13) return null
    val channelConfig = ((data[2].toInt() and 0x01) shl 2) or ((data[3].toInt() and 0xC0) ushr 6)
    return byteArrayOf(
        ((profile shl 3) or (samplingFreqIndex ushr 1)).toByte(),
        (((samplingFreqIndex and 0x01) shl 7) or (channelConfig shl 3)).toByte(),
    )
}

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
    var stopped = false
    var streams: List<SegmentSampleStream> = emptyList()
    try {
        streams = listOfNotNull(
            SegmentSampleStream(video, wantedKinds = if (audio == null) setOf("video", "audio") else setOf("video")),
            audio?.let { SegmentSampleStream(it, wantedKinds = setOf("audio")) },
        ).filter { it.prepare() }
        if (streams.none { stream -> stream.kinds().contains("video") }) throw IOException("No video track found")
        val discoveredAudio = streams.any { stream -> stream.kinds().contains("audio") }
        if (audio != null && !discoveredAudio) throw IOException("No audio track found in audio playlist")
        for (stream in streams) stream.addTracks(muxer)
        muxer.start()
        started = true
        // Write the streams interleaved by time so the MP4 plays smoothly from the start.
        while (true) {
            val next = streams.filter { it.hasSample() }.minByOrNull { it.currentTimeUs() } ?: break
            next.writeCurrent(muxer)
        }
        val videoSamples = streams.sumOf { it.writtenCount("video") }
        val audioSamples = streams.sumOf { it.writtenCount("audio") }
        runCatching {
            android.util.Log.i(
                "AndroidHlsRemuxer",
                "Remux complete: output=${output.name} videoSamples=$videoSamples audioSamples=$audioSamples " +
                    "discoveredAudio=$discoveredAudio separateAudio=${audio != null}",
            )
        }
        if ((audio != null || discoveredAudio) && audioSamples == 0) {
            throw IOException("Audio track had no decodable samples")
        }
        muxer.stop()
        stopped = true
    } finally {
        streams.forEach { it.close() }
        if (started && !stopped) runCatching { muxer.stop() }
        muxer.release()
    }
}

private class SegmentSampleStream(
    private val input: HlsRemuxInput,
    private val wantedKinds: Set<String>,
) {
    private val buffer: ByteBuffer = ByteBuffer.allocateDirect(4 * 1024 * 1024)
    private val info = MediaCodec.BufferInfo()
    private val muxerTrackByKind = mutableMapOf<String, Int>()
    private val formatsByKind = linkedMapOf<String, MediaFormat>()
    private val writtenCountsByKind = mutableMapOf<String, Int>()
    private val lastWrittenTimeByKind = mutableMapOf<String, Long>()
    private var stripAdtsForAudio = false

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

    /**
     * Reads the track formats from the first decodable segments. Keeps probing up to
     * [MAX_TRACK_PROBE_SEGMENTS] readable segments until every wanted kind (video and audio for
     * muxed streams) has been found, so delayed audio tracks are never silently dropped.
     */
    fun prepare(): Boolean {
        var probedSegments = 0
        for (file in input.files) {
            val probe = MediaExtractor()
            try {
                probe.setMediaSegment(file)
                probedSegments += 1
                for (i in 0 until probe.trackCount) {
                    val format = probe.getTrackFormat(i)
                    val kind = kindOf(format) ?: continue
                    if (kind in wantedKinds && kind !in formatsByKind) {
                        if (kind == "audio") {
                            prepareAacFormat(probe, i, format)
                        }
                        formatsByKind[kind] = format
                    }
                }
            } catch (_: Exception) {
                continue
            } finally {
                probe.release()
            }
            if (shouldStopTrackDiscovery(formatsByKind.keys, wantedKinds, probedSegments)) break
        }
        if (formatsByKind.isEmpty()) return false
        advance()
        return true
    }

    private fun prepareAacFormat(probe: MediaExtractor, trackIndex: Int, format: MediaFormat) {
        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
        if (mime != "audio/mp4a-latm") return
        val hasCsd0 = format.containsKey("csd-0")
        val isAdts = format.containsKey(MediaFormat.KEY_IS_ADTS) &&
            runCatching { format.getInteger(MediaFormat.KEY_IS_ADTS) }.getOrDefault(0) == 1
        if (hasCsd0 && !isAdts) return
        stripAdtsForAudio = isAdts || !hasCsd0
        if (hasCsd0) {
            if (isAdts) format.setInteger(MediaFormat.KEY_IS_ADTS, 0)
            return
        }
        runCatching {
            probe.selectTrack(trackIndex)
            val sampleBuf = ByteBuffer.allocate(8 * 1024)
            val size = probe.readSampleData(sampleBuf, 0)
            if (size >= 7) {
                val head = ByteArray(size)
                sampleBuf.position(0)
                sampleBuf.get(head, 0, size)
                val asc = adtsToAudioSpecificConfig(head, size)
                if (asc != null) {
                    format.setByteBuffer("csd-0", ByteBuffer.wrap(asc))
                    format.setInteger(MediaFormat.KEY_IS_ADTS, 0)
                }
            }
            probe.unselectTrack(trackIndex)
        }
    }

    fun kinds(): Set<String> = formatsByKind.keys

    fun writtenCount(kind: String): Int = writtenCountsByKind[kind] ?: 0

    fun addTracks(muxer: MediaMuxer) {
        formatsByKind.forEach { (kind, format) -> muxerTrackByKind[kind] = muxer.addTrack(format) }
    }

    fun hasSample(): Boolean = pendingKind != null

    fun currentTimeUs(): Long = pendingTimeUs

    fun writeCurrent(muxer: MediaMuxer) {
        val kind = pendingKind ?: return
        var offset = 0
        var size = pendingSize
        if (kind == "audio" && stripAdtsForAudio && size >= 7) {
            val headLen = minOf(size, 9)
            val head = ByteArray(headLen)
            buffer.position(0)
            buffer.get(head, 0, headLen)
            val adtsLen = adtsHeaderSize(head, size = size)
            if (adtsLen > 0) {
                offset = adtsLen
                size -= adtsLen
            }
        }
        if (size <= 0) {
            advance()
            return
        }
        // Keep audio timestamps strictly non-decreasing for MediaMuxer stability.
        val writeTimeUs = if (kind == "audio") {
            val prev = lastWrittenTimeByKind[kind]
            if (prev != null && pendingTimeUs < prev) prev else pendingTimeUs
        } else {
            pendingTimeUs
        }
        lastWrittenTimeByKind[kind] = writeTimeUs
        info.set(offset, size, writeTimeUs, pendingFlags)
        buffer.position(offset)
        buffer.limit(offset + size)
        muxer.writeSampleData(muxerTrackByKind.getValue(kind), buffer, info)
        writtenCountsByKind[kind] = (writtenCountsByKind[kind] ?: 0) + 1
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
            // restarts (self-contained segments) place the segment after the previous output so
            // timestamps never overlap backwards.
            val continues = segmentIndex > 0 && firstTime + segmentOffsetUs >= lastOutputUs - 1_000_000L
            segmentOffsetUs = when {
                segmentIndex == 0 -> -firstTime
                continues -> segmentOffsetUs
                else -> maxOf(playlistStartUs, lastOutputUs + 1_000L) - firstTime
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
    val limit = head.size - 4
    for (i in 0..limit) {
        if (isTsSync(i)) return i
        if (i >= 4 && isValidMp4BoxHeader(head, i)) {
            return i - 4
        }
    }
    return 0
}

private fun isValidMp4BoxHeader(head: ByteArray, typeIndex: Int): Boolean {
    val b0 = head[typeIndex].toInt() and 0xFF
    val b1 = head[typeIndex + 1].toInt() and 0xFF
    val b2 = head[typeIndex + 2].toInt() and 0xFF
    val b3 = head[typeIndex + 3].toInt() and 0xFF
    val isFtyp = b0 == 'f'.code && b1 == 't'.code && b2 == 'y'.code && b3 == 'p'.code
    val isStyp = b0 == 's'.code && b1 == 't'.code && b2 == 'y'.code && b3 == 'p'.code
    val isMoof = b0 == 'm'.code && b1 == 'o'.code && b2 == 'o'.code && b3 == 'f'.code
    val isMoov = b0 == 'm'.code && b1 == 'o'.code && b2 == 'o'.code && b3 == 'v'.code
    if (!isFtyp && !isStyp && !isMoof && !isMoov) return false
    val boxSize = ((head[typeIndex - 4].toLong() and 0xFFL) shl 24) or
        ((head[typeIndex - 3].toLong() and 0xFFL) shl 16) or
        ((head[typeIndex - 2].toLong() and 0xFFL) shl 8) or
        (head[typeIndex - 1].toLong() and 0xFFL)
    if (boxSize < 8L || boxSize > 512L * 1024L * 1024L) return false
    if ((isFtyp || isStyp) && boxSize > 256L) return false
    return true
}
