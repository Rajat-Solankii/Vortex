package com.rajatsolankii.vortex.features.manga

import com.rajatsolankii.vortex.features.addons.httpRequestRaw
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val MANGA_UA = "Vortex/1.0 (https://github.com/Rajat-Solankii/Vortex)"
private const val BROWSER_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/137.0.0.0 Mobile Safari/537.36"
private const val MANGA_HTTP_TIMEOUT_MS = 10_000L
private const val MAX_MANGA_BODY_BYTES = 3 * 1024 * 1024

private val mangaJson = Json { ignoreUnknownKeys = true; isLenient = true }

private fun encodeQueryParam(value: String): String = buildString {
    value.encodeToByteArray().forEach { byte ->
        val c = byte.toInt() and 0xFF
        val unreserved = (c in 'A'.code..'Z'.code) ||
            (c in 'a'.code..'z'.code) ||
            (c in '0'.code..'9'.code) ||
            c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
        if (unreserved) {
            append(c.toChar())
        } else if (c == ' '.code) {
            append("%20")
        } else {
            append('%')
            append(HEX_CHARS[c shr 4])
            append(HEX_CHARS[c and 0x0F])
        }
    }
}

private const val HEX_CHARS = "0123456789ABCDEF"

private fun decodeHtmlEntities(input: String): String = input
    .replace("&amp;", "&")
    .replace("&quot;", "\"")
    .replace("&#039;", "'")
    .replace("&#39;", "'")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&nbsp;", " ")
    .replace(Regex("&#(\\d+);")) { m ->
        m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
    }

private suspend fun mangaHttpGet(url: String, headers: Map<String, String>): String? {
    val resp = runCatching {
        withTimeoutOrNull(MANGA_HTTP_TIMEOUT_MS) {
            httpRequestRaw(
                method = "GET",
                url = url,
                headers = headers,
                body = "",
                followRedirects = true,
                maxResponseBodyBytes = MAX_MANGA_BODY_BYTES,
            )
        }
    }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return null
    if (resp.status !in 200..299 || resp.body.isBlank()) return null
    return resp.body
}

/** Normalized title key for cross-provider matching (mirrors Vortex Anime's MangaTitleProviders). */
internal fun normalizeMangaTitle(value: String): String = value
    .lowercase()
    .replace(Regex("\\(official colored\\)|\\(colored\\)|digital colored comics"), "")
    .replace(Regex("[^a-z0-9\\u3040-\\u30ff\\u4e00-\\u9fff\\uac00-\\ud7af]"), "")

internal fun mangaTitlesMatch(reference: MangaTitle, candidate: MangaTitle): Boolean {
    val refNames = (listOf(reference.title) + reference.alternativeTitles)
        .map(::normalizeMangaTitle)
        .filter { it.length >= 2 }
        .toSet()
    val candNames = (listOf(candidate.title) + candidate.alternativeTitles)
        .map(::normalizeMangaTitle)
        .filter { it.length >= 2 }
    if (candNames.any { it in refNames }) return true
    val primaryRef = normalizeMangaTitle(reference.title)
    if (primaryRef.length >= 6 && candNames.any { it.startsWith(primaryRef) || primaryRef.startsWith(it) && it.length >= 6 }) {
        return true
    }
    return false
}

// ---- Provider 1: MangaDex Official JSON API ------------------------------------------------

object MangaDexSource : MangaSource {
    override val id = "mangadex"
    override val displayName = "MangaDex"
    override val languageTag = "en"
    override val badge = "API"
    override val referer: String? = null

    private const val API = "https://api.mangadex.org"
    private val headers = mapOf("User-Agent" to MANGA_UA, "Accept" to "application/json")

    override suspend fun search(query: String, limit: Int): List<MangaTitle> {
        val ratingQuery = if (com.rajatsolankii.vortex.features.settings.ContentFilterSettings.isHidingAdultContent()) {
            "&contentRating%5B%5D=safe&contentRating%5B%5D=suggestive"
        } else {
            "&contentRating%5B%5D=safe&contentRating%5B%5D=suggestive&contentRating%5B%5D=erotica&contentRating%5B%5D=pornographic"
        }
        val url = "$API/manga?title=${encodeQueryParam(query.trim())}" +
            "&limit=${limit.coerceIn(1, 20)}" +
            ratingQuery +
            "&includes%5B%5D=cover_art&order%5Brelevance%5D=desc"
        val body = mangaHttpGet(url, headers) ?: return emptyList()
        return parseSearchJson(body)
    }

    internal fun parseSearchJson(body: String): List<MangaTitle> {
        val root = runCatching { mangaJson.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return emptyList()
        val data = root["data"] as? JsonArray ?: return emptyList()
        return data.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val mangaId = obj.str("id") ?: return@mapNotNull null
            val attrs = obj["attributes"] as? JsonObject ?: return@mapNotNull null
            val titleObj = attrs["title"] as? JsonObject
            val primaryTitle = titleObj?.str("en")
                ?: titleObj?.str("ja-ro")
                ?: titleObj?.values?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
                ?: return@mapNotNull null
            val altTitles = (attrs["altTitles"] as? JsonArray).orEmpty().flatMap { alt ->
                (alt as? JsonObject)?.values?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }.orEmpty()
            }.distinct()
            val coverFile = (obj["relationships"] as? JsonArray).orEmpty()
                .firstOrNull { (it as? JsonObject)?.str("type") == "cover_art" }
                ?.let { ((it as? JsonObject)?.get("attributes") as? JsonObject)?.str("fileName") }
            val coverUrl = coverFile?.let { "https://uploads.mangadex.org/covers/$mangaId/$it.512.jpg" }
            val lang = attrs.str("originalLanguage")
            MangaTitle(
                sourceId = id,
                id = mangaId,
                title = primaryTitle,
                description = (attrs["description"] as? JsonObject)?.str("en").orEmpty(),
                coverUrl = coverUrl,
                largeCoverUrl = coverUrl,
                kind = MangaKind.fromCountryOrLanguage(lang),
                status = attrs.str("status").orEmpty().uppercase(),
                year = (attrs["year"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull(),
                alternativeTitles = altTitles,
            )
        }
    }

    override suspend fun chapters(mangaId: String, language: String): List<MangaChapter> {
        val lang = language.ifBlank { "en" }
        val result = mutableListOf<MangaChapter>()
        var offset = 0
        val pageSize = 100
        repeat(5) {
            val url = "$API/manga/$mangaId/feed?translatedLanguage%5B%5D=${encodeQueryParam(lang)}" +
                "&limit=$pageSize&offset=$offset" +
                "&contentRating%5B%5D=safe&contentRating%5B%5D=suggestive&contentRating%5B%5D=erotica" +
                "&includes%5B%5D=scanlation_group&order%5Bchapter%5D=desc"
            val body = mangaHttpGet(url, headers) ?: return@repeat
            val (batch, total) = parseChaptersJson(mangaId, lang, body)
            result += batch
            offset += pageSize
            if (batch.isEmpty() || offset >= total) return@repeat
        }
        return deduplicateChapters(result)
    }

    internal fun parseChaptersJson(mangaId: String, language: String, body: String): Pair<List<MangaChapter>, Int> {
        val root = runCatching { mangaJson.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return emptyList<MangaChapter>() to 0
        val total = (root["total"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
        val data = root["data"] as? JsonArray ?: return emptyList<MangaChapter>() to total
        val list = data.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val chId = obj.str("id") ?: return@mapNotNull null
            val attrs = obj["attributes"] as? JsonObject ?: return@mapNotNull null
            // Skip external-only publisher links with zero pages hosted on MangaDex.
            if (!attrs.str("externalUrl").isNullOrBlank()) return@mapNotNull null
            val pagesCount = (attrs["pages"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 1
            if (pagesCount <= 0) return@mapNotNull null
            val number = attrs.str("chapter")
            val chTitle = attrs.str("title").orEmpty()
            val groups = (obj["relationships"] as? JsonArray).orEmpty().mapNotNull { rel ->
                val relObj = rel as? JsonObject ?: return@mapNotNull null
                if (relObj.str("type") != "scanlation_group") return@mapNotNull null
                (relObj["attributes"] as? JsonObject)?.str("name")
            }.distinct()
            MangaChapter(
                sourceId = id,
                id = chId,
                mangaId = mangaId,
                title = chTitle,
                chapterNumber = number,
                language = attrs.str("translatedLanguage") ?: language,
                scanlationGroups = groups,
                publishedAt = attrs.str("publishAt")?.take(10),
            )
        }
        return list to total
    }

    override suspend fun pages(chapterId: String): List<MangaPage> {
        val body = mangaHttpGet("$API/at-home/server/$chapterId", headers) ?: return emptyList()
        return parsePagesJson(body)
    }

    internal fun parsePagesJson(body: String): List<MangaPage> {
        val root = runCatching { mangaJson.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return emptyList()
        val baseUrl = root.str("baseUrl")?.trimEnd('/') ?: return emptyList()
        val chapter = root["chapter"] as? JsonObject ?: return emptyList()
        val hash = chapter.str("hash") ?: return emptyList()
        val dataArr = (chapter["data"] as? JsonArray)?.takeIf { it.isNotEmpty() }
        val saverArr = (chapter["dataSaver"] as? JsonArray)?.takeIf { it.isNotEmpty() }
        val files = dataArr ?: saverArr ?: return emptyList()
        val folder = if (dataArr != null) "data" else "data-saver"
        return files.mapIndexedNotNull { idx, el ->
            val file = (el as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) ?: return@mapIndexedNotNull null
            MangaPage(
                index = idx,
                imageUrl = "$baseUrl/$folder/$hash/$file",
                headers = mapOf("User-Agent" to MANGA_UA),
            )
        }
    }
}

// ---- Provider 2: MangaPill ----------------------------------------------------------------

object MangaPillSource : MangaSource {
    override val id = "mangapill"
    override val displayName = "MangaPill"
    override val languageTag = "en"
    override val badge = "FAST"
    override val referer = "https://mangapill.com/"

    private const val BASE = "https://mangapill.com"
    private val headers = mapOf("User-Agent" to BROWSER_UA, "Referer" to referer)
    private val searchRegex = Regex("""href="(/manga/\d+/[^"]+)"[^>]*>[\s\S]{0,700}?leading-tight[^>]*>([^<]+)<""")
    private val chapterRegex = Regex("""href="(/chapters/\d+-\d+/[^"]+)"[^>]*>([^<]+)<""")
    private val imageRegex = Regex("""data-src="(https://[^"]+)"""")
    private val chapterNumRegex = Regex("""(?i)(?:chapter|ch\.?)\s*([\d.]+)""")

    override suspend fun search(query: String, limit: Int): List<MangaTitle> {
        val html = mangaHttpGet("$BASE/search?q=${encodeQueryParam(query.trim())}", headers) ?: return emptyList()
        return parseSearchHtml(html, limit)
    }

    internal fun parseSearchHtml(html: String, limit: Int = 20): List<MangaTitle> =
        searchRegex.findAll(html).mapNotNull { m ->
            val path = m.groupValues[1].trim()
            val name = decodeHtmlEntities(m.groupValues[2].trim())
            if (path.isBlank() || name.isBlank()) return@mapNotNull null
            MangaTitle(sourceId = id, id = path, title = name)
        }.distinctBy { it.id }.take(limit).toList()

    override suspend fun chapters(mangaId: String, language: String): List<MangaChapter> {
        val url = if (mangaId.startsWith("http")) mangaId else "$BASE$mangaId"
        val html = mangaHttpGet(url, headers) ?: return emptyList()
        return parseChaptersHtml(mangaId, html)
    }

    internal fun parseChaptersHtml(mangaId: String, html: String): List<MangaChapter> =
        chapterRegex.findAll(html).mapNotNull { m ->
            val path = m.groupValues[1].trim()
            val label = decodeHtmlEntities(m.groupValues[2].trim())
            if (path.isBlank()) return@mapNotNull null
            val num = chapterNumRegex.find(label)?.groupValues?.getOrNull(1)
            MangaChapter(
                sourceId = id,
                id = path,
                mangaId = mangaId,
                title = label,
                chapterNumber = num,
                language = "en",
            )
        }.distinctBy { it.id }.toList()

    override suspend fun pages(chapterId: String): List<MangaPage> {
        val url = if (chapterId.startsWith("http")) chapterId else "$BASE$chapterId"
        val html = mangaHttpGet(url, headers) ?: return emptyList()
        return parsePagesHtml(html)
    }

    internal fun parsePagesHtml(html: String): List<MangaPage> =
        imageRegex.findAll(html)
            .map { it.groupValues[1].trim() }
            .filter { it.startsWith("https://") }
            .distinct()
            .mapIndexed { idx, imgUrl ->
                MangaPage(
                    index = idx,
                    imageUrl = imgUrl,
                    headers = mapOf("User-Agent" to BROWSER_UA, "Referer" to referer),
                )
            }.toList()
}

// ---- Provider 3: MangaKatana --------------------------------------------------------------

object MangaKatanaSource : MangaSource {
    override val id = "mangakatana"
    override val displayName = "MangaKatana"
    override val languageTag = "en"
    override val badge = "HD"
    override val referer = "https://mangakatana.com/"

    private const val BASE = "https://mangakatana.com"
    private val headers = mapOf("User-Agent" to BROWSER_UA, "Referer" to referer)
    private val searchRegex = Regex("""<h3 class="title">\s*<a href="(https://mangakatana\.com/manga/[^"]+)"[^>]*>([^<]+)</a>""")
    private val chapterRegex = Regex("""<div class="chapter">\s*<a href="(https://mangakatana\.com/manga/[^"]+/c[\d.]+)"[^>]*>([^<]+)</a>""")
    private val pageArrayRegex = Regex("""var\s+(?:thzq|ytaw)\s*=\s*\[([^\]]+)\]""")
    private val quotedUrlRegex = Regex("""['"](https://[^'"]+)['"]""")
    private val chapterNumRegex = Regex("""/c([\d.]+)""")

    override suspend fun search(query: String, limit: Int): List<MangaTitle> {
        val html = mangaHttpGet("$BASE/?search=${encodeQueryParam(query.trim())}&search_by=book_name", headers)
            ?: return emptyList()
        return parseSearchHtml(html, limit)
    }

    internal fun parseSearchHtml(html: String, limit: Int = 20): List<MangaTitle> =
        searchRegex.findAll(html).mapNotNull { m ->
            val url = m.groupValues[1].trim()
            val name = decodeHtmlEntities(m.groupValues[2].trim())
            if (url.isBlank() || name.isBlank()) return@mapNotNull null
            MangaTitle(sourceId = id, id = url, title = name)
        }.distinctBy { it.id }.take(limit).toList()

    override suspend fun chapters(mangaId: String, language: String): List<MangaChapter> {
        val url = if (mangaId.startsWith("http")) mangaId else "$BASE$mangaId"
        val html = mangaHttpGet(url, headers) ?: return emptyList()
        return parseChaptersHtml(mangaId, html)
    }

    internal fun parseChaptersHtml(mangaId: String, html: String): List<MangaChapter> =
        chapterRegex.findAll(html).mapNotNull { m ->
            val chUrl = m.groupValues[1].trim()
            val label = decodeHtmlEntities(m.groupValues[2].trim())
            val num = chapterNumRegex.find(chUrl)?.groupValues?.getOrNull(1)
            MangaChapter(
                sourceId = id,
                id = chUrl,
                mangaId = mangaId,
                title = label,
                chapterNumber = num,
                language = "en",
            )
        }.distinctBy { it.id }.toList()

    override suspend fun pages(chapterId: String): List<MangaPage> {
        val html = mangaHttpGet(chapterId, headers) ?: return emptyList()
        return parsePagesHtml(html)
    }

    internal fun parsePagesHtml(html: String): List<MangaPage> {
        val arrayMatch = pageArrayRegex.find(html) ?: return emptyList()
        return quotedUrlRegex.findAll(arrayMatch.groupValues[1])
            .map { it.groupValues[1].trim() }
            .filter { it.startsWith("https://") }
            .distinct()
            .mapIndexed { idx, imgUrl ->
                MangaPage(
                    index = idx,
                    imageUrl = imgUrl,
                    headers = mapOf("User-Agent" to BROWSER_UA, "Referer" to referer),
                )
            }.toList()
    }
}

private fun deduplicateChapters(chapters: List<MangaChapter>): List<MangaChapter> {
    val byNumber = LinkedHashMap<String, MangaChapter>()
    chapters.forEach { ch ->
        val key = ch.chapterNumber?.trim()?.takeIf(String::isNotBlank) ?: ch.id
        val prev = byNumber[key]
        if (prev == null || (prev.scanlationGroups.isEmpty() && ch.scanlationGroups.isNotEmpty())) {
            byNumber[key] = ch
        }
    }
    return byNumber.values.sortedByDescending { it.sortNumber }
}

// ---- Registry & parallel matching ---------------------------------------------------------

object MangaProviderRegistry {
    val all: List<MangaSource> = listOf(
        MangaPillSource,
        MangaDexSource,
        MangaKatanaSource,
    )

    private val lock = Mutex()
    private val matchCache = LinkedHashMap<String, List<MangaTitleMatch>>()

    fun byId(id: String?): MangaSource? = all.firstOrNull { it.id == id }

    suspend fun findMatches(
        reference: MangaTitle,
        forceRefresh: Boolean = false,
    ): List<MangaTitleMatch> = coroutineScope {
        val cacheKey = reference.stableId
        if (!forceRefresh) {
            lock.withLock { matchCache[cacheKey] }?.let { return@coroutineScope it }
        }
        val queries = (listOf(reference.title) + reference.alternativeTitles.take(1))
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(::normalizeMangaTitle)
        val matches = all.map { source ->
            async {
                runCatching {
                    withTimeoutOrNull(14_000L) {
                        var chosen: MangaTitle? = null
                        for (q in queries) {
                            val candidates = source.search(q, 12)
                            chosen = candidates.firstOrNull { normalizeMangaTitle(it.title) == normalizeMangaTitle(q) }
                                ?: candidates.firstOrNull { mangaTitlesMatch(reference, it) }
                            if (chosen != null) break
                        }
                        val target = chosen ?: return@withTimeoutOrNull null
                        val chs = source.chapters(target.id, source.languageTag)
                        if (chs.isEmpty()) return@withTimeoutOrNull null
                        MangaTitleMatch(
                            sourceId = source.id,
                            sourceName = source.displayName,
                            language = source.languageTag,
                            title = target,
                            chapterCount = chs.size,
                        )
                    }
                }.getOrNull()
            }
        }.awaitAll().filterNotNull().sortedByDescending { it.chapterCount }

        if (matches.isNotEmpty()) {
            lock.withLock {
                if (matchCache.size >= 40) matchCache.remove(matchCache.keys.first())
                matchCache[cacheKey] = matches
            }
        }
        matches
    }
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
