package com.rajatsolankii.vortex.features.manga

import com.rajatsolankii.vortex.features.home.MetaPreview
import kotlinx.serialization.Serializable

/** Origin category for manga discovery & filtering, matching Vortex Anime's MangaKind. */
@Serializable
enum class MangaKind(val label: String, val countryCode: String?) {
    ALL("All", null),
    MANGA("Manga", "JP"),
    MANHWA("Manhwa", "KR"),
    MANHUA("Manhua", "CN"),
    OTHER("Other", null),
    ;

    companion object {
        fun fromCountryOrLanguage(value: String?): MangaKind = when (value?.trim()?.lowercase()) {
            "jp", "ja" -> MANGA
            "kr", "ko" -> MANHWA
            "cn", "zh", "zh-hk", "tw" -> MANHUA
            else -> OTHER
        }
    }
}

enum class MangaOrder(val label: String) {
    POPULAR("Popular"),
    TRENDING("Trending"),
    RECENT("Recently Updated"),
    TOP_RATED("Top Rated"),
}

@Serializable
enum class MangaReadingMode(val label: String) {
    WEBTOON("Webtoon"),
    VERTICAL_PAGED("Vertical"),
    RTL("Manga (RTL)"),
    LTR("Page (LTR)"),
}

@Serializable
enum class MangaReaderScale(val label: String) {
    FIT_WIDTH("Fit width"),
    FIT_SCREEN("Fit screen"),
    FIT_HEIGHT("Fit height"),
    ORIGINAL("Original"),
}

@Serializable
enum class MangaReaderBackground(val label: String, val argb: Long) {
    BLACK("Black", 0xFF000000),
    DARK("Dark", 0xFF121216),
    SEPIA("Sepia", 0xFFF2E6D0),
    LIGHT("Light", 0xFFFAF9F7),
}

@Serializable
enum class MangaTapZones(val label: String) {
    SIDES("Left / right"),
    TOP_BOTTOM("Top / bottom"),
    OFF("Controls only"),
}

@Serializable
data class MangaOfficialLink(
    val label: String,
    val url: String,
)

@Serializable
data class MangaTitle(
    val sourceId: String,
    val id: String,
    val title: String,
    val description: String = "",
    val coverUrl: String? = null,
    val largeCoverUrl: String? = null,
    val bannerUrl: String? = null,
    val kind: MangaKind = MangaKind.OTHER,
    val genres: List<String> = emptyList(),
    val status: String = "",
    val year: Int? = null,
    val authors: List<String> = emptyList(),
    val alternativeTitles: List<String> = emptyList(),
    val officialLinks: List<MangaOfficialLink> = emptyList(),
    val knownChapterCount: Int? = null,
    val averageScore: Int? = null,
    val popularity: Int? = null,
    val malId: Int? = null,
    val related: List<MangaTitle> = emptyList(),
    val recommendations: List<MangaTitle> = emptyList(),
) {
    val stableId: String
        get() = if (sourceId == MangaDiscoveryBackend.SOURCE_ID && !id.startsWith(ANILIST_MANGA_PREFIX)) {
            "$ANILIST_MANGA_PREFIX$id"
        } else {
            id
        }

    val bestCover: String?
        get() = largeCoverUrl ?: coverUrl ?: bannerUrl

    val scoreLabel: String?
        get() = averageScore?.takeIf { it in 1..100 }?.let { score ->
            val tenths = score / 10
            val frac = score % 10
            "$tenths.$frac"
        }

    fun toMetaPreview(): MetaPreview = MetaPreview(
        id = stableId,
        type = "manga",
        name = title,
        poster = bestCover,
        banner = bannerUrl ?: largeCoverUrl ?: coverUrl,
        description = description.takeIf(String::isNotBlank),
        releaseInfo = year?.toString(),
        imdbRating = scoreLabel,
        genres = genres,
    )
}

@Serializable
data class MangaChapter(
    val sourceId: String,
    val id: String,
    val mangaId: String,
    val title: String,
    val chapterNumber: String? = null,
    val language: String = "en",
    val scanlationGroups: List<String> = emptyList(),
    val publishedAt: String? = null,
) {
    val displayLabel: String
        get() = when {
            !chapterNumber.isNullOrBlank() && title.isNotBlank() &&
                !title.equals("Chapter $chapterNumber", ignoreCase = true) &&
                !title.equals("Ch. $chapterNumber", ignoreCase = true) ->
                "Ch. $chapterNumber · $title"
            !chapterNumber.isNullOrBlank() -> "Chapter $chapterNumber"
            title.isNotBlank() -> title
            else -> "Chapter"
        }

    val sortNumber: Double
        get() = chapterNumber?.toDoubleOrNull() ?: Double.NEGATIVE_INFINITY
}

data class MangaPage(
    val index: Int,
    val imageUrl: String,
    val headers: Map<String, String> = emptyMap(),
)

data class MangaCatalogPage(
    val items: List<MangaTitle>,
    val hasNextPage: Boolean,
)

data class MangaTitleMatch(
    val sourceId: String,
    val sourceName: String,
    val language: String,
    val title: MangaTitle,
    val chapterCount: Int,
)

@Serializable
data class MangaSavedEntry(
    val mangaId: String,
    val title: String,
    val coverUrl: String? = null,
    val kind: MangaKind = MangaKind.OTHER,
    val bookmarked: Boolean = false,
    val status: String = "PLANNING",
    val lastSourceId: String? = null,
    val lastSourceMangaId: String? = null,
    val lastChapterId: String? = null,
    val lastChapterNumber: String? = null,
    val lastPage: Int = 0,
    val lastPageCount: Int = 0,
    val readChapterKeys: Set<String> = emptySet(),
    val bookmarkedChapterKeys: Set<String> = emptySet(),
    val bookmarkedPages: Map<String, Set<Int>> = emptyMap(),
    val hiddenFromContinue: Boolean = false,
    val updatedAtMs: Long = 0L,
) {
    val hasProgress: Boolean
        get() = !lastChapterId.isNullOrBlank()

    val progressFraction: Float
        get() = if (lastPageCount > 1) {
            ((lastPage + 1).toFloat() / lastPageCount.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val readLabel: String?
        get() = listOfNotNull(
            lastChapterNumber?.takeIf(String::isNotBlank)?.let { "Ch. $it" },
            if (lastPageCount > 0 && lastChapterId != null) "${lastPage + 1}/$lastPageCount" else null,
        ).joinToString(" · ").ifBlank { null }
}

@Serializable
data class MangaReaderPrefs(
    val mode: MangaReadingMode = MangaReadingMode.WEBTOON,
    val scale: MangaReaderScale = MangaReaderScale.FIT_WIDTH,
    val background: MangaReaderBackground = MangaReaderBackground.BLACK,
    val tapZones: MangaTapZones = MangaTapZones.SIDES,
    val showPageNumber: Boolean = true,
    val grayscale: Boolean = false,
    val invertColors: Boolean = false,
    val warmth: Float = 0f,
    val sidePaddingDp: Float = 0f,
    val pageGapDp: Float = 0f,
    val keepScreenOn: Boolean = true,
    val preferredLanguage: String = "en",
)

interface MangaSource {
    val id: String
    val displayName: String
    val languageTag: String
    val badge: String
    val referer: String?

    suspend fun search(query: String, limit: Int = 20): List<MangaTitle>
    suspend fun chapters(mangaId: String, language: String = "en"): List<MangaChapter>
    suspend fun pages(chapterId: String): List<MangaPage>
}

const val ANILIST_MANGA_PREFIX = "anilist-manga:"

fun mangaStatusDisplay(status: String?): String = when (status?.uppercase()) {
    "RELEASING" -> "Ongoing"
    "FINISHED" -> "Completed"
    "NOT_YET_RELEASED" -> "Upcoming"
    "HIATUS" -> "Hiatus"
    "CANCELLED" -> "Cancelled"
    else -> status.orEmpty().replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
}
