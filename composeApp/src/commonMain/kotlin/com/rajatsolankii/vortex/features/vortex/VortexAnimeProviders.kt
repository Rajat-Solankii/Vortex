package com.rajatsolankii.vortex.features.vortex

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.core.time.CalendarMath
import com.rajatsolankii.vortex.features.addons.gunzipBytes
import com.rajatsolankii.vortex.features.addons.httpRequestRaw
import com.rajatsolankii.vortex.features.streams.StreamSubtitle
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Metadata describing an anime streaming server imported from Vortex Anime.
 *
 * [declaredLanguage] keeps non-English servers (Spanish, Hindi) visible in the server picker
 * while excluding them from automatic English/sub/dub fallback races.
 */
internal data class AnimeServerDef(
    val provider: String,
    val audio: String,
    val displayName: String,
    val description: String,
    val streamType: String = "hls",
    val declaredLanguage: String? = null,
    val tier: Tier = Tier.STANDARD,
    val supportsMultiQuality: Boolean = streamType == "hls" || streamType == "dash",
    val maxQualityHeight: Int = 1080,
    val adultOnly: Boolean = false,
) {
    enum class Tier(val priorMs: Double, val priorSuccess: Double) {
        FAST(1_100.0, 0.88),
        STANDARD(2_600.0, 0.76),
        SLOW(4_800.0, 0.70),
    }

    fun eligibleForAuto(preferDub: Boolean): Boolean =
        declaredLanguage == null && (provider != "nxsha" || preferDub)
    fun descriptorUrl(anilistId: Int, episode: Int): String =
        "vortexanime://$provider/$anilistId/${episode.coerceAtLeast(1)}/$audio"
}

/**
 * Registry of all Vortex anime servers integrated natively in KMP `commonMain`.
 *
 * Preserves the original 6 Vortex Anime Server descriptors & display names for full backwards
 * compatibility with saved downloads and favorites, while adding Miruro's full catalog API
 * (all 9 native HLS servers behind a single shared request), KickAssAnime, Zoko, AnimeOnsen,
 * AniZone, AnimeGG, AniNeko, AnimeKai, AnimeAV1 (Spanish), and AnimeDekho (Hindi).
 */
internal object VortexAnimeServerRegistry {
    val ALL: List<AnimeServerDef> = listOf(
        // Original Vortex servers (kept first with stable names & URLs)
        AnimeServerDef("vortex2", "multi", "Vortex Anime Server 1 · Multi-Language", "Vortex movie Server 2 · Multi-language audio HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("anipm", "sub", "Vortex Anime Server 2", "Ani.pm Settlar · Subtitled HLS + WebVTT & OP/ED skip", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("anipm", "dub", "Vortex Anime Server 3", "Ani.pm Settlar · English Dubbed HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("anichan", "sub", "Vortex Anime Server 4", "AniChan CDN · Subtitled 1080p HLS + WebVTT", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("anichan", "dub", "Vortex Anime Server 5", "AniChan CDN · English Dubbed HLS + WebVTT", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("animeheaven", "sub", "Vortex Anime Server 6", "AnimeHeaven · Subtitled HD Direct MP4", streamType = "mp4", tier = AnimeServerDef.Tier.STANDARD, supportsMultiQuality = false, maxQualityHeight = 720),
        AnimeServerDef("nxsha", "dub", "Vortex Anime Server 7", "Vortex Player 2 · Dub", tier = AnimeServerDef.Tier.FAST),

        // Yenime (direct JSON API -> unencrypted proxied 1080p HLS, sub + dub in 1 cached request)
        AnimeServerDef("yenime", "sub", "Yenime (Sub)", "Yenime · Subtitled 1080p HLS + WebVTT & OP/ED skip", tier = AnimeServerDef.Tier.FAST, supportsMultiQuality = false, maxQualityHeight = 1080),
        AnimeServerDef("yenime", "dub", "Yenime (Dub)", "Yenime · English Dub 1080p HLS + WebVTT", tier = AnimeServerDef.Tier.FAST, supportsMultiQuality = false, maxQualityHeight = 1080),

        // Miruro Catalog API (all 9 servers share 1 cached `/play` API response per episode!)
        AnimeServerDef("bee", "sub", "Miruro · Bee (Sub)", "Miruro AniKoto · Soft-sub HLS + WebVTT & skip", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("bee", "dub", "Miruro · Bee (Dub)", "Miruro AniKoto · English Dub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("sun", "sub", "Miruro · Sun (Sub)", "Miruro Icarus · Soft-sub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("sun", "dub", "Miruro · Sun (Dub)", "Miruro Icarus · English Dub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("pewe", "sub", "Miruro · Pewe (Sub)", "Miruro Pewe · Hard-sub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("hop", "sub", "Miruro · Hop (Sub)", "Miruro Hop · Soft-sub HLS + WebVTT", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("ally", "sub", "Miruro · Ally (Sub)", "Miruro Ally · Hard-sub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("kiwi", "sub", "Miruro · Kiwi (Sub)", "Miruro AnimePahe · Native HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("kiwi", "dub", "Miruro · Kiwi (Dub)", "Miruro AnimePahe · English Dub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("moo", "sub", "Miruro · Moo (Sub)", "Miruro Moo · Hard-sub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("bonk", "sub", "Miruro · Bonk (Sub)", "Miruro Bonk · Soft/Hard-sub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("bonk", "dub", "Miruro · Bonk (Dub)", "Miruro Bonk · English Dub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("knob", "sub", "Miruro · Knob (Sub)", "Miruro AniWaves · Hard-sub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("knob", "dub", "Miruro · Knob (Dub)", "Miruro AniWaves · English Dub HLS", tier = AnimeServerDef.Tier.FAST),

        // Direct HTTP Anivexa-compatible providers from Vortex Anime
        AnimeServerDef("kaa", "sub", "KickAssAnime (Sub)", "KickAssAnime CDN · Subtitled HLS + WebVTT", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("kaa", "dub", "KickAssAnime (Dub)", "KickAssAnime CDN · English Dub HLS", tier = AnimeServerDef.Tier.FAST),
        AnimeServerDef("animekai", "sub", "AnimeKai (Sub)", "AnimeKai · Subtitled HLS + WebVTT", tier = AnimeServerDef.Tier.STANDARD),
        AnimeServerDef("animekai", "dub", "AnimeKai (Dub)", "AnimeKai · English Dub HLS", tier = AnimeServerDef.Tier.STANDARD),
        AnimeServerDef("animeonsen", "sub", "AnimeOnsen (Sub)", "AnimeOnsen · DASH + multi-language SSA subs & skip", streamType = "dash", tier = AnimeServerDef.Tier.STANDARD),
        AnimeServerDef("anizone", "sub", "AniZone (Sub)", "AniZone · Subtitled HLS + WebVTT", tier = AnimeServerDef.Tier.STANDARD),
        AnimeServerDef("animegg", "sub", "AnimeGG (Sub)", "AnimeGG · Subtitled HLS/MP4", tier = AnimeServerDef.Tier.STANDARD),
        AnimeServerDef("animegg", "dub", "AnimeGG (Dub)", "AnimeGG · English Dub HLS/MP4", tier = AnimeServerDef.Tier.STANDARD),
        AnimeServerDef("anineko", "sub", "AniNeko (Sub)", "AniNeko · Subtitled HLS + WebVTT", tier = AnimeServerDef.Tier.STANDARD),
        AnimeServerDef("anineko", "dub", "AniNeko (Dub)", "AniNeko · English Dub HLS", tier = AnimeServerDef.Tier.STANDARD),
        // Zoko stays in SLOW tier: fast catalogue and single fixed-1080p rendition (Vortex Anime degradedFastProviders).
        AnimeServerDef("zoko", "sub", "Zoko (Sub)", "Zoko · Subtitled HLS + WebVTT & OP/ED skip", tier = AnimeServerDef.Tier.SLOW, supportsMultiQuality = false, maxQualityHeight = 1080),
        AnimeServerDef("zoko", "dub", "Zoko (Dub)", "Zoko · English Dub HLS + WebVTT", tier = AnimeServerDef.Tier.SLOW, supportsMultiQuality = false, maxQualityHeight = 1080),

        // Language-specific servers (visible in server picker, excluded from automatic English race)
        AnimeServerDef("animeav1", "sub", "AnimeAV1 (Español · Sub)", "AnimeAV1 · Spanish subtitles (VOE HLS)", declaredLanguage = "Spanish", tier = AnimeServerDef.Tier.STANDARD),
        AnimeServerDef("animeav1", "dub", "AnimeAV1 (Español · Dub)", "AnimeAV1 · Latino Spanish dub (VOE HLS)", declaredLanguage = "Spanish", tier = AnimeServerDef.Tier.STANDARD),
        AnimeServerDef("animedekho", "dub", "AnimeDekho (Hindi)", "AnimeDekho · Hindi / Multi-audio", declaredLanguage = "Hindi", tier = AnimeServerDef.Tier.SLOW),

        // Adult-only servers: hidden & never queried while "Hide adult content" is ON.
        AnimeServerDef(
            provider = "hentaiplay",
            audio = "sub",
            displayName = "Backup Server 1 (Sub)",
            description = "Backup Server 1 · Direct HD MP4",
            streamType = "mp4",
            tier = AnimeServerDef.Tier.STANDARD,
            supportsMultiQuality = false,
            maxQualityHeight = 720,
            adultOnly = true,
        ),
        AnimeServerDef(
            provider = "hentaigasm",
            audio = "sub",
            displayName = "Backup Server 2 (Sub)",
            description = "Backup Server 2 · Uncensored Direct MP4",
            streamType = "mp4",
            tier = AnimeServerDef.Tier.STANDARD,
            supportsMultiQuality = false,
            maxQualityHeight = 720,
            adultOnly = true,
        ),
        AnimeServerDef(
            provider = "watchhentai",
            audio = "sub",
            displayName = "Backup Server 3 (Sub)",
            description = "Backup Server 3 · Direct HD MP4",
            streamType = "mp4",
            tier = AnimeServerDef.Tier.STANDARD,
            supportsMultiQuality = false,
            maxQualityHeight = 720,
            adultOnly = true,
        ),
        // HStream (ported from Vortex Anime): sitemap matching, 5 mirrors with live Range probe, H.264 MP4 + English WebVTT.
        AnimeServerDef(
            provider = "hstream",
            audio = "sub",
            displayName = "Backup Server 4 (Sub)",
            description = "Backup Server 4 · Direct HD MP4 + Subs",
            streamType = "mp4",
            tier = AnimeServerDef.Tier.FAST,
            supportsMultiQuality = false,
            maxQualityHeight = 720,
            adultOnly = true,
        ),
    )

    val MIRURO_PROVIDERS: Set<String> = setOf("bee", "sun", "pewe", "hop", "ally", "kiwi", "moo", "bonk", "knob")
    val ADULT_ONLY_PROVIDERS: Set<String> = ALL.filter { it.adultOnly }.mapTo(HashSet()) { it.provider }

    fun visibleServers(
        hideAdult: Boolean = com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent(),
        preferAdultFirst: Boolean = false,
    ): List<AnimeServerDef> {
        val filtered = if (hideAdult) ALL.filterNot { it.adultOnly } else ALL
        if (!preferAdultFirst || hideAdult) return filtered
        val (adult, rest) = filtered.partition { it.adultOnly }
        return adult + rest
    }

    private val byKey: Map<String, AnimeServerDef> = ALL.associateBy { "${it.provider}:${it.audio}" }
    private val firstByProvider: Map<String, AnimeServerDef> = ALL.groupBy { it.provider }.mapValues { it.value.first() }

    /** Returns true if any stream in [streams] is an Vortex Anime anime server descriptor. */
    fun hasAnimeStreams(streams: List<com.rajatsolankii.vortex.features.streams.StreamItem>): Boolean =
        streams.any { VortexAnimeBackend.isAnimeStreamUrl(it.playableDirectUrl) }

    /** Classifies an anime stream into `"sub"`, `"dub"`, or `"multi"` (appears in both tabs). */
    fun audioBucketOf(stream: com.rajatsolankii.vortex.features.streams.StreamItem): String {
        val url = stream.playableDirectUrl.orEmpty()
        if (!VortexAnimeBackend.isAnimeStreamUrl(url)) return "multi"
        val spec = VortexAnimeBackend.parseStreamUrl(url) ?: return "sub"
        return when {
            spec.provider == "vortex2" || url.trimEnd('/').endsWith("/multi", ignoreCase = true) -> "multi"
            spec.audio.equals("dub", ignoreCase = true) -> "dub"
            else -> "sub"
        }
    }

    /** Clean short label for anime server chips, avoiding repeated "(Sub)" / "(Dub)" clutter inside a filtered tab. */
    fun compactLabelFor(stream: com.rajatsolankii.vortex.features.streams.StreamItem): String {
        val url = stream.playableDirectUrl
        val spec = VortexAnimeBackend.parseStreamUrl(url) ?: return stream.name ?: stream.streamLabel
        return when (spec.provider) {
            "vortex2" -> "Vortex 1 · Multi"
            "nxsha" -> "Vortex 7 · Dub"
            "anipm" -> "Ani.pm"
            "anichan" -> "AniChan"
            "animeheaven" -> "AnimeHeaven"
            "yenime" -> "Yenime"
            "bee" -> "Bee · AniKoto"
            "sun" -> "Sun · Icarus"
            "pewe" -> "Pewe"
            "hop" -> "Hop"
            "ally" -> "Ally"
            "kiwi" -> "Kiwi · Pahe"
            "moo" -> "Moo"
            "bonk" -> "Bonk"
            "knob" -> "Knob · Waves"
            "kaa" -> "KickAssAnime"
            "animekai" -> "AnimeKai"
            "animeonsen" -> "AnimeOnsen"
            "anizone" -> "AniZone"
            "animegg" -> "AnimeGG"
            "anineko" -> "AniNeko"
            "zoko" -> "Zoko"
            "animeav1" -> "AnimeAV1 · ES"
            "animedekho" -> "AnimeDekho · HI"
            "hentaiplay" -> "Backup Server 1"
            "hentaigasm" -> "Backup Server 2"
            "watchhentai" -> "Backup Server 3"
            "hstream" -> "Backup Server 4"
            else -> stream.name ?: stream.streamLabel
        }
    }

    /** Filters anime streams to either Sub or Dub while keeping multi-language & external addon streams visible. */
    fun filterByAudioBucket(
        streams: List<com.rajatsolankii.vortex.features.streams.StreamItem>,
        dubSelected: Boolean,
    ): List<com.rajatsolankii.vortex.features.streams.StreamItem> {
        val wanted = if (dubSelected) "dub" else "sub"
        return streams.filter { stream ->
            val bucket = audioBucketOf(stream)
            bucket == "multi" || bucket == wanted
        }
    }

    /**
     * Arranges anime servers according to the selected [quality]:
     * - `AUTO`: keeps default speed/health order.
     * - `1080p`: prefers 1080p-capable servers (fastest tier first).
     * - `720p` / `480p` / `360p`: prefers adaptive multi-rendition HLS/DASH servers so the player
     *   can immediately lock to the lower data-saving rendition, moving single-bitrate servers last.
     */
    fun sortByQuality(
        streams: List<com.rajatsolankii.vortex.features.streams.StreamItem>,
        quality: com.rajatsolankii.vortex.features.player.VideoQualityOption,
    ): List<com.rajatsolankii.vortex.features.streams.StreamItem> {
        if (quality == com.rajatsolankii.vortex.features.player.VideoQualityOption.AUTO) return streams
        val targetHeight = quality.maxHeight ?: return streams
        return streams.withIndex().sortedWith(
            compareBy<IndexedValue<com.rajatsolankii.vortex.features.streams.StreamItem>>(
                { (_, stream) ->
                    val spec = VortexAnimeBackend.parseStreamUrl(stream.playableDirectUrl) ?: return@compareBy 1
                    val def = find(spec.provider, spec.audio) ?: return@compareBy 1
                    if (targetHeight >= 1080) {
                        when {
                            def.maxQualityHeight >= 1080 && def.supportsMultiQuality -> 0
                            def.maxQualityHeight >= 1080 -> 1
                            else -> 2
                        }
                    } else {
                        when {
                            def.supportsMultiQuality -> 0
                            def.maxQualityHeight <= targetHeight -> 1
                            else -> 2
                        }
                    }
                },
                { (_, stream) ->
                    val spec = VortexAnimeBackend.parseStreamUrl(stream.playableDirectUrl)
                        ?: return@compareBy Int.MAX_VALUE
                    AnimeProviderOptimizer.expectedWaitMs(spec.provider).toInt()
                },
                { it.index },
            ),
        ).map { it.value }
    }

    fun find(provider: String, audio: String): AnimeServerDef? =
        byKey["${provider.lowercase()}:${audio.lowercase()}"] ?: firstByProvider[provider.lowercase()]

    fun displayNameFor(provider: String, audio: String): String? =
        find(provider, audio)?.displayName

    fun tierFor(provider: String): AnimeServerDef.Tier =
        firstByProvider[provider.lowercase()]?.tier ?: AnimeServerDef.Tier.STANDARD
}

/**
 * Adaptive per-provider latency & failure-cooldown optimizer modeled on Vortex Anime's
 * `ProviderSpeed` + `SourceFailureCooldowns`.
 *
 * - Tracks exponential moving averages (EMA) for resolve latency & success rate.
 * - Opens short episode-level cooldowns on empty/403/404/429 responses so dead episodes stop
 *   wasting lanes & mobile data.
 * - Opens a 90s provider-wide breaker after 3 consecutive failures.
 * - Never penalizes race-cancelled attempts.
 */
internal object AnimeProviderOptimizer {
    private data class ProviderStats(
        val resolveMs: Double,
        val success: Double,
        val samples: Int,
        val consecutiveFailures: Int,
        val breakerUntilMs: Long,
    )

    private data class EpisodeCooldown(val untilMs: Long)

    private const val ALPHA = 0.30
    private const val FAILURE_COST_MS = 5_000.0
    private const val MIN_BELIEVABLE_MS = 25L
    private const val EPISODE_MISS_COOLDOWN_MS = 3 * 60_000L
    private const val EPISODE_GONE_COOLDOWN_MS = 5 * 60_000L
    private const val BREAKER_THRESHOLD = 3
    private const val BREAKER_COOLDOWN_MS = 90_000L
    private const val MAX_EPISODE_COOLDOWNS = 256

    private val lock = SynchronizedObject()
    private val statsByProvider = HashMap<String, ProviderStats>()
    private val episodeCooldowns = LinkedHashMap<String, EpisodeCooldown>()

    fun recordOutcome(
        provider: String,
        anilistId: Int,
        episode: Int,
        audio: String,
        succeeded: Boolean,
        durationMs: Long,
        statusHint: Int? = null,
        nowMs: Long = CalendarMath.nowMillis(),
    ) {
        val key = provider.lowercase()
        val epKey = "$key:$anilistId:$episode:${audio.lowercase()}"
        synchronized(lock) {
            val tier = VortexAnimeServerRegistry.tierFor(key)
            val prev = statsByProvider[key] ?: ProviderStats(
                resolveMs = tier.priorMs,
                success = tier.priorSuccess,
                samples = 0,
                consecutiveFailures = 0,
                breakerUntilMs = 0L,
            )
            if (succeeded) {
                val nextMs = if (durationMs >= MIN_BELIEVABLE_MS) {
                    prev.resolveMs + ALPHA * (durationMs.toDouble() - prev.resolveMs)
                } else {
                    prev.resolveMs
                }
                statsByProvider[key] = prev.copy(
                    resolveMs = nextMs,
                    success = prev.success + ALPHA * (1.0 - prev.success),
                    samples = prev.samples + 1,
                    consecutiveFailures = 0,
                    breakerUntilMs = 0L,
                )
                episodeCooldowns.remove(epKey)
            } else {
                val streak = prev.consecutiveFailures + 1
                val breakerUntil = when {
                    statusHint == 429 -> nowMs + 10 * 60_000L
                    streak >= BREAKER_THRESHOLD -> nowMs + BREAKER_COOLDOWN_MS
                    else -> prev.breakerUntilMs
                }
                statsByProvider[key] = prev.copy(
                    success = prev.success + ALPHA * (0.0 - prev.success),
                    samples = prev.samples + 1,
                    consecutiveFailures = streak,
                    breakerUntilMs = breakerUntil,
                )
                if (episodeCooldowns.size >= MAX_EPISODE_COOLDOWNS) {
                    episodeCooldowns.entries.firstOrNull()?.key?.let(episodeCooldowns::remove)
                }
                val epCooldown = if (statusHint == 403 || statusHint == 404) {
                    EPISODE_GONE_COOLDOWN_MS
                } else {
                    EPISODE_MISS_COOLDOWN_MS
                }
                episodeCooldowns[epKey] = EpisodeCooldown(nowMs + epCooldown)
            }
        }
    }

    fun isCooling(
        provider: String,
        anilistId: Int,
        episode: Int,
        audio: String,
        nowMs: Long = CalendarMath.nowMillis(),
    ): Boolean {
        val key = provider.lowercase()
        val epKey = "$key:$anilistId:$episode:${audio.lowercase()}"
        return synchronized(lock) {
            val breakerUntil = statsByProvider[key]?.breakerUntilMs ?: 0L
            if (breakerUntil > nowMs) return@synchronized true
            val epCooldown = episodeCooldowns[epKey] ?: return@synchronized false
            if (epCooldown.untilMs > nowMs) return@synchronized true
            episodeCooldowns.remove(epKey)
            false
        }
    }

    fun expectedWaitMs(provider: String): Double {
        val key = provider.lowercase()
        return synchronized(lock) {
            val s = statsByProvider[key] ?: return@synchronized VortexAnimeServerRegistry.tierFor(key).let {
                it.priorMs + (1.0 - it.priorSuccess) * FAILURE_COST_MS
            }
            s.resolveMs + (1.0 - s.success) * FAILURE_COST_MS
        }
    }

    /**
     * Orders [candidates] fastest-and-healthiest first, filtering out cooling entries unless
     * every candidate is cooling (so a viewer never gets stranded on a transient blip).
     */
    fun rankForAutoRace(
        candidates: List<AnimeServerDef>,
        anilistId: Int,
        episode: Int,
        preferDub: Boolean,
        nowMs: Long = CalendarMath.nowMillis(),
        hideAdult: Boolean = com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent(),
        preferHentaiPlay: Boolean = false,
    ): List<AnimeServerDef> {
        val eligible = candidates.filter { it.eligibleForAuto(preferDub) && (!hideAdult || !it.adultOnly) }
        val healthy = eligible.filterNot { isCooling(it.provider, anilistId, episode, it.audio, nowMs) }
            .ifEmpty { eligible }
        // Keep adult backup servers ahead for adult Hentai-category titles (when Hide adult content is OFF
        // and Dub wasn't requested); otherwise keep vortex2 (multi-language) ahead.
        // Interleave independent backend families (Vortex Anime providerAttemptOrder style) so two
        // aliases from the same upstream (e.g. Miruro) never occupy adjacent fallback slots.
        val sorted = healthy.sortedWith(
            compareBy<AnimeServerDef>(
                { priorityBand(it, preferDub, hideAdult, preferHentaiPlay) },
                { audioMatchBand(it, preferDub) },
                { expectedWaitMs(it.provider) },
            ),
        )
        // Interleave strictly within each (priority, audio) band so a Sub server never jumps
        // ahead of a Dub/Multi server when Dub is selected.
        return sorted
            .groupBy { priorityBand(it, preferDub, hideAdult, preferHentaiPlay) * 10 + audioMatchBand(it, preferDub) }
            .entries
            .sortedBy { it.key }
            .flatMap { (_, band) -> interleaveByBackendFamily(band) }
    }

    private fun priorityBand(
        server: AnimeServerDef,
        preferDub: Boolean,
        hideAdult: Boolean,
        preferHentaiPlay: Boolean,
    ): Int = when {
        preferHentaiPlay && !hideAdult && !preferDub && server.adultOnly -> 0
        server.provider == "vortex2" -> 1
        else -> 2
    }

    private fun audioMatchBand(server: AnimeServerDef, preferDub: Boolean): Int = when {
        server.audio == "multi" -> 0
        preferDub && server.audio == "dub" -> 0
        !preferDub && server.audio == "sub" -> 0
        else -> 1
    }

    internal fun interleaveByBackendFamily(ordered: List<AnimeServerDef>): List<AnimeServerDef> {
        if (ordered.size <= 2) return ordered
        val remaining = ordered.toMutableList()
        val result = ArrayList<AnimeServerDef>(ordered.size)
        var lastFamily: String? = null
        while (remaining.isNotEmpty()) {
            val nextIdx = remaining.indexOfFirst { backendFamilyOf(it.provider) != lastFamily }
                .takeIf { it >= 0 } ?: 0
            val chosen = remaining.removeAt(nextIdx)
            result += chosen
            lastFamily = backendFamilyOf(chosen.provider)
        }
        return result
    }

    private fun backendFamilyOf(provider: String): String =
        if (provider in VortexAnimeServerRegistry.MIRURO_PROVIDERS) "miruro" else provider

    internal fun resetForTest() {
        synchronized(lock) {
            statsByProvider.clear()
            episodeCooldowns.clear()
        }
    }
}

/** Shared HTTP / matching / caching helpers for Vortex Anime pure-HTTP providers. */
internal object VortexAnimeHttpProviders {
    private val log = Logger.withTag("VortexAnimeProviders")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val clock = TimeSource.Monotonic
    private val lock = SynchronizedObject()

    private const val CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/137.0.0.0 Mobile Safari/537.36"
    private const val TIMEOUT_MS = 5_500L
    private const val MISS_TTL_MS = 20 * 60_000L
    private const val PLAY_CACHE_TTL_MS = 10 * 60_000L
    private const val TITLE_CACHE_TTL_MS = 6 * 60 * 60_000L
    private const val MAX_CACHE_SIZE = 96
    private const val MIN_TITLE_SCORE = 0.35

    private val MIRURO_CATALOG_KEY = "miruro/catalog".encodeToByteArray()
    private val MIRURO_ORIGINS = listOf(
        "https://www.miruro.to",
        "https://www.miruro.tv",
        "https://www.miruro.bz",
        "https://www.miruro.ru",
        "https://www.miruro.cx",
    )

    private data class CachedValue<T>(val value: T, val storedAt: TimeMark)

    // Shared caches to minimize network requests across episodes & server switches.
    private var preferredMiruroOrigin: String = MIRURO_ORIGINS.first()
    private val miruroTitleIdCache = LinkedHashMap<Int, CachedValue<String>>()
    private val miruroPlayCache = LinkedHashMap<String, CachedValue<JsonObject>>()
    private val yenimePlayCache = LinkedHashMap<String, CachedValue<JsonObject>>()
    private val slugCache = LinkedHashMap<String, CachedValue<String>>()
    private val missCache = LinkedHashMap<String, TimeMark>()

    private data class KaaShow(val slug: String, val title: String, val locales: Set<String>)
    private val kaaShowCache = LinkedHashMap<Int, KaaShow>()

    private data class OnsenEntry(val contentId: String, val episodes: Int)
    private data class OnsenToken(val value: String, val expiresAtMs: Long)
    private val onsenEntryCache = LinkedHashMap<Int, OnsenEntry>()
    private var onsenSearchToken: String? = null
    private var onsenApiToken: OnsenToken? = null

    private data class AnimeAv1Entry(val slug: String, val episodes: Set<Int>)
    private val av1EntryCache = LinkedHashMap<Int, AnimeAv1Entry>()

    private data class AnimeKaiMatch(val base: String, val slug: String)
    private val kaiMatches = LinkedHashMap<Int, AnimeKaiMatch>()
    private var kaiMirrorCursor = 0
    private val KAI_MIRRORS = listOf("https://www3.anikai.cc", "https://www1.anikai.cc", "https://www2.anikai.cc")

    private val hentaiPlayEpisodesCache = LinkedHashMap<Int, CachedValue<Map<Int, String>>>()
    private val hentaiGasmEpisodesCache = LinkedHashMap<Int, CachedValue<Map<Int, String>>>()
    private val watchHentaiEpisodesCache = LinkedHashMap<Int, CachedValue<Map<Int, String>>>()
    private val hstreamCatalogueCache = LinkedHashMap<String, CachedValue<Map<String, List<Int>>>>()
    private val hstreamSlugCache = LinkedHashMap<Int, CachedValue<String>>()

    fun hasMiruroPlayCache(anilistId: Int, episode: Int): Boolean =
        getCached(miruroPlayCache, "$anilistId:$episode", PLAY_CACHE_TTL_MS) != null

    suspend fun resolve(
        spec: VortexAnimeBackend.AnimeStreamSpec,
        descriptorUrl: String,
    ): VortexExtractedMedia? {
        val provider = spec.provider.lowercase()
        val display = VortexAnimeServerRegistry.displayNameFor(provider, spec.audio) ?: provider
        return when {
            provider == "yenime" ->
                resolveYenime(spec.anilistId, spec.episode, spec.audio, descriptorUrl, display)
            provider in VortexAnimeServerRegistry.MIRURO_PROVIDERS ->
                resolveMiruro(spec.anilistId, spec.episode, provider, spec.audio, descriptorUrl, display)
            provider == "kaa" ->
                resolveKickAssAnime(spec.anilistId, spec.episode, spec.audio, descriptorUrl, display)
            provider == "zoko" ->
                resolveZoko(spec.anilistId, spec.episode, spec.audio, descriptorUrl, display)
            provider == "animeonsen" ->
                resolveAnimeOnsen(spec.anilistId, spec.episode, spec.audio, descriptorUrl, display)
            provider == "anizone" ->
                resolveAniZone(spec.anilistId, spec.episode, descriptorUrl, display)
            provider == "animegg" ->
                resolveAnimeGg(spec.anilistId, spec.episode, spec.audio, descriptorUrl, display)
            provider == "anineko" ->
                resolveAniNeko(spec.anilistId, spec.episode, spec.audio, descriptorUrl, display)
            provider == "animekai" ->
                resolveAnimeKai(spec.anilistId, spec.episode, spec.audio, descriptorUrl, display)
            provider == "animeav1" ->
                resolveAnimeAv1(spec.anilistId, spec.episode, spec.audio, descriptorUrl, display)
            provider == "animedekho" ->
                resolveAnimeDekho(spec.anilistId, spec.episode, descriptorUrl, display)
            provider == "hentaiplay" ->
                resolveHentaiPlay(spec.anilistId, spec.episode, descriptorUrl, display)
            provider == "hentaigasm" ->
                resolveHentaiGasm(spec.anilistId, spec.episode, descriptorUrl, display)
            provider == "watchhentai" ->
                resolveWatchHentai(spec.anilistId, spec.episode, descriptorUrl, display)
            provider == "hstream" ->
                resolveHStream(spec.anilistId, spec.episode, descriptorUrl, display)
            else -> null
        }
    }

    // ---- Yenime (direct JSON API -> proxied unencrypted 1080p HLS, sub + dub) -----------

    private const val YENIME_BASE = "https://player.yenime.net"
    private const val YENIME_PLAY_CACHE_TTL_MS = 5 * 60_000L

    private suspend fun resolveYenime(
        anilistId: Int,
        episode: Int,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS) {
        val malId = VortexAnimeBackend.resolveMalId(anilistId) ?: return@withTimeoutOrNull null
        val cacheKey = "$malId:$episode"
        val playObj = getCached(yenimePlayCache, cacheKey, YENIME_PLAY_CACHE_TTL_MS) ?: run {
            val fetched = getJson(
                url = "$YENIME_BASE/anime-src/mal/$malId/$episode",
                headers = mapOf(
                    "Referer" to "$YENIME_BASE/anime/mal/$malId/$episode",
                    "Accept" to "application/json",
                ),
            ) ?: return@withTimeoutOrNull null
            if (fetched.arr("sources").isEmpty()) return@withTimeoutOrNull null
            putCached(yenimePlayCache, cacheKey, fetched)
            fetched
        }

        parseYenimeSkipWindow(playObj)?.let { window ->
            VortexAnimeBackend.rememberSkipWindow(anilistId, episode, window)
        }

        val media = parseYenimePlay(playObj, audio, descriptorUrl, displayName)
        if (media != null) log.i { "Yenime resolved anilist:$anilistId (mal:$malId) ep=$episode ($audio): subs=${media.subtitles.size}" }
        media
    }

    internal fun parseYenimeSkipWindow(play: JsonObject): VortexAnimeBackend.AnimeSkipWindow? {
        fun validRange(obj: JsonObject?): Pair<Double, Double>? {
            val start = obj?.dbl("start") ?: return null
            val end = obj.dbl("end") ?: return null
            return if (start >= 0.0 && end > start) start to end else null
        }
        val intro = validRange(play.obj("intro"))
        val outro = validRange(play.obj("outro"))
        if (intro == null && outro == null) return null
        return VortexAnimeBackend.AnimeSkipWindow(
            introStart = intro?.first,
            introEnd = intro?.second,
            outroStart = outro?.first,
            outroEnd = outro?.second,
        )
    }

    internal fun parseYenimePlay(
        play: JsonObject,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? {
        val wantedAudio = if (audio.equals("dub", ignoreCase = true)) "dub" else "sub"
        val chosen = play.arr("sources")
            .mapNotNull { it as? JsonObject }
            .firstOrNull { source ->
                source.str("audio").equals(wantedAudio, ignoreCase = true) &&
                    source.str("url")?.startsWith("http") == true
            } ?: return null

        val streamUrl = chosen.str("url") ?: return null
        val streamType = chosen.str("type")?.lowercase()?.takeIf { it.isNotBlank() }
            ?: if (".m3u8" in streamUrl) "hls" else "mp4"
        val headers = mapOf(
            "User-Agent" to CHROME_UA,
            "Referer" to "$YENIME_BASE/",
            "Origin" to YENIME_BASE,
        )
        val subtitles = chosen.arr("tracks")
            .mapNotNull { it as? JsonObject }
            .filter { it.str("file")?.startsWith("http") == true }
            .sortedWith(
                compareByDescending<JsonObject> { it.bool("default") == true }
                    .thenByDescending { it.str("label").orEmpty().startsWith("english", ignoreCase = true) },
            )
            .map { track ->
                val label = track.str("label")?.trim()?.takeIf(String::isNotEmpty) ?: "Subtitles"
                StreamSubtitle(
                    url = track.str("file").orEmpty(),
                    language = normalizeLanguageLabel(label),
                    name = label,
                    headers = headers,
                )
            }
            .distinctBy(StreamSubtitle::url)

        return VortexExtractedMedia(
            url = streamUrl,
            headers = headers,
            subtitles = subtitles,
            streamType = streamType,
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    // ---- Miruro Catalog API (9 native HLS servers, 1 cached request per episode) ---------

    internal fun decodeMiruroCatalogBody(bytes: ByteArray): String? {
        val unmasked = ByteArray(bytes.size) { idx ->
            (bytes[idx].toInt() xor MIRURO_CATALOG_KEY[idx % MIRURO_CATALOG_KEY.size].toInt()).toByte()
        }
        return gunzipBytes(unmasked)?.decodeToString()
    }

    private suspend fun miruroGet(path: String): String? {
        val origins = synchronized(lock) {
            listOf(preferredMiruroOrigin) + MIRURO_ORIGINS.filterNot { it == preferredMiruroOrigin }
        }
        for (origin in origins) {
            val resp = runCatching {
                withTimeoutOrNull(TIMEOUT_MS) {
                    httpRequestRaw(
                        method = "GET",
                        url = "$origin/api/$path",
                        headers = mapOf(
                            "User-Agent" to CHROME_UA,
                            "Referer" to "$origin/",
                            "Sec-Fetch-Site" to "same-origin",
                            "Sec-Fetch-Mode" to "cors",
                            "Sec-Fetch-Dest" to "empty",
                            "Accept" to "application/json, application/octet-stream;q=0.9, */*;q=0.8",
                        ),
                        body = "",
                        followRedirects = true,
                        maxResponseBodyBytes = 2 * 1024 * 1024,
                    )
                }
            }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: continue

            if (resp.status in 400..499) return null // API refusal applies across all mirrors.
            if (resp.status !in 200..299) continue
            val contentType = resp.headers.entries
                .firstOrNull { it.key.equals("content-type", ignoreCase = true) }
                ?.value.orEmpty().substringBefore(';').trim().lowercase()
            val text = if (contentType == "application/octet-stream") {
                decodeMiruroCatalogBody(resp.bodyBytes)
            } else {
                resp.body
            }
            if (!text.isNullOrBlank()) {
                synchronized(lock) { preferredMiruroOrigin = origin }
                return text
            }
        }
        return null
    }

    private suspend fun resolveMiruro(
        anilistId: Int,
        episode: Int,
        providerKey: String,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? {
        val playKey = "$anilistId:$episode"
        val playObj = getCached(miruroPlayCache, playKey, PLAY_CACHE_TTL_MS) ?: run {
            val miruroId = getCached(miruroTitleIdCache, anilistId, TITLE_CACHE_TTL_MS) ?: run {
                if (isMissed("miruro:$anilistId")) return null
                val titleText = miruroGet("v1/anime?anilist_id_in=$anilistId&limit=100") ?: return null
                val parsedId = parseMiruroTitleId(titleText)
                if (parsedId == null) {
                    markMissed("miruro:$anilistId")
                    return null
                }
                putCached(miruroTitleIdCache, anilistId, parsedId)
                parsedId
            }
            val playText = miruroGet("v1/anime/$miruroId/episodes/$episode/play") ?: return null
            val parsed = runCatching { json.parseToJsonElement(playText) as? JsonObject }.getOrNull() ?: return null
            putCached(miruroPlayCache, playKey, parsed)
            parsed
        }

        val media = parseMiruroPlay(playObj, providerKey, audio, descriptorUrl, displayName)
        if (media != null) log.i { "Miruro[$providerKey] resolved anilist:$anilistId ep=$episode ($audio)" }
        return media
    }

    internal fun parseMiruroTitleId(text: String): String? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val first = root.arr("data").firstOrNull() as? JsonObject ?: return null
        return first.str("id")?.takeIf { it.isNotBlank() }
    }

    internal fun parseMiruroPlay(
        play: JsonObject,
        providerKey: String,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? {
        val wantedTracks = if (audio.equals("dub", ignoreCase = true)) {
            listOf("dub")
        } else {
            listOf("ssub", "sub")
        }
        val providerObj = wantedTracks.firstNotNullOfOrNull { wanted ->
            play.arr("tracks")
                .mapNotNull { it as? JsonObject }
                .firstOrNull { it.str("track").equals(wanted, ignoreCase = true) }
                ?.arr("providers")
                .orEmpty()
                .mapNotNull { it as? JsonObject }
                .firstOrNull { it.str("provider").equals(providerKey, ignoreCase = true) }
        } ?: return null

        val servers = providerObj.arr("servers").mapNotNull { it as? JsonObject }
        val chosenStream = servers.firstNotNullOfOrNull { server ->
            val rawHeaders = server.obj("headers").orEmpty().mapNotNull { (k, v) ->
                (v as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)?.let { k to it }
            }.toMap()
            server.arr("streams").mapNotNull { it as? JsonObject }.firstNotNullOfOrNull { s ->
                val streamUrl = s.str("url")?.takeIf { it.startsWith("http") } ?: return@firstNotNullOfOrNull null
                val format = s.str("format")?.lowercase() ?: if (".m3u8" in streamUrl) "hls" else "mp4"
                Triple(streamUrl, format, rawHeaders)
            }
        } ?: return null

        val headers = LinkedHashMap<String, String>().apply {
            put("User-Agent", CHROME_UA)
            putAll(chosenStream.third)
        }
        val subReferer = headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
        val subtitles = providerObj.arr("subtitles").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val url = (o.str("file") ?: o.str("url"))?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val label = o.str("label") ?: o.str("language") ?: "Subtitle"
            val lang = o.str("language")?.takeIf { it.isNotBlank() } ?: normalizeLanguageLabel(label)
            StreamSubtitle(
                url = url,
                language = lang,
                name = label,
                headers = buildMap {
                    put("User-Agent", CHROME_UA)
                    subReferer?.let { put("Referer", it) }
                },
            )
        }.distinctBy(StreamSubtitle::url)

        return VortexExtractedMedia(
            url = chosenStream.first,
            headers = headers,
            subtitles = subtitles,
            streamType = chosenStream.second,
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    // ---- KickAssAnime (JSON API -> krussdomi HLS) ----------------------------------------

    private const val KAA_BASE = "https://kaa.al"
    private const val KAA_PLAYER_ORIGIN = "https://krussdomi.com"
    private const val KAA_HLS_BASE = "https://hls.krussdomi.com/manifest"

    private suspend fun resolveKickAssAnime(
        anilistId: Int,
        episode: Int,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS) {
        val show = synchronized(lock) { kaaShowCache[anilistId] } ?: run {
            if (isMissed("kaa:$anilistId")) return@withTimeoutOrNull null
            val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
            val candidates = titles.take(2).flatMap { title ->
                val resp = runCatching {
                    httpRequestRaw(
                        method = "POST",
                        url = "$KAA_BASE/api/fsearch",
                        headers = mapOf(
                            "User-Agent" to CHROME_UA,
                            "Content-Type" to "application/json",
                            "Accept" to "application/json",
                            "Referer" to "$KAA_BASE/",
                        ),
                        body = buildJsonObject { put("query", title) }.toString(),
                    )
                }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return@flatMap emptyList()
                if (resp.status !in 200..299) return@flatMap emptyList()
                val root = runCatching { json.parseToJsonElement(resp.body) as? JsonObject }.getOrNull() ?: return@flatMap emptyList()
                root.arr("result").mapNotNull { el ->
                    val row = el as? JsonObject ?: return@mapNotNull null
                    val slug = row.str("slug") ?: return@mapNotNull null
                    val t = row.str("title_en") ?: row.str("title") ?: slug
                    val locales = row.arr("locales").mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
                    KaaShow(slug, t, locales)
                }
            }.distinctBy { it.slug }
            val best = candidates.maxByOrNull { bestTitleScore(titles, it.title) }
            if (best == null || bestTitleScore(titles, best.title) < MIN_TITLE_SCORE) {
                markMissed("kaa:$anilistId")
                return@withTimeoutOrNull null
            }
            synchronized(lock) {
                if (kaaShowCache.size >= MAX_CACHE_SIZE) kaaShowCache.entries.firstOrNull()?.key?.let(kaaShowCache::remove)
                kaaShowCache[anilistId] = best
            }
            best
        }

        val wantsDub = audio.equals("dub", ignoreCase = true)
        val locale = if (wantsDub) "en-US" else "ja-JP"
        if (show.locales.isNotEmpty() && locale !in show.locales) return@withTimeoutOrNull null

        val epList = getJson("$KAA_BASE/api/show/${show.slug}/episodes?ep=$episode&lang=$locale", mapOf("Referer" to "$KAA_BASE/"))
            ?: return@withTimeoutOrNull null
        val epSlug = epList.arr("result").mapNotNull { it as? JsonObject }
            .firstOrNull { (it.dbl("episode_number")?.toInt()) == episode }
            ?.str("slug") ?: return@withTimeoutOrNull null
        val detail = getJson("$KAA_BASE/api/show/${show.slug}/episode/ep-$episode-$epSlug", mapOf("Referer" to "$KAA_BASE/"))
            ?: return@withTimeoutOrNull null
        val playerUrl = detail.arr("servers").mapNotNull { it as? JsonObject }
            .firstNotNullOfOrNull { s ->
                val src = s.str("src") ?: return@firstNotNullOfOrNull null
                src.takeIf { s.str("name").equals("VidStreaming", true) || it.contains("source=vidstream", true) }
            } ?: return@withTimeoutOrNull null
        val playerId = queryParam(playerUrl, "id") ?: return@withTimeoutOrNull null
        val playerHtml = getText(playerUrl, mapOf("Referer" to "$KAA_BASE/")).orEmpty()
        val subs = parseKaaSubtitles(playerHtml)

        VortexExtractedMedia(
            url = "$KAA_HLS_BASE/$playerId/master.m3u8",
            headers = mapOf(
                "User-Agent" to CHROME_UA,
                "Referer" to "$KAA_PLAYER_ORIGIN/",
                "Origin" to KAA_PLAYER_ORIGIN,
            ),
            subtitles = subs,
            streamType = "hls",
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    internal fun parseKaaSubtitles(html: String): List<StreamSubtitle> {
        val decoded = decodeHtmlEntities(html)
        return KAA_SUB_REGEX.findAll(decoded).map { m ->
            val lang = m.groupValues[1].ifBlank { "en" }
            val name = m.groupValues[2].ifBlank { lang }
            StreamSubtitle(
                url = m.groupValues[3],
                language = lang,
                name = name,
                headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "$KAA_PLAYER_ORIGIN/"),
            )
        }.distinctBy(StreamSubtitle::url).toList()
    }

    // ---- Zoko (base64 + XOR `otaku-embed-v1`) -------------------------------------------

    private const val ZOKO_BASE = "https://zokoanime.video"
    private const val ZOKO_KEY = "otaku-embed-v1"

    private suspend fun resolveZoko(
        anilistId: Int,
        episode: Int,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS) {
        val malId = VortexAnimeBackend.resolveMalId(anilistId) ?: return@withTimeoutOrNull null
        val track = if (audio.equals("dub", ignoreCase = true)) "dub" else "sub"
        val html = getText("$ZOKO_BASE/stream/mal/$malId/$episode/$track") ?: return@withTimeoutOrNull null
        val payload = decodeZokoPayload(html) ?: return@withTimeoutOrNull null
        val src = payload.str("src")?.takeIf { it.startsWith("http") } ?: return@withTimeoutOrNull null

        payload.obj("skip")?.let { skip ->
            val intro = skip.obj("intro")
            val outro = skip.obj("outro")
            VortexAnimeBackend.rememberSkipWindow(
                anilistId,
                episode,
                VortexAnimeBackend.AnimeSkipWindow(
                    introStart = intro?.dbl("start"),
                    introEnd = intro?.dbl("end"),
                    outroStart = outro?.dbl("start"),
                    outroEnd = outro?.dbl("end"),
                ),
            )
        }

        val subs = payload.arr("subtitles").mapNotNull { it as? JsonObject }
            .filter { it.str("src")?.startsWith("http") == true }
            .sortedByDescending { it.bool("default") == true }
            .map { s ->
                val label = s.str("label")?.trim()?.takeIf(String::isNotEmpty) ?: "Subtitles"
                StreamSubtitle(
                    url = s.str("src").orEmpty(),
                    language = normalizeLanguageLabel(label),
                    name = label,
                    headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "$ZOKO_BASE/"),
                )
            }.distinctBy(StreamSubtitle::url)

        VortexExtractedMedia(
            url = src,
            headers = mapOf(
                "User-Agent" to CHROME_UA,
                "Referer" to "$ZOKO_BASE/",
                "Origin" to ZOKO_BASE,
            ),
            subtitles = subs,
            streamType = "hls",
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    @OptIn(ExperimentalEncodingApi::class)
    internal fun decodeZokoPayload(pageHtml: String): JsonObject? {
        val blob = ZOKO_PAYLOAD_REGEX.find(pageHtml)?.groupValues?.get(1) ?: return null
        val bytes = runCatching { Base64.decode(blob) }.getOrNull() ?: return null
        val keyBytes = ZOKO_KEY.encodeToByteArray()
        for (i in bytes.indices) {
            bytes[i] = (bytes[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
        }
        return runCatching { json.parseToJsonElement(bytes.decodeToString()) as? JsonObject }.getOrNull()
    }

    // ---- AnimeOnsen (JSON API + DASH + multi-lang SSA subs) ------------------------------

    private const val ONSEN_BASE = "https://www.animeonsen.xyz"
    private const val ONSEN_API = "https://api.animeonsen.xyz/v4"
    private const val ONSEN_SEARCH = "https://search.animeonsen.xyz/indexes/content/search"
    private const val ONSEN_TOKEN = "https://auth.animeonsen.xyz/oauth/token"
    private const val ONSEN_CLIENT_ID = "f296be26-28b5-4358-b5a1-6259575e23b7"
    private const val ONSEN_CLIENT_SECRET = "349038c4157d0480784753841217270c3c5b35f4281eaee029de21cb04084235"

    private suspend fun resolveAnimeOnsen(
        anilistId: Int,
        episode: Int,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS) {
        if (audio.equals("dub", ignoreCase = true)) return@withTimeoutOrNull null
        val entry = synchronized(lock) { onsenEntryCache[anilistId] } ?: run {
            if (isMissed("onsen:$anilistId")) return@withTimeoutOrNull null
            val searchTok = ensureOnsenSearchToken() ?: return@withTimeoutOrNull null
            val apiTok = ensureOnsenApiToken() ?: return@withTimeoutOrNull null
            val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
            val malId = VortexAnimeBackend.resolveMalId(anilistId)
            val hits = titles.take(2).flatMap { q ->
                val resp = runCatching {
                    httpRequestRaw(
                        method = "POST",
                        url = ONSEN_SEARCH,
                        headers = onsenHeaders() + ("Authorization" to "Bearer $searchTok") + ("Content-Type" to "application/json"),
                        body = buildJsonObject { put("q", q) }.toString(),
                    )
                }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return@flatMap emptyList()
                if (resp.status !in 200..299) return@flatMap emptyList()
                val root = runCatching { json.parseToJsonElement(resp.body) as? JsonObject }.getOrNull() ?: return@flatMap emptyList()
                root.arr("hits").mapNotNull { el ->
                    val row = el as? JsonObject ?: return@mapNotNull null
                    val id = row.str("content_id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                    val t = listOfNotNull(row.str("content_title"), row.str("content_title_en"), row.str("content_title_jp"))
                    id to t
                }
            }.distinctBy { it.first }

            val confirmed = if (malId != null) {
                hits.take(3).firstNotNullOfOrNull { (id, _) ->
                    val detail = getJson("$ONSEN_API/content/$id/extensive", onsenHeaders() + ("Authorization" to "Bearer $apiTok"))
                    if (detail?.int("mal_id") == malId) OnsenEntry(id, detail.int("total_episodes") ?: 0) else null
                }
            } else {
                val best = hits.maxByOrNull { (_, ts) -> ts.maxOfOrNull { bestTitleScore(titles, it) } ?: 0.0 }
                best?.takeIf { (_, ts) -> (ts.maxOfOrNull { bestTitleScore(titles, it) } ?: 0.0) >= 0.60 }
                    ?.let { (id, _) ->
                        val detail = getJson("$ONSEN_API/content/$id/extensive", onsenHeaders() + ("Authorization" to "Bearer $apiTok"))
                        detail?.let { OnsenEntry(id, it.int("total_episodes") ?: 0) }
                    }
            }
            if (confirmed == null || confirmed.episodes <= 0) {
                markMissed("onsen:$anilistId")
                return@withTimeoutOrNull null
            }
            synchronized(lock) {
                if (onsenEntryCache.size >= MAX_CACHE_SIZE) onsenEntryCache.entries.firstOrNull()?.key?.let(onsenEntryCache::remove)
                onsenEntryCache[anilistId] = confirmed
            }
            confirmed
        }
        if (episode !in 1..entry.episodes) return@withTimeoutOrNull null
        val apiTok = ensureOnsenApiToken() ?: return@withTimeoutOrNull null
        val video = getJson("$ONSEN_API/content/${entry.contentId}/video/$episode", onsenHeaders() + ("Authorization" to "Bearer $apiTok"))
            ?: return@withTimeoutOrNull null
        val uri = video.obj("uri") ?: return@withTimeoutOrNull null
        val streamUrl = uri.str("stream")?.takeIf { it.startsWith("http") } ?: return@withTimeoutOrNull null
        val subs = uri.obj("subtitles").orEmpty().mapNotNull { (tag, value) ->
            val url = (value as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val lang = tag.substringBefore('-').lowercase().ifBlank { "und" }
            StreamSubtitle(
                url = url,
                language = lang,
                name = onsenSubLabel(tag),
                headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "$ONSEN_BASE/", "Origin" to ONSEN_BASE),
            )
        }.sortedWith(compareByDescending<StreamSubtitle> { it.language == "en" }.thenBy { it.name })

        video.obj("metadata")?.arr("episode")?.getOrNull(1)?.let { it as? JsonObject }?.let { epMeta ->
            val s = epMeta.str("skipIntro_s")?.toDoubleOrNull() ?: epMeta.dbl("skipIntro_s")
            val e = epMeta.str("skipIntro_e")?.toDoubleOrNull() ?: epMeta.dbl("skipIntro_e")
            if (s != null && e != null && e > s) {
                VortexAnimeBackend.rememberSkipWindow(anilistId, episode, VortexAnimeBackend.AnimeSkipWindow(introStart = s, introEnd = e))
            }
        }

        VortexExtractedMedia(
            url = streamUrl,
            headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "$ONSEN_BASE/", "Origin" to ONSEN_BASE),
            subtitles = subs,
            streamType = "dash",
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    private suspend fun ensureOnsenSearchToken(): String? {
        synchronized(lock) { onsenSearchToken }?.let { return it }
        val html = getText("$ONSEN_BASE/", onsenHeaders()) ?: return null
        val tok = (ONSEN_TOKEN_REGEX.find(html) ?: ONSEN_TOKEN_REV_REGEX.find(html))?.groupValues?.get(1) ?: return null
        synchronized(lock) { onsenSearchToken = tok }
        return tok
    }

    private suspend fun ensureOnsenApiToken(): String? {
        val now = CalendarMath.nowMillis()
        synchronized(lock) { onsenApiToken?.takeIf { now < it.expiresAtMs }?.value }?.let { return it }
        val resp = runCatching {
            httpRequestRaw(
                method = "POST",
                url = ONSEN_TOKEN,
                headers = onsenHeaders() + ("Content-Type" to "application/x-www-form-urlencoded"),
                body = "client_id=$ONSEN_CLIENT_ID&client_secret=$ONSEN_CLIENT_SECRET&grant_type=client_credentials",
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return null
        if (resp.status !in 200..299) return null
        val root = runCatching { json.parseToJsonElement(resp.body) as? JsonObject }.getOrNull() ?: return null
        val tok = root.str("access_token") ?: return null
        val expiresMs = (root.int("expires_in") ?: 3_600) * 1000L
        synchronized(lock) { onsenApiToken = OnsenToken(tok, now + expiresMs - 60_000L) }
        return tok
    }

    private fun onsenHeaders() = mapOf("User-Agent" to CHROME_UA, "Accept" to "application/json, text/plain, */*", "Referer" to "$ONSEN_BASE/", "Origin" to ONSEN_BASE)

    private fun onsenSubLabel(tag: String): String = when (tag) {
        "ar-ME" -> "Arabic"; "de-DE" -> "German"; "en-US" -> "English"; "es-ES" -> "Spanish"
        "es-LA" -> "Spanish (Latin America)"; "fr-FR" -> "French"; "it-IT" -> "Italian"
        "pt-BR" -> "Portuguese (Brazil)"; "ru-RU" -> "Russian"; else -> tag
    }

    // ---- AniZone -------------------------------------------------------------------------

    private const val ANIZONE_BASE = "https://anizone.to"

    private suspend fun resolveAniZone(
        anilistId: Int,
        episode: Int,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS) {
        val slug = resolveSlug("anizone", anilistId) { query ->
            val html = getText("$ANIZONE_BASE/anime?search=${query.encodeQueryValue()}") ?: return@resolveSlug emptyList()
            ANIZONE_LINK_REGEX.findAll(html).map { m ->
                val s = m.groupValues[1]
                val prefix = html.substring((m.range.first - 2_000).coerceAtLeast(0), m.range.first)
                val title = ANIZONE_TITLE_REGEX.findAll(prefix).lastOrNull()?.groupValues?.get(1)
                    ?.replace("\\'", "'") ?: s.replace('-', ' ')
                s to title
            }.distinctBy { it.first }.toList()
        } ?: return@withTimeoutOrNull null

        val pageUrl = "$ANIZONE_BASE/anime/$slug/$episode"
        val html = getText(pageUrl, mapOf("Referer" to "$ANIZONE_BASE/anime/$slug")) ?: return@withTimeoutOrNull null
        val hls = ANIZONE_MEDIA_REGEX.find(html)?.groupValues?.get(1)?.let(::decodeHtmlEntities)
            ?: HLS_URL_REGEX.find(html)?.value?.let(::decodeHtmlEntities)
            ?: return@withTimeoutOrNull null
        val subs = TRACK_TAG_REGEX.findAll(html).mapNotNull { match ->
            val tag = match.value
            if (!htmlAttr(tag, "kind").equals("subtitles", true)) return@mapNotNull null
            val url = htmlAttr(tag, "src").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val label = htmlAttr(tag, "label").ifBlank { "Subtitle" }
            val lang = htmlAttr(tag, "srclang").ifBlank { normalizeLanguageLabel(label) }
            StreamSubtitle(
                url = absoluteUrl(ANIZONE_BASE, url),
                language = lang,
                name = label,
                headers = mapOf("User-Agent" to CHROME_UA, "Referer" to pageUrl),
            )
        }.distinctBy(StreamSubtitle::url).toList()

        VortexExtractedMedia(
            url = hls,
            headers = mapOf("User-Agent" to CHROME_UA, "Referer" to pageUrl),
            subtitles = subs,
            streamType = "hls",
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    // ---- AnimeGG -------------------------------------------------------------------------

    private const val ANIMEGG_BASE = "https://www.animegg.org"

    private suspend fun resolveAnimeGg(
        anilistId: Int,
        episode: Int,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS) {
        val slug = resolveSlug("animegg", anilistId) { query ->
            val html = getText("$ANIMEGG_BASE/search/?q=${query.encodeQueryValue()}") ?: return@resolveSlug emptyList()
            ANIMEGG_SEARCH_REGEX.findAll(html).mapNotNull { m ->
                val href = htmlAttr(m.groupValues[1], "href")
                val id = ANIMEGG_SERIES_REGEX.find(href)?.groupValues?.get(1) ?: return@mapNotNull null
                val title = STRONG_REGEX.find(m.groupValues[2])?.groupValues?.get(1)?.let(::stripTags) ?: id.replace('-', ' ')
                id to title
            }.distinctBy { it.first }.toList()
        } ?: return@withTimeoutOrNull null

        val seriesHtml = getText("$ANIMEGG_BASE/series/$slug") ?: return@withTimeoutOrNull null
        val epSlug = ANIMEGG_LI_REGEX.findAll(seriesHtml).firstNotNullOfOrNull { m ->
            val block = m.groupValues[1]
            if (!block.contains("anm_det_pop")) return@firstNotNullOfOrNull null
            val num = ANIMEGG_NUM_REGEX.find(block)?.groupValues?.get(1)?.toIntOrNull() ?: return@firstNotNullOfOrNull null
            if (num != episode) return@firstNotNullOfOrNull null
            val anchor = ANIMEGG_A_REGEX.find(block)?.value ?: return@firstNotNullOfOrNull null
            htmlAttr(anchor, "href").trimStart('/').substringBefore('#').takeIf { it.isNotBlank() }
        } ?: return@withTimeoutOrNull null

        val watchHtml = getText("$ANIMEGG_BASE/$epSlug", mapOf("Referer" to ANIMEGG_BASE)) ?: return@withTimeoutOrNull null
        val wantedAudio = if (audio.equals("dub", ignoreCase = true)) "dub" else "sub"
        val ids = ANIMEGG_TAB_REGEX.findAll(watchHtml).mapNotNull { m ->
            val id = htmlAttr(m.value, "data-id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val tabAudio = if (htmlAttr(m.value, "data-version").startsWith("dub", true)) "dub" else "sub"
            if (tabAudio == wantedAudio) id else null
        }.take(3).toList()

        for (id in ids) {
            val embed = "$ANIMEGG_BASE/embed/$id"
            val embedHtml = getText(embed, mapOf("Referer" to ANIMEGG_BASE)) ?: continue
            val hls = HLS_URL_REGEX.find(embedHtml)?.value?.let { absoluteUrl(ANIMEGG_BASE, decodeHtmlEntities(it)) }
            if (hls != null) {
                return@withTimeoutOrNull VortexExtractedMedia(
                    url = hls,
                    headers = mapOf("User-Agent" to CHROME_UA, "Referer" to embed),
                    streamType = "hls",
                    embedUrl = descriptorUrl,
                    server = null,
                    displayNameOverride = displayName,
                )
            }
            val mp4 = MP4_FILE_REGEX.find(embedHtml)?.groupValues?.get(1)?.let { absoluteUrl(ANIMEGG_BASE, it) }
            if (mp4 != null) {
                return@withTimeoutOrNull VortexExtractedMedia(
                    url = mp4,
                    headers = mapOf("User-Agent" to CHROME_UA, "Referer" to embed),
                    streamType = "mp4",
                    embedUrl = descriptorUrl,
                    server = null,
                    displayNameOverride = displayName,
                )
            }
        }
        null
    }

    // ---- AniNeko -------------------------------------------------------------------------

    private const val ANINEKO_BASE = "https://anineko.to"

    private suspend fun resolveAniNeko(
        anilistId: Int,
        episode: Int,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS) {
        val slug = resolveSlug("anineko", anilistId) { query ->
            val html = getText("$ANINEKO_BASE/browser?keyword=${query.encodeQueryValue()}") ?: return@resolveSlug emptyList()
            ANINEKO_CARD_REGEX.findAll(html).mapNotNull { m ->
                val s = m.groupValues[1]
                val title = stripTags(m.groupValues[2]).ifBlank { s.replace('-', ' ') }
                s to title
            }.distinctBy { it.first }.toList()
        } ?: return@withTimeoutOrNull null

        val watchUrl = "$ANINEKO_BASE/watch/$slug/ep-$episode"
        val html = getText(watchUrl, mapOf("Referer" to "$ANINEKO_BASE/watch/$slug")) ?: return@withTimeoutOrNull null
        val wantedAudio = if (audio.equals("dub", ignoreCase = true)) "dub" else "sub"
        val embeds = ANINEKO_PANEL_REGEX.findAll(html).flatMap { panel ->
            val panelAudio = if (panel.groupValues[1].contains("dub", true)) "dub" else "sub"
            if (panelAudio != wantedAudio) emptySequence()
            else DATA_VIDEO_REGEX.findAll(panel.groupValues[2]).map { decodeHtmlEntities(it.groupValues[1]) }
        }.distinct().take(3).toList()

        for (embed in embeds) {
            val embedHtml = getText(embed, mapOf("Referer" to "$ANINEKO_BASE/")) ?: continue
            val hls = HLS_URL_REGEX.find(embedHtml)?.value?.let { absoluteUrl(embed, decodeHtmlEntities(it)) } ?: continue
            val subUrl = queryParam(embed, "sub")?.takeIf { it.startsWith("http") }
            val subs = if (subUrl != null) {
                listOf(StreamSubtitle(subUrl, "en", "English", mapOf("User-Agent" to CHROME_UA, "Referer" to embed)))
            } else emptyList()
            return@withTimeoutOrNull VortexExtractedMedia(
                url = hls,
                headers = mapOf("User-Agent" to CHROME_UA, "Referer" to embed),
                subtitles = subs,
                streamType = "hls",
                embedUrl = descriptorUrl,
                server = null,
                displayNameOverride = displayName,
            )
        }
        null
    }

    // ---- AnimeKai (rotating mirror cursor, MAL confirmation) -----------------------------

    private suspend fun resolveAnimeKai(
        anilistId: Int,
        episode: Int,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS + 1_500L) {
        val match = synchronized(lock) { kaiMatches[anilistId] } ?: run {
            if (isMissed("animekai:$anilistId")) return@withTimeoutOrNull null
            val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
            val malId = VortexAnimeBackend.resolveMalId(anilistId)
            val start = synchronized(lock) { kaiMirrorCursor }
            var found: AnimeKaiMatch? = null
            for (offset in 0 until 2) {
                val base = KAI_MIRRORS[(start + offset) % KAI_MIRRORS.size]
                val seen = mutableSetOf<String>()
                var best: Pair<String, Double>? = null
                for (title in titles.take(2)) {
                    val html = getText("$base/browser?keyword=${title.encodeQueryValue()}", mapOf("Referer" to "$base/")) ?: continue
                    val cards = parseKaiCards(html).filter { seen.add(it.first) }
                        .sortedByDescending { bestTitleScore(titles, it.second) }.take(5)
                    for ((slug, name) in cards) {
                        val sc = bestTitleScore(titles, name)
                        if (best == null || sc > best.second) best = slug to sc
                        if (malId != null) {
                            val watch = getText("$base/watch/$slug", mapOf("Referer" to "$base/")) ?: continue
                            if (KAI_MAL_REGEX.find(watch)?.groupValues?.get(1)?.toIntOrNull() == malId) {
                                found = AnimeKaiMatch(base, slug)
                                break
                            }
                        }
                    }
                    if (found != null) break
                    if (malId == null && (best?.second ?: 0.0) >= MIN_TITLE_SCORE) break
                }
                if (found == null && best != null && best.second >= MIN_TITLE_SCORE) found = AnimeKaiMatch(base, best.first)
                if (found != null) {
                    synchronized(lock) {
                        kaiMirrorCursor = KAI_MIRRORS.indexOf(found.base).takeIf { it >= 0 } ?: 0
                        if (kaiMatches.size >= MAX_CACHE_SIZE) kaiMatches.entries.firstOrNull()?.key?.let(kaiMatches::remove)
                        kaiMatches[anilistId] = found
                    }
                    break
                }
            }
            if (found == null) {
                markMissed("animekai:$anilistId")
                return@withTimeoutOrNull null
            }
            found
        }

        val epHtml = getText("${match.base}/watch/${match.slug}/ep-$episode", mapOf("Referer" to "${match.base}/watch/${match.slug}"))
            ?: return@withTimeoutOrNull null
        val wantedLangs = if (audio.equals("dub", ignoreCase = true)) setOf("dub") else setOf("hsub", "sub", "softsub")
        val servers = parseKaiServers(epHtml).filter { it.first in wantedLangs }.take(4)
        for ((_, videoUrl) in servers) {
            var embed = absoluteUrl(match.base, videoUrl)
            if (KAI_IFRAME_HOST_REGEX.containsMatchIn(embed)) {
                val wrapper = getText(embed, mapOf("Referer" to "${match.base}/")) ?: continue
                val nested = IFRAME_SRC_REGEX.find(wrapper)?.groupValues?.get(1)
                if (!nested.isNullOrBlank()) embed = absoluteUrl(embed, nested)
            }
            val html = getText(embed, mapOf("Referer" to "${match.base}/")) ?: continue
            val hls = (KAI_SRC_REGEX.find(html)?.groupValues?.get(1)
                ?: HLS_URL_REGEX.find(html)?.value)
                ?.let { absoluteUrl(embed, decodeJsUrl(it)) } ?: continue
            val origin = originOfUrl(embed) ?: match.base
            val subUrl = queryParam(embed, "sub")?.takeIf { it.startsWith("http") }
            val subs = if (subUrl != null) {
                listOf(StreamSubtitle(subUrl, "en", "English", mapOf("User-Agent" to CHROME_UA, "Referer" to "$origin/")))
            } else emptyList()
            return@withTimeoutOrNull VortexExtractedMedia(
                url = hls,
                headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "$origin/", "Origin" to origin),
                subtitles = subs,
                streamType = "hls",
                embedUrl = descriptorUrl,
                server = null,
                displayNameOverride = displayName,
            )
        }
        null
    }

    private fun parseKaiCards(html: String): List<Pair<String, String>> {
        val starts = KAI_AITEM_REGEX.findAll(html).toList()
        return starts.mapNotNull { m ->
            val end = starts.firstOrNull { it.range.first > m.range.first }?.range?.first
                ?: (m.range.first + 4_000).coerceAtMost(html.length)
            val block = html.substring(m.range.first, end)
            val slug = KAI_WATCH_SLUG_REGEX.find(block)?.groupValues?.get(1) ?: return@mapNotNull null
            val titleTag = KAI_TITLE_TAG_REGEX.find(block)?.value.orEmpty()
            val title = htmlAttr(titleTag, "data-en").ifBlank { htmlAttr(titleTag, "title") }
                .ifBlank { slug.replace('-', ' ') }
            slug to title
        }.distinctBy { it.first }
    }

    private fun parseKaiServers(html: String): List<Pair<String, String>> {
        val groups = HTML_OPEN_TAG_REGEX.findAll(html).filter {
            val cls = htmlAttr(it.value, "class")
            cls.contains("server-items", true) && htmlAttr(it.value, "data-id").isNotBlank()
        }.toList()
        val out = mutableListOf<Pair<String, String>>()
        groups.forEachIndexed { idx, g ->
            val lang = htmlAttr(g.value, "data-id").lowercase()
            val end = groups.getOrNull(idx + 1)?.range?.first ?: html.length
            val block = html.substring(g.range.last + 1, end)
            DATA_VIDEO_REGEX.findAll(block).forEach { m ->
                out += lang to decodeHtmlEntities(m.groupValues[1])
            }
        }
        return out
    }

    // ---- AnimeAV1 (Spanish, SvelteKit `__data.json` + VOE HLS) ---------------------------

    private const val AV1_BASE = "https://animeav1.com"
    private val VOE_JUNK = listOf("@$", "^^", "~@", "%?", "*~", "!!", "#&")

    private suspend fun resolveAnimeAv1(
        anilistId: Int,
        episode: Int,
        audio: String,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS) {
        val entry = synchronized(lock) { av1EntryCache[anilistId] } ?: run {
            if (isMissed("av1:$anilistId")) return@withTimeoutOrNull null
            val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
            val malId = VortexAnimeBackend.resolveMalId(anilistId)
            val q = titles.firstOrNull() ?: return@withTimeoutOrNull null
            val searchJson = getJson("$AV1_BASE/catalogo/__data.json?search=${q.encodeQueryValue()}")?.let(::hydrateSvelteKit)
                ?: return@withTimeoutOrNull null
            val hits = searchJson.arr("results").mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val slug = o.str("slug") ?: return@mapNotNull null
                slug to o.str("title").orEmpty()
            }
            val confirmed = hits.sortedByDescending { bestTitleScore(titles, it.second) }.take(3).firstNotNullOfOrNull { (slug, title) ->
                val data = getJson("$AV1_BASE/media/$slug/__data.json")?.let(::hydrateSvelteKit) ?: return@firstNotNullOfOrNull null
                val media = data.obj("media") ?: return@firstNotNullOfOrNull null
                val mediaMal = media.int("malId")
                if (malId != null && mediaMal != null && mediaMal != malId) return@firstNotNullOfOrNull null
                if (malId == null && bestTitleScore(titles, title) < 0.60) return@firstNotNullOfOrNull null
                val eps = media.arr("episodes").mapNotNull { ((it as? JsonObject)?.dbl("number")) }
                    .filter { it > 0 && it % 1.0 == 0.0 }.map(Double::toInt).toSet()
                if (eps.isEmpty()) null else AnimeAv1Entry(slug, eps)
            }
            if (confirmed == null) {
                markMissed("av1:$anilistId")
                return@withTimeoutOrNull null
            }
            synchronized(lock) {
                if (av1EntryCache.size >= MAX_CACHE_SIZE) av1EntryCache.entries.firstOrNull()?.key?.let(av1EntryCache::remove)
                av1EntryCache[anilistId] = confirmed
            }
            confirmed
        }
        if (episode !in entry.episodes) return@withTimeoutOrNull null
        val epData = getJson("$AV1_BASE/media/${entry.slug}/$episode/__data.json")?.let(::hydrateSvelteKit)
            ?: return@withTimeoutOrNull null
        val cat = if (audio.equals("dub", ignoreCase = true)) "DUB" else "SUB"
        val embeds = epData.obj("embeds")?.arr(cat).orEmpty().mapNotNull { it as? JsonObject }
        val voeUrl = embeds.firstOrNull { it.str("server").equals("voe", true) }?.str("url")
        if (voeUrl != null) {
            var html = getText(voeUrl, mapOf("Referer" to "$AV1_BASE/"))
            if (html != null && decodeVoeSource(html) == null) {
                val redir = extractVoeRedirect(html)
                if (redir != null) html = getText(redir, mapOf("Referer" to "$AV1_BASE/"))
            }
            val src = html?.let(::decodeVoeSource)
            if (src != null) {
                return@withTimeoutOrNull VortexExtractedMedia(
                    url = src,
                    headers = mapOf("User-Agent" to CHROME_UA),
                    streamType = "hls",
                    embedUrl = descriptorUrl,
                    server = null,
                    displayNameOverride = displayName,
                )
            }
        }
        val yuUrl = embeds.firstOrNull { it.str("server").equals("yourupload", true) }?.str("url")
        if (yuUrl != null) {
            val html = getText(yuUrl, mapOf("Referer" to "$AV1_BASE/"))
            val mp4 = html?.let { OG_VIDEO_REGEX.find(it)?.groupValues?.get(1) }
                ?.takeIf { it.startsWith("http") && !it.endsWith("/novideo.mp4") }
            if (mp4 != null) {
                return@withTimeoutOrNull VortexExtractedMedia(
                    url = mp4,
                    headers = mapOf("User-Agent" to CHROME_UA, "Referer" to yuUrl),
                    streamType = "mp4",
                    embedUrl = descriptorUrl,
                    server = null,
                    displayNameOverride = displayName,
                )
            }
        }
        null
    }

    internal fun hydrateSvelteKit(root: JsonObject): JsonObject? {
        val nodes = root.arr("nodes")
        val flat = nodes.lastOrNull { (it as? JsonObject)?.str("type") == "data" }
            ?.let { (it as? JsonObject)?.get("data") as? JsonArray } ?: return null
        return hydrateNode(flat, 0, 0) as? JsonObject
    }

    private fun hydrateNode(flat: JsonArray, index: Int, depth: Int): JsonElement {
        if (index < 0 || index >= flat.size || depth > 48) return JsonNull
        return when (val value = flat[index]) {
            is JsonObject -> JsonObject(value.mapValues { (_, ref) ->
                val refIdx = (ref as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: return@mapValues JsonNull
                hydrateNode(flat, refIdx, depth + 1)
            })
            is JsonArray -> if ((value.firstOrNull() as? JsonPrimitive)?.isString == true) {
                value
            } else {
                JsonArray(value.map { ref ->
                    val refIdx = (ref as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: return@map JsonNull
                    hydrateNode(flat, refIdx, depth + 1)
                })
            }
            else -> value
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    internal fun decodeVoeSource(html: String): String? = runCatching {
        val marker = "<script type=\"application/json\">"
        val open = html.indexOf(marker)
        if (open < 0) return null
        val start = open + marker.length
        val end = html.indexOf("</script>", start)
        if (end <= start) return null
        val encoded = (json.parseToJsonElement(html.substring(start, end)) as? JsonArray)
            ?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull } ?: return null
        var text = rot13(encoded)
        VOE_JUNK.forEach { text = text.replace(it, "") }
        val step1Bytes = Base64.decode(padBase64(text))
        val shifted = buildString(step1Bytes.size) {
            for (b in step1Bytes) append(((b.toInt() and 0xFF) - 3).toChar())
        }.reversed()
        val decoded = Base64.decode(padBase64(shifted)).decodeToString()
        (json.parseToJsonElement(decoded) as? JsonObject)?.str("source")?.takeIf { it.startsWith("http") }
    }.getOrNull()

    private fun extractVoeRedirect(html: String): String? {
        var from = 0
        val marker = "window.location.href"
        while (true) {
            val idx = html.indexOf(marker, from)
            if (idx < 0) return null
            from = idx + marker.length
            var i = from
            while (i < html.length && html[i].isWhitespace()) i++
            if (i >= html.length || html[i] != '=' || html.getOrNull(i + 1) == '=') continue
            i++
            while (i < html.length && html[i].isWhitespace()) i++
            val quote = html.getOrNull(i)?.takeIf { it == '\'' || it == '"' } ?: continue
            val end = html.indexOf(quote, i + 1)
            if (end < 0) return null
            html.substring(i + 1, end).takeIf { it.startsWith("https://") }?.let { return it }
        }
    }

    // ---- AnimeDekho (Hindi, direct HLS extraction or sniffer fallback) -------------------

    private const val DEKHO_BASE = "https://animedekho.app"

    private suspend fun resolveAnimeDekho(
        anilistId: Int,
        episode: Int,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS + 1_500L) {
        val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
        val q = titles.firstOrNull() ?: return@withTimeoutOrNull null
        val searchHtml = getText("$DEKHO_BASE/?s=${q.encodeQueryValue()}", mapOf("Referer" to "$DEKHO_BASE/"))
            ?: return@withTimeoutOrNull null
        val bestUrl = DEKHO_ARTICLE_REGEX.findAll(searchHtml).mapNotNull { m ->
            val block = m.groupValues[1]
            val href = DEKHO_LINK_REGEX.find(block)?.groupValues?.get(1) ?: return@mapNotNull null
            val title = DEKHO_H2_REGEX.find(block)?.groupValues?.get(1)?.let(::stripTags) ?: return@mapNotNull null
            href to bestTitleScore(titles, title)
        }.filter { it.second >= 0.28 }.maxByOrNull { it.second }?.first ?: return@withTimeoutOrNull null

        val seriesHtml = getText(bestUrl, mapOf("Referer" to "$DEKHO_BASE/")) ?: return@withTimeoutOrNull null
        val epUrl = DEKHO_EPI_LINK_REGEX.findAll(seriesHtml).firstOrNull { m ->
            m.groupValues[2].toIntOrNull() == episode
        }?.groupValues?.get(1) ?: return@withTimeoutOrNull null
        val epHtml = getText(epUrl, mapOf("Referer" to "$DEKHO_BASE/")) ?: return@withTimeoutOrNull null
        val termId = DEKHO_TERM_REGEX.find(epHtml)?.groupValues?.get(1) ?: return@withTimeoutOrNull null

        val embeds = coroutineScope {
            (0..3).map { idx ->
                async {
                    val body = getText("$DEKHO_BASE/?trdekho=$idx&trid=$termId&trtype=2", mapOf("Referer" to epUrl))
                        ?: return@async emptyList()
                    IFRAME_SRC_REGEX.findAll(body).map { absoluteUrl(DEKHO_BASE, it.groupValues[1]) }.toList()
                }
            }.flatMap { it.await() }.distinct()
        }
        // Try extracting a direct HLS/MP4 from the embed HTML first.
        for (embed in embeds.take(4)) {
            if (embed.contains("/aaa/down/", ignoreCase = true)) continue
            val embedHtml = getText(embed, mapOf("Referer" to epUrl)) ?: continue
            val hls = HLS_URL_REGEX.find(embedHtml)?.value?.let { absoluteUrl(embed, decodeHtmlEntities(it)) }
            if (hls != null) {
                return@withTimeoutOrNull VortexExtractedMedia(
                    url = hls,
                    headers = mapOf("User-Agent" to CHROME_UA, "Referer" to embed),
                    streamType = "hls",
                    embedUrl = descriptorUrl,
                    server = null,
                    displayNameOverride = displayName,
                )
            }
        }
        // Fallback: sniff the best mirror through Vortex's existing headless sniffer (only when picked manually).
        val bestEmbed = embeds.firstOrNull { !it.contains("/aaa/down/", true) } ?: return@withTimeoutOrNull null
        VortexPlatformSniffer.sniff(bestEmbed, 5_000L)?.copy(
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    // ---- HentaiPlay (18+ anime only; gated behind Hide adult content = OFF) --------------

    private const val HENTAIPLAY_BASE = "https://hentaiplay.net"
    private const val HENTAIPLAY_MIN_SCORE = 0.70

    internal data class HentaiPlayCard(
        val url: String,
        val rawTitle: String,
        val cleanTitle: String,
        val episode: Int,
    )

    private suspend fun resolveHentaiPlay(
        anilistId: Int,
        episode: Int,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS + 2_000L) {
        if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()) {
            return@withTimeoutOrNull null
        }
        if (!VortexAnimeBackend.resolveIsAdult(anilistId)) return@withTimeoutOrNull null

        val cachedUrl = getCached(hentaiPlayEpisodesCache, anilistId, TITLE_CACHE_TTL_MS)?.get(episode)
        val epUrl = cachedUrl ?: run {
            if (isMissed("hentaiplay:$anilistId:$episode")) return@withTimeoutOrNull null
            val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
            val queries = buildHentaiPlaySearchQueries(titles, episode)
            var foundMap: Map<Int, String> = emptyMap()
            var matchedUrl: String? = null
            for (query in queries) {
                val html = getText(
                    url = "$HENTAIPLAY_BASE/?s=${query.encodeQueryValue()}",
                    headers = mapOf("Referer" to "$HENTAIPLAY_BASE/"),
                ) ?: continue
                val cards = parseHentaiPlaySearchCards(html)
                val map = collectHentaiPlayEpisodeUrls(cards, titles)
                if (map.isNotEmpty()) {
                    foundMap = foundMap + map
                    matchedUrl = foundMap[episode]
                    if (matchedUrl != null) break
                }
            }
            if (foundMap.isNotEmpty()) {
                val merged = (getCached(hentaiPlayEpisodesCache, anilistId, TITLE_CACHE_TTL_MS).orEmpty()) + foundMap
                putCached(hentaiPlayEpisodesCache, anilistId, merged)
            }
            if (matchedUrl == null) {
                markMissed("hentaiplay:$anilistId:$episode")
                return@withTimeoutOrNull null
            }
            matchedUrl
        }

        val epHtml = getText(epUrl, mapOf("Referer" to "$HENTAIPLAY_BASE/")) ?: return@withTimeoutOrNull null
        val mediaUrl = extractHentaiPlayMediaUrl(epHtml) ?: return@withTimeoutOrNull null
        val streamType = if (mediaUrl.contains(".m3u8", ignoreCase = true)) "hls" else "mp4"
        log.i { "HentaiPlay resolved anilist:$anilistId ep=$episode: $streamType" }
        VortexExtractedMedia(
            url = mediaUrl,
            headers = mapOf(
                "User-Agent" to CHROME_UA,
                "Referer" to "$HENTAIPLAY_BASE/",
            ),
            streamType = streamType,
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    internal fun buildHentaiPlaySearchQueries(titles: List<String>, episode: Int): List<String> {
        // Adult anime WordPress sites index romaji titles (often with different spacing or "wo"/"o"),
        // so try 4-word and 3-word prefixes first, then the distinctive leading token (e.g. "Jimihen").
        val queries = LinkedHashSet<String>()
        val ordered = titles.map { it.trim() }.filter { it.isNotEmpty() }.distinct().asReversed()
        for ((idx, title) in ordered.withIndex()) {
            val words = normalizeTitleText(title).split(' ').filter { it.isNotBlank() }
            if (words.isEmpty()) continue
            if (words.size >= 4) {
                queries += words.take(4).joinToString(" ")
                queries += words.take(3).joinToString(" ")
            } else {
                queries += words.joinToString(" ")
            }
            val first = words.first()
            if (idx == 0 && words.size >= 2 && first.length >= 5) {
                queries += first
            }
        }
        for (title in ordered.drop(1)) {
            val words = normalizeTitleText(title).split(' ').filter { it.isNotBlank() }
            val first = words.firstOrNull() ?: continue
            if (words.size >= 2 && first.length >= 5) {
                queries += first
            }
        }
        // Long series may push Episode N past page 1; add a targeted query as a last fallback.
        ordered.firstOrNull()?.let { first ->
            val prefix = normalizeTitleText(first).split(' ').filter { it.isNotBlank() }.take(3).joinToString(" ")
            if (prefix.isNotBlank()) queries += "$prefix Episode $episode"
        }
        return queries.take(6)
    }

    internal fun parseHentaiPlaySearchCards(html: String): List<HentaiPlayCard> {
        return HTML_ANCHOR_TAG_REGEX.findAll(html).mapNotNull { match ->
            val tag = match.value
            val cls = htmlAttr(tag, "class")
            if (!cls.contains("clip-link", ignoreCase = true)) return@mapNotNull null
            val href = htmlAttr(tag, "href").takeIf { it.startsWith("http", ignoreCase = true) }
                ?: return@mapNotNull null
            val lowerHref = href.lowercase()
            if (lowerHref.contains("/advanced-search") || lowerHref.contains("/category/") ||
                lowerHref.contains("/tag/") || lowerHref.contains("/page/") ||
                lowerHref.contains("-preview") || lowerHref.contains("-trailer")
            ) return@mapNotNull null
            val rawTitle = htmlAttr(tag, "title")
                .removePrefix("Permalink to ")
                .removePrefix("permalink to ")
                .trim()
                .ifBlank { return@mapNotNull null }
            val lowerTitle = rawTitle.lowercase()
            if (HENTAIPLAY_SKIP_REGEX.containsMatchIn(lowerTitle)) return@mapNotNull null
            val ep = HENTAIPLAY_TITLE_EP_REGEX.find(rawTitle)?.groupValues?.get(1)?.toIntOrNull()
                ?: HENTAIPLAY_SLUG_EP_REGEX.find(lowerHref)?.groupValues?.get(1)?.toIntOrNull()
                ?: return@mapNotNull null
            val cleanTitle = rawTitle
                .replace(HENTAIPLAY_CLEAN_SUFFIX_REGEX, "")
                .trim()
                .ifBlank { return@mapNotNull null }
            HentaiPlayCard(url = href, rawTitle = rawTitle, cleanTitle = cleanTitle, episode = ep)
        }.distinctBy { it.url }.toList()
    }

    internal fun collectHentaiPlayEpisodeUrls(
        cards: List<HentaiPlayCard>,
        titles: List<String>,
    ): Map<Int, String> {
        return cards
            .map { card -> card to compactTitleScore(titles, card.cleanTitle) }
            .filter { (_, score) -> score >= HENTAIPLAY_MIN_SCORE }
            .groupBy { (card, _) -> card.episode }
            .mapValues { (_, group) -> group.maxBy { it.second }.first.url }
    }

    internal fun pickBestHentaiPlayEpisodeUrl(
        cards: List<HentaiPlayCard>,
        titles: List<String>,
        episode: Int,
    ): String? = collectHentaiPlayEpisodeUrls(cards, titles)[episode]

    internal fun extractHentaiPlayMediaUrl(html: String): String? {
        val cleaned = decodeJsUrl(html)
        val candidates = HENTAIPLAY_MEDIA_URL_REGEX.findAll(cleaned)
            .map { it.value.trimEnd('"', '\'', ',', ';', ')') }
            .filterNot { url ->
                val lower = url.lowercase()
                lower.contains("preview") || lower.contains("sample") ||
                    lower.contains("thumb") || lower.contains("trailer")
            }
            .distinct()
            .toList()
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { it.contains("hentaiplanet.info", ignoreCase = true) }
            ?: candidates.firstOrNull { it.contains(".mp4", ignoreCase = true) }
            ?: candidates.first()
    }

    // ---- Backup Server 2: HentaiGasm (18+ uncensored direct MP4; gated behind Hide adult content = OFF) ----

    private const val HENTAIGASM_BASE = "https://hentaigasm.com"
    private const val HENTAIGASM_MIN_SCORE = 0.68

    private suspend fun resolveHentaiGasm(
        anilistId: Int,
        episode: Int,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS + 2_000L) {
        if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()) {
            return@withTimeoutOrNull null
        }
        if (!VortexAnimeBackend.resolveIsAdult(anilistId)) return@withTimeoutOrNull null

        val cachedUrl = getCached(hentaiGasmEpisodesCache, anilistId, TITLE_CACHE_TTL_MS)?.get(episode)
        val epUrl = cachedUrl ?: run {
            if (isMissed("hentaigasm:$anilistId:$episode")) return@withTimeoutOrNull null
            val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
            val queries = buildHentaiPlaySearchQueries(titles, episode)
            var foundMap: Map<Int, String> = emptyMap()
            var matchedUrl: String? = null
            for (query in queries) {
                val html = getText(
                    url = "$HENTAIGASM_BASE/?s=${query.encodeQueryValue()}",
                    headers = mapOf("Referer" to "$HENTAIGASM_BASE/"),
                ) ?: continue
                val cards = parseHentaiGasmSearchCards(html)
                val map = collectHentaiGasmEpisodeUrls(cards, titles)
                if (map.isNotEmpty()) {
                    foundMap = foundMap + map
                    matchedUrl = foundMap[episode]
                    if (matchedUrl != null) break
                }
            }
            if (foundMap.isNotEmpty()) {
                val merged = getCached(hentaiGasmEpisodesCache, anilistId, TITLE_CACHE_TTL_MS).orEmpty() + foundMap
                putCached(hentaiGasmEpisodesCache, anilistId, merged)
            }
            if (matchedUrl == null) {
                markMissed("hentaigasm:$anilistId:$episode")
                return@withTimeoutOrNull null
            }
            matchedUrl
        }

        val epHtml = getText(epUrl, mapOf("Referer" to "$HENTAIGASM_BASE/")) ?: return@withTimeoutOrNull null
        val mediaUrl = extractHentaiGasmMediaUrl(epHtml) ?: return@withTimeoutOrNull null
        val streamType = if (mediaUrl.contains(".m3u8", ignoreCase = true)) "hls" else "mp4"
        log.i { "Backup2 resolved anilist:$anilistId ep=$episode: $streamType" }
        VortexExtractedMedia(
            url = mediaUrl,
            headers = mapOf(
                "User-Agent" to CHROME_UA,
                "Referer" to "$HENTAIGASM_BASE/",
            ),
            streamType = streamType,
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    internal fun parseHentaiGasmSearchCards(html: String): List<HentaiPlayCard> {
        return HTML_ANCHOR_TAG_REGEX.findAll(html).mapNotNull { match ->
            val tag = match.value
            val cls = htmlAttr(tag, "class")
            if (!cls.contains("clip-link", ignoreCase = true)) return@mapNotNull null
            val href = htmlAttr(tag, "href").takeIf { it.startsWith("http", ignoreCase = true) }
                ?: return@mapNotNull null
            val lowerHref = href.lowercase()
            if (lowerHref.contains("/category/") || lowerHref.contains("/tag/") ||
                lowerHref.contains("/page/") || lowerHref.contains("/advanced-search") ||
                lowerHref.contains("sex-scenes") || lowerHref.contains("-preview") ||
                lowerHref.contains("-trailer") || HENTAIGASM_COMPILATION_REGEX.containsMatchIn(lowerHref)
            ) return@mapNotNull null
            val rawTitle = htmlAttr(tag, "title")
                .removePrefix("Permalink to ")
                .removePrefix("permalink to ")
                .trim()
                .ifBlank { return@mapNotNull null }
            val lowerTitle = rawTitle.lowercase()
            if (HENTAIPLAY_SKIP_REGEX.containsMatchIn(lowerTitle) ||
                HENTAIGASM_COMPILATION_REGEX.containsMatchIn(lowerTitle)
            ) return@mapNotNull null
            val epMatch = HENTAIPLAY_TITLE_EP_REGEX.find(rawTitle)
                ?: HENTAIGASM_TRAILING_EP_REGEX.find(rawTitle)
            val ep = epMatch?.groupValues?.get(1)?.toIntOrNull()
                ?: HENTAIPLAY_SLUG_EP_REGEX.find(lowerHref)?.groupValues?.get(1)?.toIntOrNull()
                ?: return@mapNotNull null
            val cleanTitle = rawTitle
                .replace(HENTAIGASM_CLEAN_SUFFIX_REGEX, "")
                .trim()
                .ifBlank { return@mapNotNull null }
            HentaiPlayCard(url = href, rawTitle = rawTitle, cleanTitle = cleanTitle, episode = ep)
        }.distinctBy { it.url }.toList()
    }

    internal fun collectHentaiGasmEpisodeUrls(
        cards: List<HentaiPlayCard>,
        titles: List<String>,
    ): Map<Int, String> {
        return cards
            .map { card -> card to compactTitleScore(titles, card.cleanTitle) }
            .filter { (_, score) -> score >= HENTAIGASM_MIN_SCORE }
            .groupBy { (card, _) -> card.episode }
            .mapValues { (_, group) -> group.maxBy { it.second }.first.url }
    }

    internal fun extractHentaiGasmMediaUrl(html: String): String? {
        val cleaned = decodeJsUrl(html)
        val jwFile = HENTAIGASM_FILE_REGEX.find(cleaned)?.groupValues?.get(1)?.trim()
        val raw = jwFile?.takeIf { url ->
            val lower = url.lowercase()
            !lower.contains("preview") && !lower.contains("sample") &&
                !lower.contains("thumb") && !lower.contains("trailer")
        } ?: extractHentaiPlayMediaUrl(cleaned)
        return raw?.replace(" ", "%20")
    }

    // ---- Backup Server 3: WatchHentai (18+ direct MP4; gated behind Hide adult content = OFF) ----

    private const val WATCHHENTAI_BASE = "https://watchhentai.net"
    private const val WATCHHENTAI_MIN_SCORE = 0.70

    private suspend fun resolveWatchHentai(
        anilistId: Int,
        episode: Int,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS + 2_000L) {
        if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()) {
            return@withTimeoutOrNull null
        }
        if (!VortexAnimeBackend.resolveIsAdult(anilistId)) return@withTimeoutOrNull null

        val cachedUrl = getCached(watchHentaiEpisodesCache, anilistId, TITLE_CACHE_TTL_MS)?.get(episode)
        val epUrl = cachedUrl ?: run {
            if (isMissed("watchhentai:$anilistId:$episode")) return@withTimeoutOrNull null
            val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
            val queries = buildHentaiPlaySearchQueries(titles, episode)
            var matchedSeriesUrl: String? = null
            for (query in queries) {
                val html = getText(
                    url = "$WATCHHENTAI_BASE/?s=${query.encodeQueryValue()}",
                    headers = mapOf("Referer" to "$WATCHHENTAI_BASE/"),
                ) ?: continue
                val seriesCards = parseWatchHentaiSeriesCards(html)
                val best = seriesCards
                    .map { it to compactTitleScore(titles, it.second) }
                    .filter { (_, score) -> score >= WATCHHENTAI_MIN_SCORE }
                    .maxByOrNull { it.second }
                    ?.first
                if (best != null) {
                    matchedSeriesUrl = best.first
                    break
                }
            }
            val seriesUrl = matchedSeriesUrl ?: run {
                markMissed("watchhentai:$anilistId:$episode")
                return@withTimeoutOrNull null
            }
            val seriesHtml = getText(seriesUrl, mapOf("Referer" to "$WATCHHENTAI_BASE/")) ?: run {
                markMissed("watchhentai:$anilistId:$episode")
                return@withTimeoutOrNull null
            }
            val epMap = parseWatchHentaiEpisodeUrls(seriesHtml)
            if (epMap.isNotEmpty()) putCached(watchHentaiEpisodesCache, anilistId, epMap)
            val found = epMap[episode]
            if (found == null) {
                markMissed("watchhentai:$anilistId:$episode")
                return@withTimeoutOrNull null
            }
            found
        }

        val epHtml = getText(epUrl, mapOf("Referer" to "$WATCHHENTAI_BASE/")) ?: return@withTimeoutOrNull null
        val playerUrls = extractWatchHentaiPlayerUrls(epHtml)
        var mediaUrl: String? = null
        for (playerUrl in playerUrls) {
            val playerHtml = getText(playerUrl, mapOf("Referer" to "$WATCHHENTAI_BASE/")) ?: continue
            val candidate = extractWatchHentaiMediaUrl(playerHtml)
            if (candidate != null) {
                mediaUrl = candidate
                break
            }
        }
        val finalUrl = mediaUrl ?: return@withTimeoutOrNull null
        val streamType = if (finalUrl.contains(".m3u8", ignoreCase = true)) "hls" else "mp4"
        log.i { "Backup3 resolved anilist:$anilistId ep=$episode: $streamType" }
        VortexExtractedMedia(
            url = finalUrl,
            headers = mapOf(
                "User-Agent" to CHROME_UA,
                "Referer" to "$WATCHHENTAI_BASE/",
            ),
            streamType = streamType,
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    internal fun parseWatchHentaiSeriesCards(html: String): List<Pair<String, String>> {
        return HTML_ANCHOR_TAG_REGEX.findAll(html).mapNotNull { match ->
            val tag = match.value
            val href = htmlAttr(tag, "href").takeIf {
                it.startsWith("$WATCHHENTAI_BASE/series/", ignoreCase = true)
            } ?: return@mapNotNull null
            val title = htmlAttr(tag, "title").trim().ifBlank { return@mapNotNull null }
            href to title
        }.distinctBy { it.first }.toList()
    }

    internal fun parseWatchHentaiEpisodeUrls(html: String): Map<Int, String> {
        val map = LinkedHashMap<Int, String>()
        for (match in WATCHHENTAI_EP_LINK_REGEX.findAll(html)) {
            val url = match.value.trimEnd('"', '\'', '>')
            val lower = url.lowercase()
            if (lower.contains("-preview") || lower.contains("-trailer")) continue
            val ep = WATCHHENTAI_EP_NUM_REGEX.find(lower)?.groupValues?.get(1)?.toIntOrNull()
                ?: continue
            map.putIfAbsent(ep, url)
        }
        return map
    }

    internal fun extractWatchHentaiPlayerUrls(html: String): List<String> {
        val urls = LinkedHashSet<String>()
        for (regex in listOf(WATCHHENTAI_PRIMARY_PLAYER_REGEX, WATCHHENTAI_ALT_PLAYER_REGEX, WATCHHENTAI_FALLBACK_PLAYER_REGEX)) {
            regex.findAll(html).forEach { m ->
                val url = m.groupValues.getOrNull(1)?.ifBlank { m.value } ?: m.value
                val clean = url.replace("&amp;", "&").trim()
                if (clean.startsWith("http", ignoreCase = true)) urls += clean
            }
        }
        return urls.toList()
    }

    internal fun extractWatchHentaiMediaUrl(html: String): String? {
        val cleaned = decodeJsUrl(html)
        val candidates = HENTAIPLAY_MEDIA_URL_REGEX.findAll(cleaned)
            .map { it.value.trimEnd('"', '\'', ',', ';', ')') }
            .filterNot { url ->
                val lower = url.lowercase()
                lower.contains("preview") || lower.contains("sample") ||
                    lower.contains("thumb") || lower.contains("trailer")
            }
            .distinct()
            .toList()
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { it.contains("userfiles.net", ignoreCase = true) }
            ?: candidates.firstOrNull { it.contains(".mp4", ignoreCase = true) }
            ?: candidates.first()
    }

    // ---- Backup Server 4: HStream (ported from Vortex Anime; sitemap + 5 mirrors + WebVTT) ---

    private const val HSTREAM_BASE = "https://hstream.moe"
    private const val HSTREAM_CATALOGUE_TTL_MS = 6L * 60 * 60_000L
    private const val HSTREAM_MIN_SCORE = 0.85

    private suspend fun resolveHStream(
        anilistId: Int,
        episode: Int,
        descriptorUrl: String,
        displayName: String,
    ): VortexExtractedMedia? = withTimeoutOrNull(TIMEOUT_MS + 3_000L) {
        if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()) {
            return@withTimeoutOrNull null
        }
        if (!VortexAnimeBackend.resolveIsAdult(anilistId)) return@withTimeoutOrNull null
        if (isMissed("hstream:$anilistId:$episode")) return@withTimeoutOrNull null

        val slug = resolveHStreamSlug(anilistId) ?: run {
            markMissed("hstream:$anilistId:$episode")
            return@withTimeoutOrNull null
        }
        val pageUrl = "$HSTREAM_BASE/hentai/$slug-$episode"
        val pageResp = runCatching {
            httpRequestRaw(
                method = "GET",
                url = pageUrl,
                headers = mapOf(
                    "User-Agent" to CHROME_UA,
                    "Accept" to "text/html,*/*",
                ),
                body = "",
                followRedirects = true,
                maxResponseBodyBytes = 1024 * 1024,
            )
        }.getOrNull() ?: return@withTimeoutOrNull null
        if (pageResp.status !in 200..299) {
            markMissed("hstream:$anilistId:$episode")
            return@withTimeoutOrNull null
        }

        val episodeId = parseHStreamEpisodeId(pageResp.body) ?: return@withTimeoutOrNull null
        val csrf = parseHStreamCsrfToken(pageResp.body) ?: return@withTimeoutOrNull null
        val cookieHeader = parseHStreamCookieHeader(pageResp.headers["set-cookie"].orEmpty())
        if (cookieHeader.isBlank()) return@withTimeoutOrNull null

        val apiResp = runCatching {
            httpRequestRaw(
                method = "POST",
                url = "$HSTREAM_BASE/player/api",
                headers = mapOf(
                    "User-Agent" to CHROME_UA,
                    "Accept" to "application/json",
                    "Content-Type" to "application/json",
                    "Cookie" to cookieHeader,
                    "X-CSRF-TOKEN" to csrf,
                    "X-Requested-With" to "XMLHttpRequest",
                    "Referer" to pageUrl,
                    "Origin" to HSTREAM_BASE,
                ),
                body = """{"episode_id":"$episodeId"}""",
                followRedirects = true,
                maxResponseBodyBytes = 256 * 1024,
            )
        }.getOrNull() ?: return@withTimeoutOrNull null
        if (apiResp.status !in 200..299) return@withTimeoutOrNull null

        val player = parseHStreamPlayer(apiResp.body) ?: return@withTimeoutOrNull null
        val mirror = pickReachableHStreamMirror(player.mirrors, player.streamPath)
            ?: return@withTimeoutOrNull null
        val mediaUrl = "$mirror/${player.streamPath}/x264.720p.mp4"
        val subtitles = listOf(
            StreamSubtitle(
                url = "$mirror/${player.streamPath}/eng.vtt",
                language = "en",
                name = "English",
            ),
        )
        log.i { "Backup4 resolved anilist:$anilistId ep=$episode mirror=${mirror.substringAfter("://")}" }
        VortexExtractedMedia(
            url = mediaUrl,
            headers = mapOf(
                "User-Agent" to CHROME_UA,
                "Referer" to "$HSTREAM_BASE/",
            ),
            subtitles = subtitles,
            streamType = "mp4",
            embedUrl = descriptorUrl,
            server = null,
            displayNameOverride = displayName,
        )
    }

    private suspend fun resolveHStreamSlug(anilistId: Int): String? {
        getCached(hstreamSlugCache, anilistId, TITLE_CACHE_TTL_MS)?.let { return it }
        val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
        if (titles.isEmpty()) return null
        val catalogue = getCached(hstreamCatalogueCache, "all", HSTREAM_CATALOGUE_TTL_MS) ?: run {
            val resp = runCatching {
                httpRequestRaw(
                    method = "GET",
                    url = "$HSTREAM_BASE/sitemap.xml",
                    headers = mapOf("User-Agent" to CHROME_UA, "Accept" to "application/xml,text/html,*/*"),
                    body = "",
                    followRedirects = true,
                    maxResponseBodyBytes = 2 * 1024 * 1024,
                )
            }.getOrNull() ?: return null
            if (resp.status !in 200..299) return null
            val parsed = parseHStreamCatalogue(resp.body)
            if (parsed.isNotEmpty()) putCached(hstreamCatalogueCache, "all", parsed)
            parsed
        }
        if (catalogue.isEmpty()) return null
        val best = catalogue.keys
            .mapNotNull { slug ->
                val score = scoreHStreamSeries(titles, slug)
                if (score >= HSTREAM_MIN_SCORE) slug to score else null
            }
            .maxByOrNull { it.second }
            ?.first
        if (best != null) putCached(hstreamSlugCache, anilistId, best)
        return best
    }

    /** Races mirror candidates with a 1-byte Range probe so blocked/slow CDNs are skipped immediately. */
    private suspend fun pickReachableHStreamMirror(mirrors: List<String>, streamPath: String): String? {
        val candidates = mirrors.take(5)
        if (candidates.isEmpty()) return null
        return withTimeoutOrNull(2_800L) {
            raceInPriorityOrder(candidates, staggerMs = 0L, leadHeadStartMs = 0L) { mirror ->
                val probeUrl = "$mirror/$streamPath/x264.720p.mp4"
                val resp = httpRequestRaw(
                    method = "GET",
                    url = probeUrl,
                    headers = mapOf("Range" to "bytes=0-1"),
                    body = "",
                    followRedirects = true,
                    maxResponseBodyBytes = 64,
                )
                if (resp.status in 200..299) mirror else null
            }
        }
    }

    internal data class HStreamPlayerInfo(
        val streamPath: String,
        val mirrors: List<String>,
    )

    internal fun parseHStreamCatalogue(xml: String): Map<String, List<Int>> {
        val entries = HSTREAM_SITEMAP_ENTRY_REGEX.findAll(xml)
            .map { it.groupValues[1] }
            .toHashSet()
        val episodes = HashMap<String, MutableSet<Int>>()
        for (entry in entries) {
            val numbered = HSTREAM_TRAILING_NUM_REGEX.matchEntire(entry) ?: continue
            val series = numbered.groupValues[1]
            if (series !in entries) continue
            val number = numbered.groupValues[2].toIntOrNull() ?: continue
            episodes.getOrPut(series) { HashSet() }.add(number)
        }
        return episodes.mapValues { (_, nums) -> nums.sorted() }
    }

    internal fun scoreHStreamSeries(candidates: List<String>, slug: String): Double {
        val siteTitles = hStreamSlugVariants(slug)
        val slugNums = hStreamStandaloneNumbers(slug.replace('-', ' ').replace(HSTREAM_SEASON_SUFFIX_REGEX, " $1"))
        return candidates.maxOfOrNull { query ->
            val queryVariants = hStreamQueryVariants(query)
            val qNums = hStreamStandaloneNumbers(query)
            if (qNums != slugNums) return@maxOfOrNull 0.0
            siteTitles.maxOfOrNull { site ->
                queryVariants.maxOfOrNull { q -> compactTitleScore(listOf(q), site) } ?: 0.0
            } ?: 0.0
        } ?: 0.0
    }

    private fun hStreamSlugVariants(slug: String): List<String> {
        val plain = slug.replace('-', ' ').trim()
        val variants = LinkedHashSet<String>()
        variants += plain
        variants += plain.replace(HSTREAM_PARTICLE_O_REGEX, "wo")
        variants += plain.replace(HSTREAM_SEASON_SUFFIX_REGEX, " $1")
        variants += plain.replace(HSTREAM_THE_ANIMATION_REGEX, "").trim()
        return variants.filter { it.isNotBlank() }.toList()
    }

    private fun hStreamQueryVariants(query: String): List<String> {
        val variants = LinkedHashSet<String>()
        variants += query
        if (query.contains(':')) {
            variants += query.substringBefore(':').trim()
        }
        variants += query.replace(HSTREAM_THE_ANIMATION_REGEX, "").trim()
        return variants.filter { it.isNotBlank() }.toList()
    }

    private fun hStreamStandaloneNumbers(text: String): List<String> =
        normalizeTitleText(text).split(' ').filter { it.isNotEmpty() && it.all(Char::isDigit) }.sorted()

    internal fun parseHStreamEpisodeId(html: String): String? =
        HSTREAM_EPISODE_ID_REGEX.find(html)?.groupValues?.get(1)

    internal fun parseHStreamCsrfToken(html: String): String? =
        (HSTREAM_DATA_CSRF_REGEX.find(html) ?: HSTREAM_META_CSRF_REGEX.find(html))
            ?.groupValues?.get(1)?.takeIf(String::isNotBlank)

    internal fun parseHStreamCookieHeader(rawSetCookie: String): String {
        if (rawSetCookie.isBlank()) return ""
        val ignored = setOf("expires", "max-age", "path", "domain", "samesite", "secure", "httponly")
        return HSTREAM_COOKIE_PAIR_REGEX.findAll(rawSetCookie)
            .mapNotNull { match ->
                val name = match.groupValues[1].trim()
                val value = match.groupValues[2].trim()
                if (name.lowercase() in ignored || name.isBlank() || value.isBlank()) null else "$name=$value"
            }
            .distinctBy { it.substringBefore('=') }
            .joinToString("; ")
    }

    internal fun parseHStreamPlayer(body: String): HStreamPlayerInfo? {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val path = root.str("stream_url")?.trim('/')?.takeIf(String::isNotBlank) ?: return null
        val mirrors = (root["stream_domains"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trimEnd('/') }
            .filter { it.startsWith("https://") }
        if (mirrors.isEmpty()) return null
        return HStreamPlayerInfo(streamPath = path, mirrors = mirrors)
    }

    internal fun compactTitleScore(queries: List<String>, candidate: String): Double {
        val base = bestTitleScore(queries, candidate)
        val cCompact = normalizeTitleText(candidate).replace(" ", "")
        if (cCompact.isBlank()) return base
        val compactScore = queries.maxOfOrNull { q ->
            val qCompact = normalizeTitleText(q).replace(" ", "")
            when {
                qCompact.isBlank() -> 0.0
                qCompact == cCompact -> 1.0
                qCompact.length >= 8 && cCompact.length >= 8 &&
                    (qCompact.contains(cCompact) || cCompact.contains(qCompact)) -> {
                    val ratio = minOf(qCompact.length, cCompact.length).toDouble() /
                        maxOf(qCompact.length, cCompact.length).toDouble()
                    if (ratio >= 0.72) 0.90 else ratio * 0.75
                }
                else -> trigramDice(qCompact, cCompact)
            }
        } ?: 0.0
        return maxOf(base, compactScore)
    }

    private fun trigramDice(a: String, b: String): Double {
        if (a.length < 3 || b.length < 3) return 0.0
        val aGrams = (0..a.length - 3).mapTo(HashSet()) { a.substring(it, it + 3) }
        val bGrams = (0..b.length - 3).mapTo(HashSet()) { b.substring(it, it + 3) }
        val overlap = aGrams.intersect(bGrams).size
        return (2.0 * overlap) / (aGrams.size + bGrams.size).coerceAtLeast(1)
    }

    // ---- Shared Utilities ----------------------------------------------------------------

    private suspend fun resolveSlug(
        provider: String,
        anilistId: Int,
        search: suspend (String) -> List<Pair<String, String>>,
    ): String? {
        val cacheKey = "$provider:$anilistId"
        getCached(slugCache, cacheKey, TITLE_CACHE_TTL_MS)?.let { return it }
        if (isMissed(cacheKey)) return null
        val titles = VortexAnimeBackend.resolveTitleCandidates(anilistId)
        for (title in titles.take(2)) {
            val candidates = search(title)
            val best = candidates.maxByOrNull { bestTitleScore(titles, it.second) }
            if (best != null && bestTitleScore(titles, best.second) >= MIN_TITLE_SCORE) {
                putCached(slugCache, cacheKey, best.first)
                return best.first
            }
        }
        markMissed(cacheKey)
        return null
    }

    private fun <T> getCached(map: LinkedHashMap<*, CachedValue<T>>, key: Any, ttlMs: Long): T? = synchronized(lock) {
        val entry = map[key] ?: return@synchronized null
        if (entry.storedAt.elapsedNow().inWholeMilliseconds > ttlMs) {
            @Suppress("UNCHECKED_CAST")
            (map as MutableMap<Any, *>).remove(key)
            return@synchronized null
        }
        entry.value
    }

    private fun <K, V> putCached(map: LinkedHashMap<K, CachedValue<V>>, key: K, value: V) {
        synchronized(lock) {
            if (map.size >= MAX_CACHE_SIZE) map.entries.firstOrNull()?.key?.let(map::remove)
            map[key] = CachedValue(value, clock.markNow())
        }
    }

    private fun isMissed(key: String): Boolean = synchronized(lock) {
        val mark = missCache[key] ?: return@synchronized false
        if (mark.elapsedNow().inWholeMilliseconds > MISS_TTL_MS) {
            missCache.remove(key)
            return@synchronized false
        }
        true
    }

    private fun markMissed(key: String) {
        synchronized(lock) {
            if (missCache.size >= MAX_CACHE_SIZE * 2) missCache.entries.firstOrNull()?.key?.let(missCache::remove)
            missCache[key] = clock.markNow()
        }
    }

    private suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JsonObject? {
        val text = getText(url, headers) ?: return null
        return runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
    }

    private suspend fun getText(url: String, headers: Map<String, String> = emptyMap()): String? {
        val merged = LinkedHashMap<String, String>().apply {
            put("User-Agent", CHROME_UA)
            putAll(headers)
        }
        val resp = runCatching {
            withTimeoutOrNull(TIMEOUT_MS) {
                httpRequestRaw("GET", url, merged, "", followRedirects = true, maxResponseBodyBytes = 1024 * 1024)
            }
        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return null
        if (resp.status !in 200..299 || resp.body.isBlank()) return null
        return resp.body
    }

    internal fun bestTitleScore(queries: List<String>, candidate: String): Double {
        val cNorm = normalizeTitleText(candidate)
        if (cNorm.isBlank()) return 0.0
        val cWords = cNorm.split(' ').filter(String::isNotBlank).toSet()
        return queries.maxOfOrNull { q ->
            val qNorm = normalizeTitleText(q)
            when {
                qNorm.isBlank() -> 0.0
                qNorm == cNorm -> 1.0
                qNorm.contains(cNorm) || cNorm.contains(qNorm) ->
                    0.78 - (abs(qNorm.length - cNorm.length).toDouble() / maxOf(qNorm.length, cNorm.length).coerceAtLeast(1)) * 0.25
                else -> {
                    val qWords = qNorm.split(' ').filter(String::isNotBlank).toSet()
                    if (qWords.isEmpty() || cWords.isEmpty()) 0.0
                    else qWords.intersect(cWords).size.toDouble() / maxOf(qWords.size, cWords.size)
                }
            }
        } ?: 0.0
    }

    private fun normalizeTitleText(value: String): String = buildString {
        var lastSpace = true
        value.lowercase().forEach { ch ->
            if (ch.isLetterOrDigit()) {
                append(ch)
                lastSpace = false
            } else if (!lastSpace) {
                append(' ')
                lastSpace = true
            }
        }
    }.trim()

    private fun normalizeLanguageLabel(label: String): String {
        val lower = label.substringBefore(' ').substringBefore('(').lowercase()
        return when {
            lower.startsWith("eng") -> "en"; lower.startsWith("spa") -> "es"; lower.startsWith("por") -> "pt"
            lower.startsWith("fre") || lower.startsWith("fra") -> "fr"; lower.startsWith("ger") || lower.startsWith("deu") -> "de"
            lower.startsWith("ita") -> "it"; lower.startsWith("rus") -> "ru"; lower.startsWith("ara") -> "ar"
            lower.startsWith("ind") -> "id"; lower.startsWith("hin") -> "hi"; lower.startsWith("jpn") || lower.startsWith("jap") -> "ja"
            lower.startsWith("kor") -> "ko"; lower.startsWith("tur") -> "tr"; lower.startsWith("vie") -> "vi"; else -> "und"
        }
    }

    private fun rot13(value: String): String = buildString(value.length) {
        value.forEach { c ->
            append(
                when (c) {
                    in 'a'..'z' -> 'a' + (c - 'a' + 13) % 26
                    in 'A'..'Z' -> 'A' + (c - 'A' + 13) % 26
                    else -> c
                },
            )
        }
    }

    private fun padBase64(value: String): String = value + "=".repeat((4 - value.length % 4) % 4)

    private fun htmlAttr(tag: String, name: String): String {
        val regex = Regex("""\b$name\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        return decodeHtmlEntities(regex.find(tag)?.groupValues?.get(1).orEmpty()).trim()
    }

    private fun stripTags(html: String): String = decodeHtmlEntities(TAG_REGEX.replace(html, "")).trim()

    private fun decodeHtmlEntities(input: String): String =
        input.replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'")
            .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")

    private fun decodeJsUrl(value: String): String =
        decodeHtmlEntities(value).replace("\\u0026", "&", ignoreCase = true).replace("\\/", "/")

    private fun queryParam(url: String, key: String): String? =
        url.substringAfter('?', "").split('&')
            .firstOrNull { it.substringBefore('=') == key }
            ?.substringAfter('=', "")
            ?.takeIf(String::isNotBlank)
            ?.percentDecode()

    private fun originOfUrl(url: String): String? {
        val schemeEnd = url.indexOf("://").takeIf { it > 0 } ?: return null
        val pathStart = url.indexOf('/', schemeEnd + 3).takeIf { it > 0 } ?: url.length
        return url.substring(0, pathStart)
    }

    private fun absoluteUrl(base: String, target: String): String = when {
        target.startsWith("http://") || target.startsWith("https://") -> target
        target.startsWith("//") -> "https:$target"
        target.startsWith("/") -> "${originOfUrl(base) ?: base.trimEnd('/')}$target"
        else -> "${base.trimEnd('/')}/$target"
    }

    private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.dbl(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.bool(name: String): Boolean? = (this[name] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
    private fun JsonObject.arr(name: String): List<JsonElement> = (this[name] as? JsonArray).orEmpty()

    private val TAG_REGEX = Regex("<[^>]+>")
    private val HTML_OPEN_TAG_REGEX = Regex("""<[a-z0-9]+\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val HLS_URL_REGEX = Regex("""https?://[^\s"'<>\\]+\.m3u8[^\s"'<>\\]*""", RegexOption.IGNORE_CASE)
    private val MP4_FILE_REGEX = Regex("""file:\s*["']([^"']+\.mp4[^"']*)["']""", RegexOption.IGNORE_CASE)
    private val IFRAME_SRC_REGEX = Regex("""<iframe\b[^>]*\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val DATA_VIDEO_REGEX = Regex("""data-video\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TRACK_TAG_REGEX = Regex("""<track\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val STRONG_REGEX = Regex("""<strong[^>]*>([\s\S]*?)</strong>""", RegexOption.IGNORE_CASE)
    private val OG_VIDEO_REGEX = Regex("""property=["']og:video["'][^>]*content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private val KAA_SUB_REGEX = Regex(""""language":\[0,"([^"]*)"\],"name":\[0,"([^"]*)"\],"src":\[0,"([^"]+\.vtt)"\]""", RegexOption.IGNORE_CASE)
    private val ZOKO_PAYLOAD_REGEX = Regex("""window\.__P\s*=\s*"([A-Za-z0-9+/=]+)"""")
    private val ONSEN_TOKEN_REGEX = Regex("""<meta[^>]*\bname=["']ao-search-token["'][^>]*\bcontent=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ONSEN_TOKEN_REV_REGEX = Regex("""<meta[^>]*\bcontent=["']([^"']+)["'][^>]*\bname=["']ao-search-token["']""", RegexOption.IGNORE_CASE)
    private val ANIZONE_LINK_REGEX = Regex("""href=["'](?:https://anizone\.to)?/anime/([a-z0-9-]+)(?:[/?#][^"']*)?["']""", RegexOption.IGNORE_CASE)
    private val ANIZONE_TITLE_REGEX = Regex("""getTitle\(this\.anmTitles,\s*'((?:\\'|[^'])*)'\)""", RegexOption.IGNORE_CASE)
    private val ANIZONE_MEDIA_REGEX = Regex("""<media-player[^>]+src=["']([^"']+\.m3u8[^"']*)["']""", RegexOption.IGNORE_CASE)
    private val ANIMEGG_SEARCH_REGEX = Regex("""<a\b([^>]*class=["'][^"']*\bmse\b[^"']*["'][^>]*)>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
    private val ANIMEGG_SERIES_REGEX = Regex("""^/series/([^/?#]+)""")
    private val ANIMEGG_LI_REGEX = Regex("""<li\b[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE)
    private val ANIMEGG_NUM_REGEX = Regex("""<strong>\s*(\d+)\s*</strong>""", RegexOption.IGNORE_CASE)
    private val ANIMEGG_A_REGEX = Regex("""<a\b[^>]*anm_det_pop[^>]*>""", RegexOption.IGNORE_CASE)
    private val ANIMEGG_TAB_REGEX = Regex("""<a\b[^>]*data-toggle=["']tab["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val ANINEKO_CARD_REGEX = Regex("""<a\b[^>]*href=["']/watch/([a-z0-9-]+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
    private val ANINEKO_PANEL_REGEX = Regex("""<div\b[^>]*class=["'][^"']*nv-server-grid[^"']*["'][^>]*data-id=["']([^"']+)["'][^>]*>([\s\S]*?)(?=<div\b[^>]*class=["'][^"']*nv-server-grid|$)""", RegexOption.IGNORE_CASE)
    private val KAI_AITEM_REGEX = Regex("""<div\b[^>]*class=["'][^"']*\baitem\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val KAI_WATCH_SLUG_REGEX = Regex("""/watch/([a-z0-9][a-z0-9-]*)""", RegexOption.IGNORE_CASE)
    private val KAI_TITLE_TAG_REGEX = Regex("""<a\b[^>]*class=["'][^"']*\btitle\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val KAI_MAL_REGEX = Regex("""myanimelist\.net/anime/(\d+)""", RegexOption.IGNORE_CASE)
    private val KAI_IFRAME_HOST_REGEX = Regex("""anikai\.(?:to|cc)/iframe/""", RegexOption.IGNORE_CASE)
    private val KAI_SRC_REGEX = Regex("""(?:const\s+src\s*=|["']?file["']?\s*:)\s*["']([^"']+\.m3u8[^"']*)["']""", RegexOption.IGNORE_CASE)
    private val DEKHO_ARTICLE_REGEX = Regex("""<article\b[^>]*>([\s\S]*?)</article>""", RegexOption.IGNORE_CASE)
    private val DEKHO_LINK_REGEX = Regex("""<a\b[^>]*lnk-blk[^>]*href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val DEKHO_H2_REGEX = Regex("""<h2\b[^>]*>([\s\S]*?)</h2>""", RegexOption.IGNORE_CASE)
    private val DEKHO_EPI_LINK_REGEX = Regex("""href=["']([^"']*/epi/[^"']*-(\d+)(?:/|["']))""", RegexOption.IGNORE_CASE)
    private val DEKHO_TERM_REGEX = Regex("""(?:term|postid)-(\d+)""", RegexOption.IGNORE_CASE)
    private val HTML_ANCHOR_TAG_REGEX = Regex("""<a\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val HENTAIPLAY_SKIP_REGEX = Regex("""\b(?:preview|trailer|pv|teaser)\b""", RegexOption.IGNORE_CASE)
    private val HENTAIPLAY_TITLE_EP_REGEX = Regex("""\bepisode[\s\-]+(\d+)(?:\s*/\s*\d+)?\b""", RegexOption.IGNORE_CASE)
    private val HENTAIPLAY_SLUG_EP_REGEX = Regex("""-episode-(\d+)(?:-|/|$)""", RegexOption.IGNORE_CASE)
    private val HENTAIPLAY_CLEAN_SUFFIX_REGEX = Regex("""\bepisode\b.*$""", RegexOption.IGNORE_CASE)
    private val HENTAIPLAY_MEDIA_URL_REGEX = Regex("""https?://[^\s"'<>\\]+\.(?:mp4|m3u8)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
    private val HENTAIGASM_COMPILATION_REGEX = Regex("""(?:season[\s\-]+\d+|sex[\s\-]+scenes|\bcompilation\b|\braw\b)""", RegexOption.IGNORE_CASE)
    private val HENTAIGASM_TRAILING_EP_REGEX = Regex("""(?:^|\s)(\d{1,3})\s*(?:subbed|dubbed|sub|dub|english|uncensored|censored|hd|\s)*$""", RegexOption.IGNORE_CASE)
    private val HENTAIGASM_CLEAN_SUFFIX_REGEX = Regex("""\b(?:uncensored|censored|subbed|dubbed|english|episode)\b.*$|\s+\d{1,3}\s*$""", RegexOption.IGNORE_CASE)
    private val HENTAIGASM_FILE_REGEX = Regex("""file\s*:\s*["'](https?://[^"']+\.(?:mp4|m3u8)(?:\?[^"']*)?)["']""", RegexOption.IGNORE_CASE)
    private val WATCHHENTAI_EP_LINK_REGEX = Regex("""https://watchhentai\.net/videos/[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val WATCHHENTAI_EP_NUM_REGEX = Regex("""-episode-(\d+)(?:-|/|$)""", RegexOption.IGNORE_CASE)
    private val WATCHHENTAI_PRIMARY_PLAYER_REGEX = Regex("""data-primary-player-url=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val WATCHHENTAI_ALT_PLAYER_REGEX = Regex("""data-alternate-player-url=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val WATCHHENTAI_FALLBACK_PLAYER_REGEX = Regex("""https://watchhentai\.net/player/\d+/\d+/[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val HSTREAM_SITEMAP_ENTRY_REGEX = Regex("""<loc>https://hstream\.moe/hentai/([a-z0-9-]+)/?</loc>""")
    private val HSTREAM_TRAILING_NUM_REGEX = Regex("""(.+)-(\d+)""")
    private val HSTREAM_EPISODE_ID_REGEX = Regex("""<input[^>]*\bid=["']e_id["'][^>]*\bvalue=["'](\d+)["']""", RegexOption.IGNORE_CASE)
    private val HSTREAM_DATA_CSRF_REGEX = Regex("""data-csrf=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val HSTREAM_META_CSRF_REGEX = Regex("""<meta\s+name=["']csrf-token["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val HSTREAM_COOKIE_PAIR_REGEX = Regex("""(?:^|,)\s*([A-Za-z0-9_.-]+)=([^;,\s]+)""")
    private val HSTREAM_PARTICLE_O_REGEX = Regex("""(?<= )o(?= )""")
    private val HSTREAM_SEASON_SUFFIX_REGEX = Regex("""\s+s(\d+)$""")
    private val HSTREAM_THE_ANIMATION_REGEX = Regex("""(?i)[\s:]+the animation\s*$""")
}
