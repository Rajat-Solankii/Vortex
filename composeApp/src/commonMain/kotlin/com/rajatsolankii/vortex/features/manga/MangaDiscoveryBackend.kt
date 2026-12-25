package com.rajatsolankii.vortex.features.manga

import com.rajatsolankii.vortex.features.taste.TastePick
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * AniList GraphQL (`type: MANGA`) discovery, details, relations & recommendations backend.
 * Mirrors Vortex Anime's `MangaDiscoverySource` while reusing Vortex's rate-limited [VortexAnimeBackend.postAniList].
 */
object MangaDiscoveryBackend {
    const val SOURCE_ID = "catalog:anilist-manga"

    val GENRES = listOf(
        "Action",
        "Adventure",
        "Comedy",
        "Drama",
        "Fantasy",
        "Horror",
        "Mystery",
        "Psychological",
        "Romance",
        "Sci-Fi",
        "Slice of Life",
        "Sports",
        "Supernatural",
        "Thriller",
    )

    private val OFFICIAL_HOSTS = setOf(
        "anilist.co",
        "mangaplus.shueisha.co.jp",
        "www.viz.com",
        "viz.com",
        "www.webtoons.com",
        "webtoons.com",
        "tapas.io",
        "www.tappytoon.com",
        "tappytoon.com",
        "global.manga-up.com",
        "kmanga.kodansha.com",
        "www.lezhinus.com",
        "lezhinus.com",
        "www.azuki.co",
        "azuki.co",
    )

    private val lock = Mutex()
    private val pageCache = LinkedHashMap<String, MangaCatalogPage>()
    private val detailCache = LinkedHashMap<Int, MangaTitle>()

    suspend fun clearCaches() {
        lock.withLock {
            pageCache.clear()
            detailCache.clear()
        }
    }

    /** Returns true if AniList has at least one adult manga matching [query]. */
    suspend fun hasHiddenAdultMatch(query: String): Boolean {
        val clean = query.trim().take(200)
        if (clean.length < 2) return false
        val gql = """
            query (${'$'}search: String) {
              Page(page: 1, perPage: 1) {
                media(type: MANGA, isAdult: true, search: ${'$'}search) { id }
              }
            }
        """.trimIndent()
        val root = VortexAnimeBackend.postAniList(gql, buildJsonObject { put("search", clean) }) ?: return false
        val arr = ((root["data"] as? JsonObject)?.get("Page") as? JsonObject)?.get("media") as? JsonArray
        return !arr.isNullOrEmpty()
    }

    fun isAnilistMangaId(id: String?): Boolean =
        id != null && id.startsWith(ANILIST_MANGA_PREFIX) && parseAnilistMangaId(id) != null

    fun parseAnilistMangaId(id: String?): Int? {
        if (id.isNullOrBlank()) return null
        val raw = id.removePrefix(ANILIST_MANGA_PREFIX).substringBefore(':')
        return raw.toIntOrNull()?.takeIf { it > 0 }
    }

    suspend fun discover(
        query: String = "",
        kind: MangaKind = MangaKind.ALL,
        order: MangaOrder = MangaOrder.POPULAR,
        genre: String? = null,
        page: Int = 1,
        perPage: Int = 24,
        year: Int? = null,
    ): MangaCatalogPage {
        val cleanQuery = query.trim().take(200)
        val cleanGenre = genre?.trim()?.takeIf(String::isNotBlank)
        val hideAdult = com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()
        val adultLine = if (hideAdult) "isAdult: false," else ""
        val cacheKey = "${hideAdult}|${cleanQuery}|${kind.name}|${order.name}|${cleanGenre.orEmpty()}|${year ?: ""}|$page|$perPage"
        if (cleanQuery.isEmpty()) {
            lock.withLock { pageCache[cacheKey] }?.let { return it }
        }
        val sortList = if (cleanQuery.isNotEmpty()) {
            listOf("SEARCH_MATCH")
        } else {
            when (order) {
                MangaOrder.POPULAR -> listOf("POPULARITY_DESC")
                MangaOrder.TRENDING -> listOf("TRENDING_DESC", "POPULARITY_DESC")
                MangaOrder.RECENT -> listOf("UPDATED_AT_DESC")
                MangaOrder.TOP_RATED -> listOf("SCORE_DESC", "POPULARITY_DESC")
            }
        }
        val gql = """
            query (
              ${'$'}page: Int,
              ${'$'}perPage: Int,
              ${'$'}search: String,
              ${'$'}country: CountryCode,
              ${'$'}genres: [String],
              ${'$'}sort: [MediaSort],
              ${'$'}year: FuzzyDateInt
            ) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { hasNextPage }
                media(
                  type: MANGA,
                  $adultLine
                  search: ${'$'}search,
                  countryOfOrigin: ${'$'}country,
                  genre_in: ${'$'}genres,
                  sort: ${'$'}sort,
                  startDate_greater: ${'$'}year
                ) {
                  id
                  idMal
                  siteUrl
                  countryOfOrigin
                  status
                  chapters
                  averageScore
                  popularity
                  genres
                  isAdult
                  title { userPreferred english romaji native }
                  description(asHtml: false)
                  coverImage { extraLarge large }
                  bannerImage
                  startDate { year month day }
                  externalLinks { site url type }
                }
              }
            }
        """.trimIndent()
        val variables = buildJsonObject {
            put("page", page.coerceAtLeast(1))
            put("perPage", perPage.coerceIn(1, 30))
            if (cleanQuery.isNotEmpty()) put("search", cleanQuery)
            kind.countryCode?.let { put("country", it) }
            cleanGenre?.let { putJsonArray("genres") { add(it) } }
            putJsonArray("sort") { sortList.forEach { add(it) } }
            if (year != null && year in 1950..2100) put("year", year * 10000)
        }
        val root = VortexAnimeBackend.postAniList(gql, variables) ?: return MangaCatalogPage(emptyList(), false)
        val pageObj = (root["data"] as? JsonObject)?.get("Page") as? JsonObject ?: return MangaCatalogPage(emptyList(), false)
        val decoded = decodeMangaPage(pageObj)
        if (decoded.items.isNotEmpty() && cleanQuery.isEmpty()) {
            lock.withLock {
                if (pageCache.size >= 40) pageCache.remove(pageCache.keys.first())
                pageCache[cacheKey] = decoded
            }
        }
        return decoded
    }

    suspend fun details(mangaId: String): MangaTitle? {
        val numericId = parseAnilistMangaId(mangaId) ?: return null
        lock.withLock { detailCache[numericId] }?.let { return it }
        val gql = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: MANGA) {
                id
                idMal
                siteUrl
                countryOfOrigin
                status
                chapters
                averageScore
                popularity
                genres
                isAdult
                title { userPreferred english romaji native }
                description(asHtml: false)
                coverImage { extraLarge large }
                bannerImage
                startDate { year month day }
                externalLinks { site url type }
                staff(perPage: 6, sort: [RELEVANCE]) {
                  edges {
                    role
                    node { name { full } }
                  }
                }
                relations {
                  edges {
                    relationType
                    node {
                      id
                      type
                      isAdult
                      countryOfOrigin
                      status
                      chapters
                      averageScore
                      genres
                      title { userPreferred english romaji native }
                      coverImage { extraLarge large }
                      bannerImage
                      startDate { year }
                    }
                  }
                }
                recommendations(perPage: 16, sort: [RATING_DESC]) {
                  nodes {
                    mediaRecommendation {
                      id
                      type
                      isAdult
                      countryOfOrigin
                      status
                      chapters
                      averageScore
                      genres
                      title { userPreferred english romaji native }
                      coverImage { extraLarge large }
                      bannerImage
                      startDate { year }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val variables = buildJsonObject { put("id", numericId) }
        val root = VortexAnimeBackend.postAniList(gql, variables) ?: return null
        val media = (root["data"] as? JsonObject)?.get("Media") as? JsonObject ?: return null
        val title = decodeMangaItem(media, includeExtras = true) ?: return null
        lock.withLock {
            if (detailCache.size >= 64) detailCache.remove(detailCache.keys.first())
            detailCache[numericId] = title
        }
        return title
    }

    /** Recommends manga tailored to the viewer's manga taste picks (or popular fallback). */
    suspend fun tasteRecommendations(picks: List<TastePick>, limit: Int = 20): List<MangaTitle> {
        val mangaPicks = picks.filter { it.type == "manga" }
        if (mangaPicks.isEmpty()) {
            return discover(order = MangaOrder.TOP_RATED, perPage = limit.coerceIn(1, 24)).items
        }
        val excluded = mangaPicks.map { "$ANILIST_MANGA_PREFIX${it.tmdbId}" }.toSet()
        val topGenres = mangaPicks.flatMap { it.genres }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
        val primaryGenre = topGenres.firstOrNull()
        val seed = mangaPicks.lastOrNull()?.let { details("$ANILIST_MANGA_PREFIX${it.tmdbId}") }
        val fromSeed = seed?.recommendations.orEmpty()
        val fromGenre = if (primaryGenre != null) {
            discover(genre = primaryGenre, order = MangaOrder.POPULAR, perPage = 24).items
        } else {
            emptyList()
        }
        return (fromSeed + fromGenre)
            .distinctBy { it.stableId }
            .filterNot { it.stableId in excluded }
            .take(limit)
    }

    internal fun decodeMangaPage(pageObj: JsonObject): MangaCatalogPage {
        val mediaArr = pageObj["media"] as? JsonArray ?: return MangaCatalogPage(emptyList(), false)
        val items = mediaArr.mapNotNull { el ->
            (el as? JsonObject)?.let { decodeMangaItem(it, includeExtras = false) }
        }.distinctBy { it.stableId }
        val hasNext = ((pageObj["pageInfo"] as? JsonObject)?.get("hasNextPage") as? JsonPrimitive)?.booleanOrNull == true
        return MangaCatalogPage(items = items, hasNextPage = hasNext)
    }

    internal fun decodeMangaItem(item: JsonObject, includeExtras: Boolean): MangaTitle? {
        if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent() &&
            (item["isAdult"] as? JsonPrimitive)?.booleanOrNull == true
        ) return null
        val id = item.int("id")?.takeIf { it > 0 } ?: return null
        val titles = item["title"] as? JsonObject ?: return null
        val english = titles.str("english")
        val userPreferred = titles.str("userPreferred")
        val romaji = titles.str("romaji")
        val native = titles.str("native")
        val name = listOfNotNull(english, userPreferred, romaji, native).firstOrNull() ?: return null
        val altTitles = listOfNotNull(english, romaji, native, userPreferred)
            .filter { !it.equals(name, ignoreCase = true) }
            .distinct()
        val cover = item["coverImage"] as? JsonObject
        val largeCover = safeAnilistImage(cover?.str("extraLarge")) ?: safeAnilistImage(cover?.str("large"))
        val smallCover = safeAnilistImage(cover?.str("large")) ?: largeCover
        val banner = safeAnilistImage(item.str("bannerImage"))
        val links = ((item["externalLinks"] as? JsonArray).orEmpty()).mapNotNull { raw ->
            val obj = raw as? JsonObject ?: return@mapNotNull null
            val url = obj.str("url") ?: return@mapNotNull null
            val label = obj.str("site") ?: "Official"
            officialLinkIfAllowed(url, label)
        }.distinctBy { it.url }.take(6) + listOfNotNull(
            item.str("siteUrl")?.let { officialLinkIfAllowed(it, "AniList") },
        )

        val authors = if (includeExtras) {
            (((item["staff"] as? JsonObject)?.get("edges") as? JsonArray).orEmpty()).mapNotNull { edge ->
                val obj = edge as? JsonObject ?: return@mapNotNull null
                val role = obj.str("role").orEmpty()
                if (role.contains("Story", true) || role.contains("Art", true) || role.contains("Author", true)) {
                    ((obj["node"] as? JsonObject)?.get("name") as? JsonObject)?.str("full")
                } else {
                    null
                }
            }.distinct().take(4)
        } else {
            emptyList()
        }

        val related = if (includeExtras) {
            (((item["relations"] as? JsonObject)?.get("edges") as? JsonArray).orEmpty()).mapNotNull { edge ->
                val node = (edge as? JsonObject)?.get("node") as? JsonObject ?: return@mapNotNull null
                if (node.str("type") != "MANGA") return@mapNotNull null
                decodeMangaItem(node, includeExtras = false)
            }.distinctBy { it.stableId }.take(12)
        } else {
            emptyList()
        }

        val recommendations = if (includeExtras) {
            (((item["recommendations"] as? JsonObject)?.get("nodes") as? JsonArray).orEmpty()).mapNotNull { raw ->
                val rec = (raw as? JsonObject)?.get("mediaRecommendation") as? JsonObject ?: return@mapNotNull null
                if (rec.str("type") != "MANGA") return@mapNotNull null
                decodeMangaItem(rec, includeExtras = false)
            }.distinctBy { it.stableId }.take(16)
        } else {
            emptyList()
        }

        return MangaTitle(
            sourceId = SOURCE_ID,
            id = id.toString(),
            title = name,
            description = cleanDescription(item.str("description").orEmpty()),
            coverUrl = smallCover,
            largeCoverUrl = largeCover,
            bannerUrl = banner,
            kind = MangaKind.fromCountryOrLanguage(item.str("countryOfOrigin")),
            genres = (item["genres"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.distinct(),
            status = item.str("status").orEmpty(),
            year = (item["startDate"] as? JsonObject)?.int("year"),
            authors = authors,
            alternativeTitles = altTitles,
            officialLinks = links.distinctBy { it.url },
            knownChapterCount = item.int("chapters")?.takeIf { it > 0 },
            averageScore = item.int("averageScore")?.takeIf { it in 1..100 },
            popularity = item.int("popularity")?.takeIf { it > 0 },
            malId = item.int("idMal")?.takeIf { it > 0 },
            related = related,
            recommendations = recommendations,
        )
    }

    internal fun cleanDescription(raw: String): String =
        raw.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]*>"), "")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("__([^_]+)__"), "$1")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    private fun safeAnilistImage(url: String?): String? {
        if (url.isNullOrBlank() || !url.startsWith("https://")) return null
        val host = url.removePrefix("https://").substringBefore('/').substringBefore('?').lowercase()
        return url.takeIf { host == "s4.anilist.co" || host == "s3.anilist.co" || host == "s.anilist.co" }
    }

    private fun officialLinkIfAllowed(url: String, label: String): MangaOfficialLink? {
        if (!url.startsWith("https://")) return null
        val host = url.removePrefix("https://").substringBefore('/').substringBefore('?').lowercase()
        return if (host in OFFICIAL_HOSTS) MangaOfficialLink(label.take(40), url) else null
    }
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)

private fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.intOrNull
