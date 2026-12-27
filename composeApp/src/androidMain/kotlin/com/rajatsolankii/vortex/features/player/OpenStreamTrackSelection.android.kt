package com.rajatsolankii.vortex.features.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import java.util.Locale

/**
 * Video quality & audio track parsing, naming, deduplication, and track-matching helpers
 * adapted from Ivorisnoob/OpenStream (MIT License).
 */
internal object OpenStreamTrackSelection {
    private val LANGUAGE_TAG_REGEX = Regex("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*$")

    /**
     * Localized display name for a real ISO 639 / BCP-47 tag (e.g. `en`, `ja`, `jpn`, `pt-BR`),
     * or null for `und`, `unk`, `unknown`, or garbage MPEG-TS filler bytes (e.g. ```` ``` ````).
     */
    fun displayLanguageOrNull(code: String?, locale: Locale = Locale.getDefault()): String? {
        val normalized = code?.trim()?.replace('_', '-') ?: return null
        if (!LANGUAGE_TAG_REGEX.matches(normalized)) return null
        val lower = normalized.lowercase(Locale.ROOT)
        if (lower == "und" || lower == "unk" || lower == "unknown") return null
        val name = Locale.forLanguageTag(normalized).getDisplayLanguage(locale)
        return name.takeIf { it.isNotBlank() && !it.equals(normalized, ignoreCase = true) }
    }

    /** Clean human label from container metadata, ignoring empty/unknown/punctuation-only filler. */
    fun cleanTrackLabel(rawLabel: String?): String? {
        val trimmed = rawLabel?.trim() ?: return null
        if (trimmed.isEmpty() || !trimmed.any(Char::isLetter)) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower == "und" || lower == "unk" || lower == "unknown") return null
        return trimmed
    }

    fun buildAudioTrackLabel(
        languageName: String?,
        rawLabel: String?,
        isSingleTrack: Boolean,
        ordinal: Int,
    ): String = languageName
        ?: cleanTrackLabel(rawLabel)
        ?: if (isSingleTrack) "Default" else "Track $ordinal"

    fun buildAudioTrackDetail(
        languageName: String?,
        rawLabel: String?,
        codecName: String?,
        channelLayout: String?,
    ): String? {
        val extraLabel = cleanTrackLabel(rawLabel)
            ?.takeIf { languageName != null && !it.equals(languageName, ignoreCase = true) }
        return listOfNotNull(extraLabel, codecName, channelLayout)
            .joinToString(" · ")
            .ifEmpty { null }
    }

    @OptIn(UnstableApi::class)
    fun audioFormatKey(format: Format): String = listOf(
        format.id,
        format.label,
        format.language,
        format.codecs,
        format.sampleMimeType,
        format.channelCount.toString(),
        format.sampleRate.toString(),
        format.bitrate.toString(),
    ).joinToString("|")

    /**
     * One row per `(label, detail)` pair; HLS manifests frequently repeat a language across
     * multiple bitrate renditions. Re-indexes cleanly `0..n-1` while keeping each row's exact
     * `(groupIndex, trackIndex, formatKey)` target for ExoPlayer selection.
     */
    fun deduplicateAudioTracks(tracks: List<AudioTrack>): List<AudioTrack> {
        if (tracks.isEmpty()) return emptyList()
        return tracks
            .groupBy { it.label to it.detail }
            .values
            .map { same -> same.firstOrNull { it.isSelected } ?: same.first() }
            .mapIndexed { newIndex, track -> track.copy(index = newIndex) }
    }

    /**
     * Sorts real stream video renditions highest-first with `Auto` pinned at index 0,
     * deduplicating repeated resolutions over the same codec (matching OpenStream).
     */
    fun buildVideoQualityOptions(
        candidates: List<VideoQualityTrack>,
        manualSelection: VideoQualityTrack?,
    ): List<VideoQualityTrack> {
        val deduped = mutableListOf<VideoQualityTrack>()
        for (item in candidates) {
            if (item.height <= 0) continue
            if (deduped.none { it.height == item.height && it.codec == item.codec }) {
                deduped += item
            }
        }
        val sorted = deduped.sortedWith(
            compareByDescending<VideoQualityTrack> { it.height }
                .thenByDescending { it.bitrate },
        )
        val autoSelected = manualSelection == null || manualSelection.isAuto
        val autoOption = VideoQualityTrack(
            index = 0,
            label = "Auto",
            width = 0,
            height = 0,
            isAuto = true,
            isSelected = autoSelected,
        )
        val rows = sorted.mapIndexed { idx, track ->
            val matchesManual = !autoSelected &&
                manualSelection != null &&
                manualSelection.height == track.height &&
                (manualSelection.codec == track.codec || manualSelection.width == track.width)
            val resolvedLabel = if (track.height >= 2160) "4K" else "${track.height}p"
            track.copy(index = idx + 1, label = resolvedLabel, isAuto = false, isSelected = matchesManual)
        }
        return listOf(autoOption) + rows
    }

    @OptIn(UnstableApi::class)
    fun audioTrackSignature(tracks: Tracks): String {
        val signature = StringBuilder()
        for ((groupIndex, group) in tracks.groups.withIndex()) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            signature.append('g').append(groupIndex).append(':')
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val format = group.getTrackFormat(trackIndex)
                signature.append('t').append(trackIndex)
                    .append(':').append(group.isTrackSelected(trackIndex))
                    .append(':').append(audioFormatKey(format))
                    .append(',')
            }
            signature.append(';')
        }
        return signature.toString()
    }

    @OptIn(UnstableApi::class)
    fun videoTrackSignature(tracks: Tracks, manualSelection: VideoQualityTrack?): String {
        val signature = StringBuilder()
        signature.append("manual=")
            .append(manualSelection?.height ?: -1)
            .append(':').append(manualSelection?.codec.orEmpty())
            .append('|')
        for ((groupIndex, group) in tracks.groups.withIndex()) {
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            signature.append('g').append(groupIndex).append(':')
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val format = group.getTrackFormat(trackIndex)
                signature.append(format.width).append('x').append(format.height)
                    .append(':').append(format.codecs.orEmpty())
                    .append(':').append(format.bitrate)
                    .append(',')
            }
            signature.append(';')
        }
        return signature.toString()
    }

    @OptIn(UnstableApi::class)
    fun findAudioTrackTarget(tracks: Tracks, option: AudioTrack): Pair<TrackGroup, Int>? {
        val key = option.formatKey
        if (!key.isNullOrBlank()) {
            for (group in tracks.groups) {
                if (group.type != C.TRACK_TYPE_AUDIO) continue
                for (trackIndex in 0 until group.length) {
                    if (audioFormatKey(group.getTrackFormat(trackIndex)) == key) {
                        return group.mediaTrackGroup to trackIndex
                    }
                }
            }
        }
        val indexed = tracks.groups.getOrNull(option.groupIndex) ?: return null
        if (indexed.type != C.TRACK_TYPE_AUDIO || option.trackIndex !in 0 until indexed.length) return null
        return indexed.mediaTrackGroup to option.trackIndex
    }
}
