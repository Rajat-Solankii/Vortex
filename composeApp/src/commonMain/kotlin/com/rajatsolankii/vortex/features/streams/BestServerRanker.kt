package com.rajatsolankii.vortex.features.streams

import com.rajatsolankii.vortex.features.addons.PenguPlaySource
import com.rajatsolankii.vortex.features.player.VideoQualityOption
import com.rajatsolankii.vortex.features.player.detectStreamQualityHeight
import com.rajatsolankii.vortex.features.player.detectStreamQualityLabel
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Metadata and ranking result for a selectable stream/server option, computed locally from
 * the stream's resolution, file size/bitrate, codec, playability, and user preferences.
 */
data class RankedStreamOption(
    val stream: StreamItem,
    val score: Double,
    val originalIndex: Int,
    val qualityHeight: Int?,
    val qualityLabel: String?,
    val sizeBytes: Long?,
    val sizeLabel: String?,
    val codecLabel: String?,
    val serverName: String,
    val isBestMatch: Boolean = false,
    val summary: String = "",
)

/**
 * Ranks available streams (built-in Vortex players, PenguPlay mirrors, and HTTP addons) to
 * recommend the best match for the current device/quality preference and surface concise
 * quality, codec, file size, and server metadata inside the player.
 */
object BestServerRanker {
    private val SIZE_TEXT_REGEX = Regex(
        """(?<!\d)(\d+(?:[.,]\d+)?)\s*(TB|TiB|GB|GiB|MB|MiB)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val HEVC_REGEX = Regex("""\b(hevc|h\.?265|x265)\b""", RegexOption.IGNORE_CASE)
    private val H264_REGEX = Regex("""\b(avc|h\.?264|x264)\b""", RegexOption.IGNORE_CASE)
    private val AV1_REGEX = Regex("""\bav1\b""", RegexOption.IGNORE_CASE)
    private val HDR_REGEX = Regex("""\b(dolby[\s.-]?vision|dovi|dv|hdr10\+?|hdr)\b""", RegexOption.IGNORE_CASE)
    private val SOURCE_LINE_REGEX = Regex("""(?im)^(?:\W*\s*)?source\s*:\s*(.+)$""")

    private val GENERIC_LABELS = setOf("vortex", "vortex anime", "vortexanime", "stream", "")

    fun parseSizeBytes(stream: StreamItem): Long? {
        stream.behaviorHints.videoSize?.takeIf { it > 0L }?.let { return it }
        val candidates = listOfNotNull(stream.description, stream.title, stream.name, stream.behaviorHints.filename)
        for (raw in candidates) {
            val match = SIZE_TEXT_REGEX.find(raw) ?: continue
            val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: continue
            val unit = match.groupValues[2].lowercase()
            val multiplier = when (unit) {
                "tb" -> 1_000_000_000_000.0
                "tib" -> 1_099_511_627_776.0
                "gb" -> 1_000_000_000.0
                "gib" -> 1_073_741_824.0
                "mb" -> 1_000_000.0
                "mib" -> 1_048_576.0
                else -> continue
            }
            val bytes = (value * multiplier).toLong()
            if (bytes > 0L) return bytes
        }
        return null
    }

    fun formatSize(bytes: Long?): String? {
        if (bytes == null || bytes <= 0L) return null
        val gb = bytes / 1_000_000_000.0
        if (gb >= 1.0) {
            val rounded = (gb * 10.0).roundToInt() / 10.0
            return if (rounded % 1.0 == 0.0) "${rounded.toInt()} GB" else "$rounded GB"
        }
        val mb = (bytes / 1_000_000.0).roundToInt().coerceAtLeast(1)
        return "$mb MB"
    }

    fun detectCodecLabel(stream: StreamItem): String? {
        val text = listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints.filename)
            .joinToString(" ")
        return when {
            AV1_REGEX.containsMatchIn(text) -> "AV1"
            HEVC_REGEX.containsMatchIn(text) -> "HEVC"
            H264_REGEX.containsMatchIn(text) -> "H.264"
            else -> null
        }
    }

    fun hasHdr(stream: StreamItem): Boolean {
        val text = listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints.filename)
            .joinToString(" ")
        return HDR_REGEX.containsMatchIn(text)
    }

    fun extractServerName(stream: StreamItem): String {
        stream.description?.let { desc ->
            SOURCE_LINE_REGEX.find(desc)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { src ->
                val addon = stream.addonName.trim()
                return if (addon.isNotBlank() && !addon.equals(src, ignoreCase = true)) "$addon · $src" else src
            }
        }
        val rawName = stream.name?.trim().orEmpty()
        val rawTitle = stream.title?.trim().orEmpty()
        val primary = when {
            rawName.lowercase() !in GENERIC_LABELS -> rawName.lineSequence().first().trim()
            rawTitle.lowercase() !in GENERIC_LABELS -> rawTitle.lineSequence().first().trim()
            else -> stream.addonName.trim().ifBlank { "Server" }
        }
        val addon = stream.addonName.trim()
        return if (
            PenguPlaySource.isPenguPlayStream(stream.addonId, stream) &&
            addon.isNotBlank() &&
            !primary.contains(addon, ignoreCase = true)
        ) {
            "$addon · $primary"
        } else {
            primary
        }
    }

    fun rank(
        streams: List<StreamItem>,
        preferredQuality: VideoQualityOption = VideoQualityOption.AUTO,
        isEpisode: Boolean = false,
        preferredBingeGroup: String? = null,
        preferredLanguages: List<String> = emptyList(),
        maxDisplayHeight: Int = 2160,
    ): List<RankedStreamOption> {
        if (streams.isEmpty()) return emptyList()
        val runtimeSeconds = if (isEpisode) 45 * 60 else 120 * 60
        val targetHeight = preferredQuality.maxHeight ?: min(maxDisplayHeight, 1080)
        val sweetLowMbps = when {
            targetHeight <= 720 -> 1.5
            targetHeight <= 1080 -> 3.0
            else -> 8.0
        }
        val sweetHighMbps = when {
            targetHeight <= 720 -> 5.0
            targetHeight <= 1080 -> 12.0
            else -> 32.0
        }
        val normBinge = preferredBingeGroup?.trim()?.takeIf { it.isNotEmpty() }
        val primaryLang = preferredLanguages.firstOrNull()?.lowercase()

        val scored = streams.mapIndexed { index, stream ->
            val height = detectStreamQualityHeight(stream)
            val qualityLabel = detectStreamQualityLabel(stream)
            val sizeBytes = parseSizeBytes(stream)
            val sizeLabel = formatSize(sizeBytes)
            val codecLabel = detectCodecLabel(stream)
            val serverName = extractServerName(stream)
            val isDirectPlayable = !stream.url.isNullOrBlank() || stream.clientResolve != null

            var score = 0.0
            // 1. Direct/instant stream availability matters most for fast startup.
            score += if (isDirectPlayable) 38.0 else 8.0

            // 2. Resolution match relative to target cap (prefer exact/closest <= target; avoid overshooting cap).
            score += when {
                height == null -> 16.0
                preferredQuality.maxHeight != null && height == preferredQuality.maxHeight -> 32.0
                height <= targetHeight -> 30.0 * height.toDouble() / targetHeight.coerceAtLeast(1)
                preferredQuality.maxHeight == null && height == 2160 -> 28.0
                else -> (24.0 - min(20.0, (height - targetHeight) / 100.0))
            }

            // 3. Bitrate/file-size sensibility (favours crisp streams without oversized buffering risk).
            val mbps = sizeBytes?.let { it * 8.0 / runtimeSeconds / 1_000_000.0 }
            score += when {
                mbps == null -> 6.0
                mbps < sweetLowMbps -> 10.0 * (mbps / sweetLowMbps).coerceIn(0.1, 1.0)
                mbps <= sweetHighMbps -> 12.0
                else -> 12.0 - min(32.0, 10.0 * log2(mbps / sweetHighMbps))
            }

            // 4. Codec & HDR bonus (H.264 universal smooth playback, HEVC efficient, HDR bonus).
            score += when (codecLabel) {
                "H.264" -> 6.0
                "HEVC" -> 5.0
                "AV1" -> 4.0
                else -> 0.0
            }
            if (hasHdr(stream)) score += 2.0

            // 5. Known language preference bonus.
            if (primaryLang != null) {
                val text = listOfNotNull(stream.name, stream.title, stream.description).joinToString(" ").lowercase()
                val matchesLang = when (primaryLang) {
                    "en", "eng" -> "english" in text || " eng " in " $text "
                    "hi", "hin" -> "hindi" in text || " hin " in " $text "
                    "ja", "jpn" -> "japanese" in text || " jpn " in " $text "
                    else -> primaryLang in text
                }
                if (matchesLang) score += 14.0
            }

            // 6. Keep the same binge group / server family across episodes.
            if (normBinge != null && stream.behaviorHints.bingeGroup.equals(normBinge, ignoreCase = true)) {
                score += 20.0
            }

            val summary = listOfNotNull(qualityLabel, codecLabel, sizeLabel).joinToString(" · ")
            RankedStreamOption(
                stream = stream,
                score = score,
                originalIndex = index,
                qualityHeight = height,
                qualityLabel = qualityLabel,
                sizeBytes = sizeBytes,
                sizeLabel = sizeLabel,
                codecLabel = codecLabel,
                serverName = serverName,
                summary = summary,
            )
        }.sortedWith(
            compareByDescending<RankedStreamOption> { it.score }
                .thenBy { it.originalIndex },
        )

        return scored.mapIndexed { idx, item ->
            item.copy(isBestMatch = idx == 0 && scored.isNotEmpty())
        }
    }
}
