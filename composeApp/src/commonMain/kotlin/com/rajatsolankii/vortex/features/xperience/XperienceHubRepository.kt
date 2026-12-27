package com.rajatsolankii.vortex.features.xperience

import com.rajatsolankii.vortex.features.details.WatchOrderGuide
import com.rajatsolankii.vortex.features.details.WatchOrderRepository
import com.rajatsolankii.vortex.features.details.WatchOrderSortMode
import com.rajatsolankii.vortex.features.home.HomeContentMode
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.settings.ContentFilterSettings
import com.rajatsolankii.vortex.features.tmdb.DirectTmdbApi
import com.rajatsolankii.vortex.features.tmdb.TmdbSettingsRepository
import com.rajatsolankii.vortex.features.vortex.CinemetaApi
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import com.rajatsolankii.vortex.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

enum class XperienceHubKind {
    FRANCHISE,
    CATEGORY,
}

data class XperienceHubCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val kind: XperienceHubKind,
    val accentHex: Long,
    val badgeText: String? = null,
    val posterUrls: List<String> = emptyList(),
    val backdropUrl: String? = null,
    val gifUrl: String? = null,
    val hasEmbeddedTitle: Boolean = false,
    val logoUrl: String? = null,
    val logoOnLightSurface: Boolean = false,
)

data class XperienceHubRow(
    val title: String,
    val items: List<MetaPreview>,
    val showRankNumbers: Boolean = false,
)

data class XperienceHubDetail(
    val id: String,
    val title: String,
    val subtitle: String,
    val backdropUrl: String?,
    val accentHex: Long,
    val rows: List<XperienceHubRow>,
    val watchOrderGuide: WatchOrderGuide? = null,
    val isProviderHub: Boolean = false,
    val isLiveTmdb: Boolean = false,
    val usesAniListOnly: Boolean = false,
)

/**
 * Curated Xperience hubs and multi-row hub detail feeds powered strictly by direct public APIs
 * (TMDB public API with the user's personal key, Cinemeta v3, AniList, and curated
 * [WatchOrderRepository] universes — no Vortex API proxy).
 */
object XperienceHubRepository {
    private val cacheLock = kotlinx.atomicfu.locks.SynchronizedObject()
    private val detailCache = LinkedHashMap<String, XperienceHubDetail>()
    private val dynamicProviders = LinkedHashMap<Int, com.rajatsolankii.vortex.features.tmdb.TmdbWatchProvider>()
    private val streamingProviderCardsCache = LinkedHashMap<String, List<XperienceHubCard>>()
    private val aniListPlatformClock = TimeSource.Monotonic
    private var aniListPlatformCache: AniListPlatformSnapshot? = null
    private const val MAX_DETAIL_CACHE = 24
    private const val ANILIST_PLATFORM_CACHE_TTL_MS = 15 * 60_000L

    init {
        ContentFilterSettings.registerChangeListener {
            kotlinx.atomicfu.locks.synchronized(cacheLock) {
                detailCache.clear()
                aniListPlatformCache = null
            }
        }
        TmdbSettingsRepository.registerKeyChangeListener {
            kotlinx.atomicfu.locks.synchronized(cacheLock) {
                detailCache.clear()
                dynamicProviders.clear()
                streamingProviderCardsCache.clear()
            }
        }
    }

    private val FRANCHISE_ACCENTS = mapOf(
        "marvel-cinematic-universe" to 0xFFC62828L,
        "dc-universe" to 0xFF1565C0L,
        "star-wars" to 0xFFF9A825L,
        "wizarding-world" to 0xFF4527A0L,
        "middle-earth" to 0xFF2E7D32L,
        "x-men-universe" to 0xFFE65100L,
        "spider-man-legacy" to 0xFFB71C1CL,
        "spider-verse" to 0xFFD81B60L,
        "the-dark-knight-trilogy" to 0xFF37474FL,
        "john-wick-universe" to 0xFF283593L,
        "the-conjuring-universe" to 0xFF4A148CL,
        "fast-furious" to 0xFFEF6C00L,
        "mission-impossible" to 0xFF00695CL,
        "jurassic-world-saga" to 0xFF33691EL,
        "the-matrix" to 0xFF1B5E20L,
        "pirates-of-the-caribbean" to 0xFF4E342EL,
        "monsterverse" to 0xFF0277BDL,
        "dune" to 0xFFBF360CL,
        "toy-story" to 0xFF1976D2L,
    )

    private data class ProviderSeed(
        val slug: String,
        val title: String,
        val subtitle: String,
        val accentHex: Long,
        val logoUrl: String,
        val gifUrl: String,
        val series: List<Pair<String, String>>,
        val movies: List<Pair<String, String>>,
    )

    private data class AnimeProviderSeed(
        val slug: String,
        val title: String,
        val accentHex: Long,
        val logoUrl: String,
        val gifUrl: String,
        val aniListSites: List<String>,
        val logoOnLightSurface: Boolean = false,
    )

    internal data class AniListPlatformEntry(
        val preview: MetaPreview,
        val sitesLower: Set<String>,
        val isMovie: Boolean,
        val score: Int,
    )

    private data class AniListPlatformSnapshot(
        val hideAdult: Boolean,
        val entries: List<AniListPlatformEntry>,
        val storedAt: TimeMark,
    )

    // Verified 200 image/gif official brand intro clips (disk-cached once by Coil).
    private val FRANCHISE_GIFS = mapOf(
        "marvel-cinematic-universe" to "https://media.tenor.com/173j3PxEIp8AAAAC/marvel-intro.gif",
        "dc-universe" to "https://media.tenor.com/64H8NyEAgv4AAAAM/dc-intro.gif",
        "star-wars" to "https://media.tenor.com/_mGIy-sMIDcAAAAC/star-wars-logo.gif",
    )

    private val STREAMING_PROVIDERS = listOf(
        ProviderSeed(
            slug = "netflix",
            title = "Netflix",
            subtitle = "Originals & global hits",
            accentHex = 0xFFE50914L,
            logoUrl = "https://image.tmdb.org/t/p/w500/pbpMk2JmcoNnQwx5JGpXngfoWtp.jpg",
            gifUrl = "https://64.media.tumblr.com/9f93a9fc2e02fb466eb02a7d2247cb6e/a5b604d3737fc559-49/s500x750/403804744183922f6091d48139021fc3da22f786.gifv",
            series = listOf(
                "tt4574334" to "Stranger Things",
                "tt10919420" to "Squid Game",
                "tt13443470" to "Wednesday",
                "tt2442560" to "Peaky Blinders",
                "tt2085059" to "Black Mirror",
                "tt5753856" to "Dark",
                "tt11126994" to "Arcane",
                "tt6468322" to "Money Heist",
                "tt10048342" to "The Queen's Gambit",
            ),
            movies = listOf(
                "tt8936646" to "Extraction",
                "tt12263384" to "Extraction II",
                "tt1016150" to "All Quiet on the Western Front",
                "tt11286314" to "Don't Look Up",
                "tt11564570" to "Glass Onion",
            ),
        ),
        ProviderSeed(
            slug = "appletv",
            title = "Apple TV+",
            subtitle = "Prestige originals",
            accentHex = 0xFF37474FL,
            logoUrl = "https://image.tmdb.org/t/p/w500/peURlLlr8jggOwK53fJ5wdQl05y.jpg",
            gifUrl = "https://64.media.tumblr.com/d717319220a7d26bdaa88e72f6f76889/d9a7a808f588d8f4-63/s500x750/959b0ca57f53153b2ca9adaf414859e45e3734e6.gifv",
            series = listOf(
                "tt11280740" to "Severance",
                "tt10986410" to "Ted Lasso",
                "tt14688458" to "Silo",
                "tt15677150" to "Shrinking",
                "tt5875444" to "Slow Horses",
                "tt7203552" to "The Morning Show",
            ),
            movies = listOf(
                "tt10366460" to "CODA",
                "tt13287846" to "Napoleon",
                "tt5537002" to "Killers of the Flower Moon",
            ),
        ),
        ProviderSeed(
            slug = "prime",
            title = "Prime Video",
            subtitle = "Amazon Originals & hits",
            accentHex = 0xFF00A8E1L,
            logoUrl = "https://image.tmdb.org/t/p/w500/dQeAar5H991VYporEjUspolDarG.jpg",
            gifUrl = "https://64.media.tumblr.com/5c5ed8bf948c5b3ca63a11544b94c720/55dbe5d6db4b66a5-bf/s500x750/d6686beaab57aa152f1b92a4562f757a1c522a2f.gifv",
            series = listOf(
                "tt1190634" to "The Boys",
                "tt12637874" to "Fallout",
                "tt6741278" to "Invincible",
                "tt7631058" to "The Lord of the Rings: The Rings of Power",
                "tt5057054" to "Jack Ryan",
                "tt13159924" to "Gen V",
                "tt9288030" to "Reacher",
            ),
            movies = listOf(
                "tt9777666" to "The Tomorrow War",
                "tt16419074" to "Air",
                "tt3359350" to "Road House",
            ),
        ),
        ProviderSeed(
            slug = "paramount",
            title = "Paramount+",
            subtitle = "Blockbusters & drama",
            accentHex = 0xFF5E35B1L,
            logoUrl = "https://image.tmdb.org/t/p/w500/h5DcR0J2EESLitnhR8xLG1QymTE.jpg",
            gifUrl = "https://media.tenor.com/tbOTm5E6TeAAAAAC/paramount-logo-logos.gif",
            series = listOf(
                "tt4236770" to "Yellowstone",
                "tt13991232" to "1883",
                "tt11712058" to "Mayor of Kingstown",
                "tt16358384" to "Tulsa King",
                "tt2934286" to "Halo",
            ),
            movies = listOf(
                "tt1745960" to "Top Gun: Maverick",
                "tt9603212" to "Mission: Impossible - Dead Reckoning Part One",
                "tt12412888" to "Sonic the Hedgehog 2",
                "tt2906216" to "Dungeons & Dragons: Honor Among Thieves",
            ),
        ),
        ProviderSeed(
            slug = "disney",
            title = "Disney+",
            subtitle = "Pixar, Marvel & Star Wars",
            accentHex = 0xFF1565C0L,
            logoUrl = "https://image.tmdb.org/t/p/w500/97yvRBw1GzX7fXprcF80er19ot.jpg",
            gifUrl = "https://64.media.tumblr.com/ca6dc6d4e8a260c0c5f40c47c7334e57/eb71329b4dc482d5-50/s500x750/e9e82c5bca839be289f3d87863141ebf6d7fca28.gifv",
            series = listOf(
                "tt8111088" to "The Mandalorian",
                "tt9140554" to "Loki",
                "tt9253284" to "Andor",
                "tt13622776" to "Ahsoka",
                "tt10168312" to "What If...?",
                "tt10234724" to "Moon Knight",
                "tt9140560" to "WandaVision",
            ),
            movies = listOf(
                "tt2948372" to "Soul",
                "tt2953050" to "Encanto",
                "tt12801262" to "Luca",
                "tt15789038" to "Elemental",
                "tt8097030" to "Turning Red",
                "tt6263850" to "Deadpool & Wolverine",
            ),
        ),
        ProviderSeed(
            slug = "max",
            title = "Max",
            subtitle = "HBO Originals & cinema",
            accentHex = 0xFF1A237EL,
            logoUrl = "https://image.tmdb.org/t/p/w500/fksCUZ9QDWZMUwL2LgMtLckROUN.jpg",
            gifUrl = "https://64.media.tumblr.com/cca7a86d443a0bc88536a2ad6ce72aec/b495f88d5c1df470-a2/s640x960/4cb9b614191d17d02c946b4ca59548cd333c06fd.gifv",
            series = listOf(
                "tt3581920" to "The Last of Us",
                "tt11198330" to "House of the Dragon",
                "tt0944947" to "Game of Thrones",
                "tt7660850" to "Succession",
                "tt0306414" to "The Wire",
                "tt7366338" to "Chernobyl",
                "tt13406094" to "The White Lotus",
            ),
            movies = listOf(
                "tt1160419" to "Dune",
                "tt15239678" to "Dune: Part Two",
                "tt1877830" to "The Batman",
                "tt6334354" to "The Suicide Squad",
            ),
        ),
        ProviderSeed(
            slug = "hulu",
            title = "Hulu",
            subtitle = "FX & original series",
            accentHex = 0xFF1CE783L,
            logoUrl = "https://image.tmdb.org/t/p/w500/bxBlRPEPpMVDc4jMhSrTf2339DW.jpg",
            gifUrl = "https://64.media.tumblr.com/3a7015de27b570e421a0182a66d0a69b/0ec3a7379449b39d-2d/s1280x1920/962f0dcfa0a2458bd6bf923ff47776f2404bf43a.gifv",
            series = listOf(
                "tt14452776" to "The Bear",
                "tt2788316" to "Shōgun",
                "tt12851524" to "Only Murders in the Building",
                "tt5834204" to "The Handmaid's Tale",
                "tt2802850" to "Fargo",
            ),
            movies = listOf(
                "tt11866324" to "Prey",
                "tt9484998" to "Palm Springs",
            ),
        ),
    )

    private val DYNAMIC_PROVIDER_ACCENTS = listOf(
        0xFF1565C0L, 0xFF6A1B9AL, 0xFF00838FL, 0xFFD81B60L,
        0xFFEF6C00L, 0xFF2E7D32L, 0xFF4527A0L, 0xFFC62828L,
    )

    // Verified official animated brand GIF89a clips keyed by DirectTmdbApi.normalizedBrandKey.
    private val OFFICIAL_EXTRA_PROVIDER_GIFS = mapOf(
        "crunchyroll" to "https://media.tenor.com/3XjCupTSdvYAAAAC/crunchyroll-original-crunchyroll.gif",
        "peacock" to "https://media.tenor.com/kNzlQPfXizoAAAAC/nbc-nbc-peacock.gif",
        "mgm" to "https://media.tenor.com/NqLqEyMgCFkAAAAC/mgm-metro-goldwyn-mayer.gif",
        "starz" to "https://media.tenor.com/0XU75M_a7SEAAAAC/american-gods-starz-original.gif",
        "pluto" to "https://media.tenor.com/In0fJj6D9x4AAAAC/plutotv-2023.gif",
        "roku" to "https://media.tenor.com/hGSwzOUQvH0AAAAC/roku-loading.gif",
        "adultswim" to "https://media.tenor.com/AoNDe5KuSkMAAAAC/adult-swim.gif",
        "cartoon" to "https://media.tenor.com/42YW-vGxc3wAAAAC/cartoon-network-letters.gif",
        "hotstar" to "https://media.tenor.com/HuV_4YrH7QoAAAAC/jiohotstar-logo.gif",
    )

    private val ANIME_PROVIDERS = listOf(
        AnimeProviderSeed(
            slug = "crunchyroll",
            title = "Crunchyroll",
            accentHex = 0xFFF47521L,
            logoUrl = "https://image.tmdb.org/t/p/w500/mXeC4TrcgdU6ltE9bCBCEORwSQR.jpg",
            gifUrl = "https://media.tenor.com/3XjCupTSdvYAAAAC/crunchyroll-original-crunchyroll.gif",
            aniListSites = listOf("Crunchyroll"),
        ),
        AnimeProviderSeed(
            slug = "netflix",
            title = "Netflix",
            accentHex = 0xFFE50914L,
            logoUrl = "https://image.tmdb.org/t/p/w500/pbpMk2JmcoNnQwx5JGpXngfoWtp.jpg",
            gifUrl = "https://64.media.tumblr.com/9f93a9fc2e02fb466eb02a7d2247cb6e/a5b604d3737fc559-49/s500x750/403804744183922f6091d48139021fc3da22f786.gifv",
            aniListSites = listOf("Netflix"),
        ),
        AnimeProviderSeed(
            slug = "hulu",
            title = "Hulu",
            accentHex = 0xFF1CE783L,
            logoUrl = "https://image.tmdb.org/t/p/w500/bxBlRPEPpMVDc4jMhSrTf2339DW.jpg",
            gifUrl = "https://64.media.tumblr.com/3a7015de27b570e421a0182a66d0a69b/0ec3a7379449b39d-2d/s1280x1920/962f0dcfa0a2458bd6bf923ff47776f2404bf43a.gifv",
            aniListSites = listOf("Hulu"),
        ),
        AnimeProviderSeed(
            slug = "disney",
            title = "Disney+",
            accentHex = 0xFF1565C0L,
            logoUrl = "https://image.tmdb.org/t/p/w500/97yvRBw1GzX7fXprcF80er19ot.jpg",
            gifUrl = "https://64.media.tumblr.com/ca6dc6d4e8a260c0c5f40c47c7334e57/eb71329b4dc482d5-50/s500x750/e9e82c5bca839be289f3d87863141ebf6d7fca28.gifv",
            aniListSites = listOf("Disney Plus", "Disney+"),
        ),
        AnimeProviderSeed(
            slug = "prime",
            title = "Prime Video",
            accentHex = 0xFF00A8E1L,
            logoUrl = "https://image.tmdb.org/t/p/w500/dQeAar5H991VYporEjUspolDarG.jpg",
            gifUrl = "https://64.media.tumblr.com/5c5ed8bf948c5b3ca63a11544b94c720/55dbe5d6db4b66a5-bf/s500x750/d6686beaab57aa152f1b92a4562f757a1c522a2f.gifv",
            aniListSites = listOf("Amazon Prime Video", "Prime Video"),
        ),
        AnimeProviderSeed(
            slug = "max",
            title = "Max",
            accentHex = 0xFF1A237EL,
            logoUrl = "https://image.tmdb.org/t/p/w500/fksCUZ9QDWZMUwL2LgMtLckROUN.jpg",
            gifUrl = "https://64.media.tumblr.com/cca7a86d443a0bc88536a2ad6ce72aec/b495f88d5c1df470-a2/s640x960/4cb9b614191d17d02c946b4ca59548cd333c06fd.gifv",
            aniListSites = listOf("Max", "HBO Max"),
        ),
        AnimeProviderSeed(
            slug = "adultswim",
            title = "Adult Swim",
            accentHex = 0xFF263238L,
            logoUrl = "https://image.tmdb.org/t/p/w500/2ezVEkNx1tvBLONzDcViyfovWBH.png",
            gifUrl = "https://media.tenor.com/AoNDe5KuSkMAAAAC/adult-swim.gif",
            aniListSites = listOf("Adult Swim"),
            logoOnLightSurface = true,
        ),
    )

    fun animeStreamingProviderHubCards(): List<XperienceHubCard> =
        ANIME_PROVIDERS.map { p ->
            XperienceHubCard(
                id = "provider:anime:${p.slug}",
                title = p.title,
                subtitle = "Anime streaming",
                kind = XperienceHubKind.CATEGORY,
                accentHex = p.accentHex,
                badgeText = "ANIME",
                gifUrl = p.gifUrl,
                hasEmbeddedTitle = true,
                logoUrl = p.logoUrl,
                logoOnLightSurface = p.logoOnLightSurface,
            )
        }

    fun streamingProviderHubCards(): List<XperienceHubCard> =
        STREAMING_PROVIDERS.map { p ->
            XperienceHubCard(
                id = "provider:${p.slug}",
                title = p.title,
                subtitle = p.subtitle,
                kind = XperienceHubKind.CATEGORY,
                accentHex = p.accentHex,
                badgeText = "STREAMING",
                gifUrl = p.gifUrl,
                hasEmbeddedTitle = true,
                logoUrl = p.logoUrl,
            )
        }

    /**
     * Returns the flagship 7 animated provider cards plus additional standalone TMDB watch
     * providers that have verified official brand animations (zero duplicates or channel spam).
     */
    suspend fun loadStreamingProviderHubCards(watchRegion: String = "US"): List<XperienceHubCard> {
        val flagship = streamingProviderHubCards()
        if (!DirectTmdbApi.hasPersonalKey()) return flagship
        val cacheKey = "${watchRegion.uppercase()}:${DirectTmdbApi.personalApiKey().hashCode()}"
        kotlinx.atomicfu.locks.synchronized(cacheLock) {
            streamingProviderCardsCache[cacheKey]
        }?.let { return it }
        val tmdbProviders = DirectTmdbApi.watchProviders(watchRegion = watchRegion, limit = 60)
        if (tmdbProviders.isEmpty()) return flagship
        val flagshipIds = DirectTmdbApi.STREAMING_PROVIDER_IDS.values.toSet()
        val flagshipBrands = DirectTmdbApi.STREAMING_PROVIDER_IDS.keys.toSet()
        val seenBrands = flagshipBrands.toMutableSet()
        val extraCards = tmdbProviders.mapNotNull { provider ->
            val brand = DirectTmdbApi.normalizedBrandKey(provider.name)
            if (provider.providerId in flagshipIds || !seenBrands.add(brand)) return@mapNotNull null
            val officialGif = OFFICIAL_EXTRA_PROVIDER_GIFS[brand] ?: return@mapNotNull null
            kotlinx.atomicfu.locks.synchronized(cacheLock) {
                dynamicProviders[provider.providerId] = provider
            }
            val accent = DYNAMIC_PROVIDER_ACCENTS[(provider.providerId and 0x7FFFFFFF) % DYNAMIC_PROVIDER_ACCENTS.size]
            XperienceHubCard(
                id = "provider:tmdb:${provider.providerId}",
                title = provider.name,
                subtitle = "Live from TMDB",
                kind = XperienceHubKind.CATEGORY,
                accentHex = accent,
                badgeText = "STREAMING",
                gifUrl = officialGif,
                hasEmbeddedTitle = true,
                logoUrl = provider.logoUrl,
            )
        }
        val combined = flagship + extraCards
        kotlinx.atomicfu.locks.synchronized(cacheLock) {
            streamingProviderCardsCache[cacheKey] = combined
        }
        return combined
    }

    fun franchiseHubCards(): List<XperienceHubCard> =
        WatchOrderRepository.universeHubSummaries().map { summary ->
            val gif = FRANCHISE_GIFS[summary.slug]
            XperienceHubCard(
                id = "universe:${summary.slug}",
                title = summary.title,
                subtitle = "${summary.count} movies · ${summary.kindLabel}",
                kind = XperienceHubKind.FRANCHISE,
                accentHex = FRANCHISE_ACCENTS[summary.slug] ?: 0xFF283593L,
                badgeText = summary.badgeText,
                posterUrls = summary.posterUrls,
                backdropUrl = summary.backdropUrl,
                gifUrl = gif,
                hasEmbeddedTitle = gif != null,
            )
        }

    // Verified multi-frame GIF89a landscape clips (disk-cached once by Coil).
    fun categoryHubCards(mode: HomeContentMode): List<XperienceHubCard> = when (mode) {
        HomeContentMode.Anime -> listOf(
            XperienceHubCard(
                id = "cat:anime_movies",
                title = "Anime Movies",
                subtitle = "Films & theatrical specials",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFFAD1457L,
                badgeText = "ANIME",
                backdropUrl = "https://images.metahub.space/background/medium/tt5311514/img",
                gifUrl = "https://media.tenor.com/1gvrhAzRk6kAAAAC/your-name-sad.gif",
                hasEmbeddedTitle = false,
            ),
            XperienceHubCard(
                id = "cat:anime_series",
                title = "Anime Series",
                subtitle = "Popular & trending TV",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFF6A1B9AL,
                badgeText = "SERIES",
                backdropUrl = "https://images.metahub.space/background/medium/tt2560140/img",
                gifUrl = "https://media.tenor.com/AxmhIGj4IcMAAAAC/demon-slayer-kimetsu-no-yaiba.gif",
                hasEmbeddedTitle = false,
            ),
            XperienceHubCard(
                id = "cat:upcoming",
                title = "Upcoming",
                subtitle = "Coming soon movies & series",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFF00838FL,
                badgeText = "UPCOMING",
                backdropUrl = "https://images.metahub.space/background/medium/tt21357150/img",
                gifUrl = "https://media.tenor.com/NqLqEyMgCFkAAAAC/mgm-metro-goldwyn-mayer.gif",
                hasEmbeddedTitle = false,
            ),
            XperienceHubCard(
                id = "cat:anime_top",
                title = "Top Rated",
                subtitle = "Highest scored on AniList",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFFEF6C00L,
                badgeText = "TOP",
                backdropUrl = "https://images.metahub.space/background/medium/tt0245429/img",
                gifUrl = "https://media.tenor.com/1VFXazHjqCIAAAAC/ducks-spirited-away.gif",
                hasEmbeddedTitle = false,
            ),
        )
        HomeContentMode.Movies, HomeContentMode.Series -> listOf(
            XperienceHubCard(
                id = "cat:animation",
                title = "Animation",
                subtitle = "Movies, series & anime",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFF8E24AAL,
                badgeText = "HUB",
                backdropUrl = "https://images.metahub.space/background/medium/tt9362722/img",
                gifUrl = "https://media.tenor.com/Z6n6lo3Z1OcAAAAC/spiderman-swinging.gif",
                hasEmbeddedTitle = false,
            ),
            XperienceHubCard(
                id = "cat:anime",
                title = "Anime",
                subtitle = "Movies, series & trending",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFFD81B60L,
                badgeText = "ANILIST",
                backdropUrl = "https://images.metahub.space/background/medium/tt2560140/img",
                gifUrl = "https://media.tenor.com/SbgrmA2MBeIAAAAC/mikasa-ackerman-mikasa-ackermann.gif",
                hasEmbeddedTitle = false,
            ),
            XperienceHubCard(
                id = "cat:upcoming",
                title = "Upcoming",
                subtitle = "Coming soon releases",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFF00897BL,
                badgeText = "SOON",
                backdropUrl = "https://images.metahub.space/background/medium/tt21357150/img",
                gifUrl = "https://media.tenor.com/NqLqEyMgCFkAAAAC/mgm-metro-goldwyn-mayer.gif",
                hasEmbeddedTitle = false,
            ),
            XperienceHubCard(
                id = "cat:now_playing",
                title = "Now Playing",
                subtitle = "This year's newest hits",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFFE53935L,
                badgeText = "NEW",
                backdropUrl = "https://images.metahub.space/background/medium/tt31378509/img",
                gifUrl = "https://media.tenor.com/wNnZ9NWTWQMAAAAC/count-down-movie-countdown.gif",
                hasEmbeddedTitle = false,
            ),
            XperienceHubCard(
                id = "cat:scifi",
                title = "Sci-Fi & Fantasy",
                subtitle = "Worlds beyond imagination",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFF1E88E5L,
                badgeText = "DISCOVER",
                backdropUrl = "https://images.metahub.space/background/medium/tt15239678/img",
                gifUrl = "https://media.tenor.com/GR52ktZo-fgAAAAC/black-hole-space.gif",
                hasEmbeddedTitle = false,
            ),
            XperienceHubCard(
                id = "cat:action",
                title = "Action & Thriller",
                subtitle = "High-energy blockbusters",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFFFB8C00L,
                badgeText = "POPULAR",
                backdropUrl = "https://images.metahub.space/background/medium/tt10366206/img",
                gifUrl = "https://media.tenor.com/L8cW2WaZLcoAAAAC/its-go-time-john-wick.gif",
                hasEmbeddedTitle = false,
            ),
            XperienceHubCard(
                id = "cat:horror",
                title = "Horror & Mystery",
                subtitle = "Chills & twists",
                kind = XperienceHubKind.CATEGORY,
                accentHex = 0xFF4527A0L,
                badgeText = "DARK",
                backdropUrl = "https://images.metahub.space/background/medium/tt1457767/img",
                gifUrl = "https://media.tenor.com/7hymsLTQl_cAAAAC/scary-conjuring.gif",
                hasEmbeddedTitle = false,
            ),
        )
        HomeContentMode.Manga -> emptyList()
    }

    suspend fun loadHubDetail(hubId: String): XperienceHubDetail? {
        val tmdbTag = if (DirectTmdbApi.hasPersonalKey()) {
            "t${DirectTmdbApi.personalApiKey().hashCode()}"
        } else {
            "c"
        }
        val cacheKey = "$hubId|$tmdbTag|${ContentFilterSettings.isHidingAdultContent()}"
        kotlinx.atomicfu.locks.synchronized(cacheLock) { detailCache[cacheKey] }?.let { return it }
        val detail = when {
            hubId.startsWith("provider:") -> buildStreamingProviderHub(hubId.removePrefix("provider:"))
            hubId.startsWith("universe:") -> buildUniverseHubDetail(hubId.removePrefix("universe:"))
            hubId == "cat:animation" -> buildAnimationHub()
            hubId == "cat:anime" || hubId == "cat:anime_movies" || hubId == "cat:anime_series" || hubId == "cat:anime_top" ->
                buildAnimeHub(hubId)
            hubId == "cat:upcoming" -> buildUpcomingHub()
            hubId == "cat:now_playing" -> buildNowPlayingHub()
            hubId == "cat:scifi" -> buildGenreHub(hubId, "Sci-Fi & Fantasy", "Sci-Fi", "Fantasy", 0xFF1E88E5L, "tt15239678")
            hubId == "cat:action" -> buildGenreHub(hubId, "Action & Thriller", "Action", "Thriller", 0xFFFB8C00L, "tt10366206")
            hubId == "cat:horror" -> buildGenreHub(hubId, "Horror & Mystery", "Horror", "Mystery", 0xFF4527A0L, "tt1457767")
            else -> null
        } ?: return null
        kotlinx.atomicfu.locks.synchronized(cacheLock) {
            if (detailCache.size >= MAX_DETAIL_CACHE) {
                detailCache.entries.firstOrNull()?.key?.let(detailCache::remove)
            }
            detailCache[cacheKey] = detail
        }
        return detail
    }

    private suspend fun buildStreamingProviderHub(slug: String): XperienceHubDetail? = coroutineScope {
        if (slug.startsWith("anime:")) {
            val animeSlug = slug.removePrefix("anime:")
            val entry = ANIME_PROVIDERS.firstOrNull { it.slug == animeSlug } ?: return@coroutineScope null
            val platformEntries = fetchAniListPlatformIndex()
            val seriesItems = filterAniListPlatformItems(platformEntries, entry.aniListSites, isMovie = false)
            val movieItems = filterAniListPlatformItems(platformEntries, entry.aniListSites, isMovie = true)
            val topRatedItems = filterAniListPlatformTopRated(platformEntries, entry.aniListSites)
            return@coroutineScope XperienceHubDetail(
                id = "provider:$slug",
                title = "${entry.title} Anime",
                subtitle = "Powered by AniList",
                backdropUrl = seriesItems.firstOrNull()?.banner ?: movieItems.firstOrNull()?.banner,
                accentHex = entry.accentHex,
                rows = listOf(
                    XperienceHubRow("${entry.title} Anime Series", seriesItems),
                    XperienceHubRow("${entry.title} Anime Movies", movieItems),
                    XperienceHubRow("Top Rated on ${entry.title}", topRatedItems),
                ).filter { it.items.isNotEmpty() },
                isProviderHub = true,
                isLiveTmdb = false,
                usesAniListOnly = true,
            )
        }
        if (slug.startsWith("tmdb:")) {
            val providerId = slug.removePrefix("tmdb:").toIntOrNull() ?: return@coroutineScope null
            val meta = kotlinx.atomicfu.locks.synchronized(cacheLock) { dynamicProviders[providerId] }
            val title = meta?.name ?: "Provider #$providerId"
            val accent = DYNAMIC_PROVIDER_ACCENTS[(providerId and 0x7FFFFFFF) % DYNAMIC_PROVIDER_ACCENTS.size]
            if (!DirectTmdbApi.hasPersonalKey()) {
                return@coroutineScope XperienceHubDetail(
                    id = "provider:$slug",
                    title = title,
                    subtitle = "TMDB API key required",
                    backdropUrl = null,
                    accentHex = accent,
                    rows = emptyList(),
                    isProviderHub = true,
                    isLiveTmdb = false,
                )
            }
            val seriesDeferred = async { DirectTmdbApi.discoverByProvider(providerId, "series") }
            val moviesDeferred = async { DirectTmdbApi.discoverByProvider(providerId, "movie") }
            val seriesItems = seriesDeferred.await().distinctBy { it.id.lowercase() }
            val movieItems = moviesDeferred.await().distinctBy { it.id.lowercase() }
            val heroBanner = seriesItems.firstOrNull()?.banner ?: movieItems.firstOrNull()?.banner
            return@coroutineScope XperienceHubDetail(
                id = "provider:$slug",
                title = title,
                subtitle = "Live from TMDB",
                backdropUrl = heroBanner,
                accentHex = accent,
                rows = listOf(
                    XperienceHubRow("$title Series", seriesItems),
                    XperienceHubRow("$title Movies", movieItems),
                ).filter { it.items.isNotEmpty() },
                isProviderHub = true,
                isLiveTmdb = true,
            )
        }
        val provider = STREAMING_PROVIDERS.firstOrNull { it.slug == slug } ?: return@coroutineScope null
        val tmdbProviderId = DirectTmdbApi.STREAMING_PROVIDER_IDS[slug]
        if (DirectTmdbApi.hasPersonalKey() && tmdbProviderId != null) {
            val seriesDeferred = async { DirectTmdbApi.discoverByProvider(tmdbProviderId, "series") }
            val moviesDeferred = async { DirectTmdbApi.discoverByProvider(tmdbProviderId, "movie") }
            val seriesItems = seriesDeferred.await().distinctBy { it.id.lowercase() }
            val movieItems = moviesDeferred.await().distinctBy { it.id.lowercase() }
            val heroBanner = seriesItems.firstOrNull()?.banner ?: movieItems.firstOrNull()?.banner
            return@coroutineScope XperienceHubDetail(
                id = "provider:$slug",
                title = provider.title,
                subtitle = "${provider.subtitle} · Live from TMDB",
                backdropUrl = heroBanner,
                accentHex = provider.accentHex,
                rows = listOf(
                    XperienceHubRow("${provider.title} Series", seriesItems),
                    XperienceHubRow("${provider.title} Movies", movieItems),
                ).filter { it.items.isNotEmpty() },
                isProviderHub = true,
                isLiveTmdb = true,
            )
        }
        // Fallback: hydrate every curated title live from https://v3-cinemeta.strem.io/meta/{type}/{id}.json
        val seriesDeferred = provider.series.map { (id, fallbackTitle) ->
            async { hydrateFromCinemeta("series", id, fallbackTitle) }
        }
        val moviesDeferred = provider.movies.map { (id, fallbackTitle) ->
            async { hydrateFromCinemeta("movie", id, fallbackTitle) }
        }
        val seriesItems = seriesDeferred.awaitAll().distinctBy { it.id.lowercase() }
        val movieItems = moviesDeferred.awaitAll().distinctBy { it.id.lowercase() }
        val heroBanner = seriesItems.firstOrNull()?.banner ?: movieItems.firstOrNull()?.banner
        XperienceHubDetail(
            id = "provider:$slug",
            title = provider.title,
            subtitle = "${provider.subtitle} · Cinemeta v3",
            backdropUrl = heroBanner,
            accentHex = provider.accentHex,
            rows = listOf(
                XperienceHubRow("${provider.title} Series", seriesItems),
                XperienceHubRow("${provider.title} Movies", movieItems),
            ).filter { it.items.isNotEmpty() },
            isProviderHub = true,
            isLiveTmdb = false,
        )
    }

    private suspend fun hydrateFromCinemeta(type: String, imdbId: String, fallbackTitle: String): MetaPreview {
        val live = runCatching { CinemetaApi.meta(type, imdbId) }.getOrNull()
        return if (live != null) {
            CinemetaApi.toMetaPreview(live, type)
        } else {
            null
        } ?: MetaPreview(
            id = imdbId,
            type = type,
            name = fallbackTitle,
            poster = "https://images.metahub.space/poster/medium/$imdbId/img",
            banner = "https://images.metahub.space/background/medium/$imdbId/img",
            logo = "https://images.metahub.space/logo/medium/$imdbId/img",
        )
    }

    private fun buildUniverseHubDetail(slug: String): XperienceHubDetail? {
        val guide = WatchOrderRepository.universeGuideBySlug(slug) ?: return null
        val releaseItems = guide.ordered(WatchOrderSortMode.RELEASE).map { item ->
            item.toMetaPreview().copy(
                banner = "https://images.metahub.space/background/medium/${item.id}/img",
                logo = "https://images.metahub.space/logo/medium/${item.id}/img",
            )
        }
        val timelineItems = guide.ordered(WatchOrderSortMode.TIMELINE).map { item ->
            item.toMetaPreview().copy(
                banner = "https://images.metahub.space/background/medium/${item.id}/img",
                logo = "https://images.metahub.space/logo/medium/${item.id}/img",
            )
        }
        val rows = buildList {
            add(XperienceHubRow(title = "Release Order", items = releaseItems, showRankNumbers = true))
            if (guide.supportsTimelineToggle) {
                add(XperienceHubRow(title = "Timeline Order", items = timelineItems, showRankNumbers = true))
            }
        }
        val firstId = releaseItems.firstOrNull()?.id
        return XperienceHubDetail(
            id = "universe:$slug",
            title = guide.title,
            subtitle = guide.subtitle ?: "${releaseItems.size} movies · Linked Universe",
            backdropUrl = firstId?.let { "https://images.metahub.space/background/medium/$it/img" },
            accentHex = FRANCHISE_ACCENTS[slug] ?: 0xFF283593L,
            rows = rows,
            watchOrderGuide = guide,
        )
    }

    private suspend fun buildAnimationHub(): XperienceHubDetail = coroutineScope {
        val useTmdb = DirectTmdbApi.hasPersonalKey()
        val moviesDef = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.discoverByGenre("Animation", "movie") }) {
                cinemetaRow("movie", "top", "Animation")
            }
        }
        val seriesDef = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.discoverByGenre("Animation", "series") }) {
                cinemetaRow("series", "top", "Animation")
            }
        }
        val topMoviesDef = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.discoverByGenre("Animation", "movie", sortBy = "vote_average.desc", minVoteCount = 300) }) {
                cinemetaRow("movie", "imdbRating", "Animation")
            }
        }
        val animeDef = async { fetchAniListHub("TRENDING_DESC", format = "MOVIE", status = null) }
        val familyDef = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.discoverByGenre("Family", "movie") }) {
                cinemetaRow("movie", "top", "Family")
            }
        }
        val (movies, mTmdb) = moviesDef.await()
        val (series, sTmdb) = seriesDef.await()
        val (topMovies, tmTmdb) = topMoviesDef.await()
        val (family, fTmdb) = familyDef.await()
        val liveTmdb = mTmdb || sTmdb || tmTmdb || fTmdb
        val rows = listOf(
            XperienceHubRow("Animated Movies", movies),
            XperienceHubRow("Animated Series", series),
            XperienceHubRow("Best Animated Features", topMovies),
            XperienceHubRow("Trending Anime Films", animeDef.await()),
            XperienceHubRow("Family Favorites", family),
        ).filter { it.items.isNotEmpty() }
        XperienceHubDetail(
            id = "cat:animation",
            title = "Animation",
            subtitle = if (liveTmdb) "Live from TMDB · Movies, series & anime" else "Movies, series & animated classics",
            backdropUrl = "https://images.metahub.space/background/medium/tt9362722/img",
            accentHex = 0xFF8E24AAL,
            rows = rows,
            isLiveTmdb = liveTmdb,
        )
    }

    private suspend fun buildAnimeHub(hubId: String): XperienceHubDetail = coroutineScope {
        val moviesDef = async { fetchAniListHub("POPULARITY_DESC", format = "MOVIE", status = null) }
        val seriesDef = async { fetchAniListHub("POPULARITY_DESC", format = "TV", status = null) }
        val trendingMoviesDef = async { fetchAniListHub("TRENDING_DESC", format = "MOVIE", status = null) }
        val topSeriesDef = async { fetchAniListHub("SCORE_DESC", format = "TV", status = null) }
        val rows = when (hubId) {
            "cat:anime_movies" -> listOf(
                XperienceHubRow("Trending Anime Movies", trendingMoviesDef.await()),
                XperienceHubRow("Popular Anime Movies", moviesDef.await()),
            )
            "cat:anime_series" -> listOf(
                XperienceHubRow("Popular Anime Series", seriesDef.await()),
                XperienceHubRow("Top Rated Series", topSeriesDef.await()),
            )
            "cat:anime_top" -> listOf(
                XperienceHubRow("Highest Rated Series", topSeriesDef.await()),
                XperienceHubRow("Popular Movies", moviesDef.await()),
            )
            else -> listOf(
                XperienceHubRow("Anime (Movies)", moviesDef.await()),
                XperienceHubRow("Anime (Series)", seriesDef.await()),
                XperienceHubRow("Trending Anime (Movies)", trendingMoviesDef.await()),
                XperienceHubRow("Top Rated Anime", topSeriesDef.await()),
            )
        }.filter { it.items.isNotEmpty() }
        val title = when (hubId) {
            "cat:anime_movies" -> "Anime Movies"
            "cat:anime_series" -> "Anime Series"
            "cat:anime_top" -> "Top Rated Anime"
            else -> "Anime"
        }
        XperienceHubDetail(
            id = hubId,
            title = title,
            subtitle = "Powered by AniList",
            backdropUrl = "https://images.metahub.space/background/medium/tt2560140/img",
            accentHex = 0xFFD81B60L,
            rows = rows,
        )
    }

    private suspend fun buildUpcomingHub(): XperienceHubDetail = coroutineScope {
        val currentYear = CurrentDateProvider.todayIsoDate().take(4).ifBlank { "2026" }
        val useTmdb = DirectTmdbApi.hasPersonalKey()
        val upcomingAnimeMovies = async { fetchAniListHub("POPULARITY_DESC", format = "MOVIE", status = "NOT_YET_RELEASED") }
        val upcomingAnimeSeries = async { fetchAniListHub("POPULARITY_DESC", format = "TV", status = "NOT_YET_RELEASED") }
        val newMoviesDef = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.upcomingMovies() }) {
                cinemetaRow("movie", "year", currentYear)
            }
        }
        val newSeriesDef = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.onTheAirSeries() }) {
                cinemetaRow("series", "year", currentYear)
            }
        }
        val todayIso = CurrentDateProvider.todayIsoDate().take(10)
        val (loadedMovies, moviesFromTmdb) = newMoviesDef.await()
        val (loadedSeries, seriesFromTmdb) = newSeriesDef.await()
        val liveTmdb = moviesFromTmdb || seriesFromTmdb
        val futureMovies = loadedMovies.filter { (it.rawReleaseDate ?: "") > todayIso }
        val rows = listOf(
            XperienceHubRow("Upcoming Movies", futureMovies.ifEmpty { loadedMovies }),
            XperienceHubRow("Upcoming Anime (Movies)", upcomingAnimeMovies.await()),
            XperienceHubRow("Upcoming Anime (Series)", upcomingAnimeSeries.await()),
            XperienceHubRow(if (seriesFromTmdb) "On The Air Series" else "New Series ($currentYear)", loadedSeries),
        ).filter { it.items.isNotEmpty() }
        XperienceHubDetail(
            id = "cat:upcoming",
            title = "Upcoming",
            subtitle = if (liveTmdb) "Live from TMDB & AniList" else "Coming soon across movies, series & anime",
            backdropUrl = "https://images.metahub.space/background/medium/tt21357150/img",
            accentHex = 0xFF00897BL,
            rows = rows,
            isLiveTmdb = liveTmdb,
        )
    }

    private suspend fun buildNowPlayingHub(): XperienceHubDetail = coroutineScope {
        val currentYear = CurrentDateProvider.todayIsoDate().take(4).ifBlank { "2026" }
        val useTmdb = DirectTmdbApi.hasPersonalKey()
        val yearMoviesDef = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.nowPlayingMovies() }) {
                cinemetaRow("movie", "year", currentYear)
            }
        }
        val topMoviesDef = async { cinemetaRow("movie", "top", null) }
        val topSeriesDef = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.onTheAirSeries() }) {
                cinemetaRow("series", "top", null)
            }
        }
        val (yearMovies, moviesFromTmdb) = yearMoviesDef.await()
        val (topSeries, seriesFromTmdb) = topSeriesDef.await()
        val liveTmdb = moviesFromTmdb || seriesFromTmdb
        val rows = listOf(
            XperienceHubRow(if (moviesFromTmdb) "Now Playing in Theaters" else "New Releases ($currentYear)", yearMovies),
            XperienceHubRow("Popular Movies", topMoviesDef.await()),
            XperienceHubRow(if (seriesFromTmdb) "On The Air Series" else "Popular Series", topSeries),
        ).filter { it.items.isNotEmpty() }
        XperienceHubDetail(
            id = "cat:now_playing",
            title = "Now Playing",
            subtitle = if (liveTmdb) "Live from TMDB · Trending & newly released" else "Trending & newly released titles",
            backdropUrl = "https://images.metahub.space/background/medium/tt31378509/img",
            accentHex = 0xFFE53935L,
            rows = rows,
            isLiveTmdb = liveTmdb,
        )
    }

    private suspend fun buildGenreHub(
        hubId: String,
        title: String,
        primaryGenre: String,
        secondaryGenre: String,
        accentHex: Long,
        backdropImdbId: String,
    ): XperienceHubDetail = coroutineScope {
        val useTmdb = DirectTmdbApi.hasPersonalKey()
        val r1Def = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.discoverByGenre(primaryGenre, "movie") }) {
                cinemetaRow("movie", "top", primaryGenre)
            }
        }
        val r2Def = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.discoverByGenre(primaryGenre, "series") }) {
                cinemetaRow("series", "top", primaryGenre)
            }
        }
        val r3Def = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.discoverByGenre(secondaryGenre, "movie") }) {
                cinemetaRow("movie", "top", secondaryGenre)
            }
        }
        val r4Def = async {
            tmdbOrCinemeta(useTmdb, { DirectTmdbApi.discoverByGenre(primaryGenre, "movie", sortBy = "vote_average.desc", minVoteCount = 200) }) {
                cinemetaRow("movie", "imdbRating", primaryGenre)
            }
        }
        val (r1, t1) = r1Def.await()
        val (r2, t2) = r2Def.await()
        val (r3, t3) = r3Def.await()
        val (r4, t4) = r4Def.await()
        val liveTmdb = t1 || t2 || t3 || t4
        val rows = listOf(
            XperienceHubRow("$primaryGenre Movies", r1),
            XperienceHubRow("$primaryGenre Series", r2),
            XperienceHubRow("$secondaryGenre Movies", r3),
            XperienceHubRow("Top Rated $primaryGenre", r4),
        ).filter { it.items.isNotEmpty() }
        XperienceHubDetail(
            id = hubId,
            title = title,
            subtitle = if (liveTmdb) "Live from TMDB · $primaryGenre & $secondaryGenre" else "Curated $primaryGenre & $secondaryGenre picks",
            backdropUrl = "https://images.metahub.space/background/medium/$backdropImdbId/img",
            accentHex = accentHex,
            rows = rows,
            isLiveTmdb = liveTmdb,
        )
    }

    private suspend fun tmdbOrCinemeta(
        useTmdb: Boolean,
        tmdbCall: suspend () -> List<MetaPreview>,
        cinemetaCall: suspend () -> List<MetaPreview>,
    ): Pair<List<MetaPreview>, Boolean> {
        if (useTmdb) {
            val tmdbItems = tmdbCall().distinctBy { it.id.lowercase() }
            if (tmdbItems.isNotEmpty()) return tmdbItems to true
        }
        return cinemetaCall().distinctBy { it.id.lowercase() } to false
    }

    private suspend fun cinemetaRow(type: String, catalogId: String, genre: String?): List<MetaPreview> =
        CinemetaApi.catalog(type = type, catalogId = catalogId, genre = genre, skip = 0)
            .mapNotNull { CinemetaApi.toMetaPreview(it, type) }
            .distinctBy { it.id.lowercase() }
            .take(20)

    internal fun filterAniListPlatformItems(
        entries: List<AniListPlatformEntry>,
        siteNames: List<String>,
        isMovie: Boolean,
        limit: Int = 30,
    ): List<MetaPreview> {
        val wanted = siteNames.map { it.trim().lowercase() }.toSet()
        return entries
            .asSequence()
            .filter { it.isMovie == isMovie && it.sitesLower.any { s -> s in wanted } }
            .map { it.preview }
            .distinctBy { it.id }
            .take(limit)
            .toList()
    }

    internal fun filterAniListPlatformTopRated(
        entries: List<AniListPlatformEntry>,
        siteNames: List<String>,
        limit: Int = 20,
    ): List<MetaPreview> {
        val wanted = siteNames.map { it.trim().lowercase() }.toSet()
        val matched = entries
            .filter { it.score > 0 && it.sitesLower.any { s -> s in wanted } }
            .distinctBy { it.preview.id }
        if (matched.size < 6) return emptyList()
        return matched.sortedByDescending { it.score }.take(limit).map { it.preview }
    }

    private suspend fun fetchAniListPlatformIndex(): List<AniListPlatformEntry> {
        val hideAdult = ContentFilterSettings.isHidingAdultContent()
        kotlinx.atomicfu.locks.synchronized(cacheLock) {
            aniListPlatformCache?.takeIf {
                it.hideAdult == hideAdult &&
                    it.storedAt.elapsedNow().inWholeMilliseconds < ANILIST_PLATFORM_CACHE_TTL_MS
            }?.entries
        }?.let { return it }

        val requests = (1..4).map { page -> "TV" to page } + (1..3).map { page -> "MOVIE" to page }
        val gate = Semaphore(3)
        val loaded = coroutineScope {
            requests.map { (format, page) ->
                async {
                    gate.withPermit {
                        fetchAniListPlatformPage(format = format, page = page, hideAdult = hideAdult)
                    }
                }
            }.awaitAll().flatten()
        }.distinctBy { it.preview.id }

        if (loaded.isNotEmpty()) {
            kotlinx.atomicfu.locks.synchronized(cacheLock) {
                aniListPlatformCache = AniListPlatformSnapshot(
                    hideAdult = hideAdult,
                    entries = loaded,
                    storedAt = aniListPlatformClock.markNow(),
                )
            }
        }
        return loaded
    }

    private suspend fun fetchAniListPlatformPage(
        format: String,
        page: Int,
        hideAdult: Boolean,
    ): List<AniListPlatformEntry> {
        val adultArg = if (hideAdult) ", isAdult: false" else ""
        val gql = """
            query {
              Page(page: $page, perPage: 50) {
                media(type: ANIME, sort: [POPULARITY_DESC], format: $format$adultArg) {
                  id
                  format
                  seasonYear
                  averageScore
                  genres
                  isAdult
                  title { english userPreferred romaji }
                  coverImage { large }
                  bannerImage
                  description(asHtml: false)
                  externalLinks { site }
                }
              }
            }
        """.trimIndent()
        val root = VortexAnimeBackend.postAniList(gql, buildJsonObject {}) ?: return emptyList()
        val list = ((root["data"] as? JsonObject)?.get("Page") as? JsonObject)?.get("media") as? JsonArray
            ?: return emptyList()
        return list.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            if (hideAdult && (obj["isAdult"] as? JsonPrimitive)?.contentOrNull == "true") return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            val titleObj = obj["title"] as? JsonObject
            val name = titleObj?.str("english") ?: titleObj?.str("userPreferred") ?: titleObj?.str("romaji")
                ?: return@mapNotNull null
            val poster = (obj["coverImage"] as? JsonObject)?.str("large") ?: return@mapNotNull null
            val rawScore = (obj["averageScore"] as? JsonPrimitive)?.intOrNull ?: 0
            val scoreText = rawScore.takeIf { it > 0 }?.let { "${it / 10}.${it % 10}" }
            val fmt = obj.str("format")?.uppercase()
            val isMovie = fmt == "MOVIE"
            val genres = (obj["genres"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
            val sites = (obj["externalLinks"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.str("site")?.lowercase() }
                .toSet()
            if (sites.isEmpty()) return@mapNotNull null
            AniListPlatformEntry(
                preview = MetaPreview(
                    id = "anilist:$id",
                    type = if (isMovie) "movie" else "series",
                    name = name,
                    poster = poster,
                    banner = obj.str("bannerImage"),
                    releaseInfo = (obj["seasonYear"] as? JsonPrimitive)?.intOrNull?.toString(),
                    imdbRating = scoreText,
                    genres = genres,
                    description = obj.str("description"),
                ),
                sitesLower = sites,
                isMovie = isMovie,
                score = rawScore,
            )
        }
    }

    private suspend fun fetchAniListHub(
        sort: String,
        format: String?,
        status: String?,
    ): List<MetaPreview> {
        val hideAdult = ContentFilterSettings.isHidingAdultContent()
        val formatArg = if (format != null) ", format: $format" else ""
        val statusArg = if (status != null) ", status: $status" else ""
        val adultArg = if (hideAdult) ", isAdult: false" else ""
        val gql = """
            query {
              Page(page: 1, perPage: 20) {
                media(type: ANIME, sort: [$sort]$formatArg$statusArg$adultArg) {
                  id
                  format
                  seasonYear
                  averageScore
                  genres
                  isAdult
                  title { english userPreferred romaji }
                  coverImage { large }
                  bannerImage
                  description(asHtml: false)
                }
              }
            }
        """.trimIndent()
        val root = VortexAnimeBackend.postAniList(gql, buildJsonObject {}) ?: return emptyList()
        val list = ((root["data"] as? JsonObject)?.get("Page") as? JsonObject)?.get("media") as? JsonArray
            ?: return emptyList()
        return list.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            if (hideAdult && (obj["isAdult"] as? JsonPrimitive)?.contentOrNull == "true") return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            val titleObj = obj["title"] as? JsonObject
            val name = titleObj?.str("english") ?: titleObj?.str("userPreferred") ?: titleObj?.str("romaji")
                ?: return@mapNotNull null
            val poster = (obj["coverImage"] as? JsonObject)?.str("large") ?: return@mapNotNull null
            val score = (obj["averageScore"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }?.let { "${it / 10}.${it % 10}" }
            val fmt = obj.str("format")?.uppercase()
            val mediaType = if (fmt == "MOVIE") "movie" else "series"
            val genres = (obj["genres"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
            MetaPreview(
                id = "anilist:$id",
                type = mediaType,
                name = name,
                poster = poster,
                banner = obj.str("bannerImage"),
                releaseInfo = (obj["seasonYear"] as? JsonPrimitive)?.intOrNull?.toString(),
                imdbRating = score,
                genres = genres,
                description = obj.str("description"),
            )
        }
    }

    private fun JsonObject.str(name: String): String? =
        (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
}
