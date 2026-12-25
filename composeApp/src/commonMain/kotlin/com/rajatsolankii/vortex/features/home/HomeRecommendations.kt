package com.rajatsolankii.vortex.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.FiberNew
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.time.CalendarMath
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.home.components.ArtworkTile
import com.rajatsolankii.vortex.features.home.components.RatingBadge
import com.rajatsolankii.vortex.features.home.components.ShowMoreButton
import com.rajatsolankii.vortex.features.home.components.ShowcaseSectionHeader
import com.rajatsolankii.vortex.features.home.components.genreIcon
import com.rajatsolankii.vortex.features.taste.TasteAnime
import com.rajatsolankii.vortex.features.taste.TastePick
import com.rajatsolankii.vortex.features.taste.TasteProfile
import com.rajatsolankii.vortex.features.taste.TasteTmdb
import com.rajatsolankii.vortex.features.vortex.AnilumosAnimeBackend
import com.rajatsolankii.vortex.features.vortex.CinemetaApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

internal enum class RecommendationShelfStyle {
    EditorialSpotlight,
    AcclaimedRanked,
    GenreFeature,
    FreshFinds,
}

internal data class HomeRecommendationShelf(
    val id: String,
    val title: String,
    val subtitle: String?,
    val badge: String?,
    val style: RecommendationShelfStyle,
    val genre: String? = null,
    val items: List<MetaPreview>,
)

/**
 * Pure builder that turns candidate recommendation pools into multiple varied, deduplicated
 * Home shelves tailored to the viewer's taste picks (or curated fallbacks when there are none).
 */
internal fun buildHomeRecommendationShelves(
    mode: HomeContentMode,
    picks: List<TastePick>,
    recommendedPool: List<MetaPreview>,
    acclaimedPool: List<MetaPreview>,
    freshPool: List<MetaPreview>,
    topGenres: List<String>,
): List<HomeRecommendationShelf> {
    val modePicks = picks.filter { it.type == mode.catalogType }
    val seen = mutableSetOf<String>()
    val shelves = mutableListOf<HomeRecommendationShelf>()

    fun takeFresh(source: List<MetaPreview>, limit: Int, minSize: Int = 3): List<MetaPreview> {
        val picked = source
            .distinctBy { it.stableKey() }
            .filter { it.poster != null && it.stableKey() !in seen }
            .take(limit)
        if (picked.size < minSize) return emptyList()
        picked.forEach { seen.add(it.stableKey()) }
        return picked
    }

    // 1. Editorial Spotlight — "Because you liked <Pick>" or "Editor's Spotlight"
    val seedPick = modePicks.lastOrNull()
    val spotlightItems = takeFresh(recommendedPool.ifEmpty { acclaimedPool }, limit = 8)
    if (spotlightItems.isNotEmpty()) {
        val title = if (seedPick != null) {
            "Because You Liked ${seedPick.name}"
        } else {
            when (mode) {
                HomeContentMode.Anime -> "Essential Anime Picks"
                HomeContentMode.Series -> "Binge-Worthy Picks"
                HomeContentMode.Movies -> "Tonight's Spotlight"
                HomeContentMode.Manga -> "Essential Manga Picks"
            }
        }
        shelves += HomeRecommendationShelf(
            id = "rec_spotlight_${mode.key}",
            title = title,
            subtitle = if (seedPick != null) {
                "Hand-picked matches with a similar vibe"
            } else {
                "Curated standouts worth pressing play on"
            },
            badge = if (seedPick != null) "FOR YOU" else "EDITOR'S PICK",
            style = RecommendationShelfStyle.EditorialSpotlight,
            items = spotlightItems,
        )
    }

    // 2. Genre Feature Spotlight — top taste genre (featured wide banner + poster row)
    val primaryGenre = topGenres.firstOrNull()
    if (primaryGenre != null) {
        val genreMatches = recommendedPool.filter { item ->
            item.genres.any { it.equals(primaryGenre, ignoreCase = true) }
        }
        val items = takeFresh(
            source = genreMatches.ifEmpty { acclaimedPool.filter { it.genres.any { g -> g.equals(primaryGenre, ignoreCase = true) } } },
            limit = 10,
            minSize = 4,
        )
        if (items.isNotEmpty()) {
            shelves += HomeRecommendationShelf(
                id = "rec_genre_${mode.key}_$primaryGenre",
                title = "$primaryGenre For You",
                subtitle = "Top picks inspired by your taste in $primaryGenre",
                badge = primaryGenre.uppercase(),
                style = RecommendationShelfStyle.GenreFeature,
                genre = primaryGenre,
                items = items,
            )
        }
    }

    // 3. Critically Acclaimed Ranked Row
    val highRated = (recommendedPool + acclaimedPool)
        .distinctBy { it.stableKey() }
        .sortedByDescending { it.ratingValue() ?: 0.0 }
        .filter { (it.ratingValue() ?: 0.0) >= 6.8 }
    val acclaimedItems = takeFresh(highRated.ifEmpty { acclaimedPool }, limit = 12)
    if (acclaimedItems.isNotEmpty()) {
        shelves += HomeRecommendationShelf(
            id = "rec_acclaimed_${mode.key}",
            title = if (modePicks.isNotEmpty()) "Highest Rated Matches" else "Critically Acclaimed",
            subtitle = "Beloved favorites with standout ratings",
            badge = "TOP RATED",
            style = RecommendationShelfStyle.AcclaimedRanked,
            items = acclaimedItems,
        )
    }

    // 4. Fresh Finds — newest releases matching taste (or current year standouts)
    val currentYear = CalendarMath.currentYear()
    val freshSource = (freshPool + recommendedPool.filter {
        (it.releaseInfo?.take(4)?.toIntOrNull() ?: 0) >= currentYear - 1
    }).distinctBy { it.stableKey() }
    val freshItems = takeFresh(freshSource, limit = 12)
    if (freshItems.isNotEmpty()) {
        shelves += HomeRecommendationShelf(
            id = "rec_fresh_${mode.key}",
            title = "Fresh Finds",
            subtitle = "Recent releases worth adding to your queue",
            badge = "NEW",
            style = RecommendationShelfStyle.FreshFinds,
            items = freshItems,
        )
    }

    // 5. Secondary Genre Feature — adds extra variety when user has multiple favorite genres
    val secondaryGenre = topGenres.getOrNull(1)
    if (secondaryGenre != null) {
        val genreMatches = (recommendedPool + acclaimedPool).filter { item ->
            item.genres.any { it.equals(secondaryGenre, ignoreCase = true) }
        }
        val items = takeFresh(genreMatches, limit = 10, minSize = 4)
        if (items.isNotEmpty()) {
            shelves += HomeRecommendationShelf(
                id = "rec_genre2_${mode.key}_$secondaryGenre",
                title = "More $secondaryGenre Picks",
                subtitle = "A fresh mix tailored to your list",
                badge = secondaryGenre.uppercase(),
                style = RecommendationShelfStyle.GenreFeature,
                genre = secondaryGenre,
                items = items,
            )
        }
    }

    return shelves
}

/**
 * Memory cache for multi-recommendation Home shelves. Reuses already-cached Cinemeta and
 * AniList pools so Home gains richer variety with minimal extra network usage.
 */
internal object HomeRecommendationCache {
    private val lock = Mutex()
    private val syncLock = kotlinx.atomicfu.locks.SynchronizedObject()
    private val cache = LinkedHashMap<String, List<HomeRecommendationShelf>>()

    fun peek(mode: HomeContentMode, taste: TasteProfile): List<HomeRecommendationShelf>? =
        kotlinx.atomicfu.locks.synchronized(syncLock) {
            cache["${mode.key}|${taste.picksSignature}"]
        }

    suspend fun shelves(mode: HomeContentMode, taste: TasteProfile): List<HomeRecommendationShelf> {
        val key = "${mode.key}|${taste.picksSignature}"
        lock.withLock {
            kotlinx.atomicfu.locks.synchronized(syncLock) { cache[key] }
        }?.let { return it }

        val shelves = if (mode.isAnime) {
            buildAnimeShelves(taste.picks)
        } else {
            buildCinemetaShelves(mode, taste.picks)
        }

        if (shelves.isNotEmpty()) {
            lock.withLock {
                kotlinx.atomicfu.locks.synchronized(syncLock) {
                    if (cache.size > 12) cache.remove(cache.keys.first())
                    cache[key] = shelves
                }
            }
        }
        return shelves
    }

    private suspend fun buildCinemetaShelves(
        mode: HomeContentMode,
        picks: List<TastePick>,
    ): List<HomeRecommendationShelf> = coroutineScope {
        val type = mode.catalogType
        val year = CalendarMath.currentYear().toString()
        val hasPicks = picks.any { it.type == type }

        val recDeferred = async {
            if (hasPicks) {
                TasteTmdb.recommendedCinemeta(type, picks)
                    .mapNotNull { CinemetaApi.toMetaPreview(it, type) }
            } else {
                emptyList()
            }
        }
        val acclaimedDeferred = async {
            CinemetaApi.catalog(type = type, catalogId = "imdbRating", skip = 0)
                .filterNot { CinemetaApi.isLikelyJapaneseAnime(it) }
                .sortedByDescending { CinemetaApi.itemRatingDouble(it) ?: -1.0 }
                .mapNotNull { CinemetaApi.toMetaPreview(it, type) }
        }
        val freshDeferred = async {
            CinemetaApi.catalog(type = type, catalogId = "year", genre = year, skip = 0)
                .filterNot { CinemetaApi.isLikelyJapaneseAnime(it) }
                .mapNotNull { CinemetaApi.toMetaPreview(it, type) }
        }
        val (recPool, acclaimedPool, freshPool) = listOf(recDeferred, acclaimedDeferred, freshDeferred).awaitAll()

        val topGenres = if (hasPicks) {
            TasteTmdb.genreWeightsFromPicks(type, picks.filter { it.type == type })
                .entries.sortedByDescending { it.value }.take(3).map { it.key }
        } else {
            acclaimedPool.flatMap { it.genres }.groupingBy { it }.eachCount()
                .entries.sortedByDescending { it.value }.take(2).map { it.key }
        }

        buildHomeRecommendationShelves(
            mode = mode,
            picks = picks,
            recommendedPool = recPool,
            acclaimedPool = acclaimedPool,
            freshPool = freshPool,
            topGenres = topGenres,
        )
    }

    private suspend fun buildAnimeShelves(picks: List<TastePick>): List<HomeRecommendationShelf> = coroutineScope {
        val animePicks = picks.filter { it.type == "anime" }
        val recPool = if (animePicks.isNotEmpty()) {
            TasteAnime.recommendedRaw(animePicks).mapNotNull { aniListJsonToPreview(it) }
        } else {
            emptyList()
        }
        val topGenres = if (animePicks.isNotEmpty()) {
            TasteAnime.topGenresFromPicks(animePicks, limit = 3)
        } else {
            listOf("Action", "Fantasy")
        }
        val acclaimedDeferred = async {
            HomeGenreRowCache.items(HomeContentMode.Anime, topGenres.firstOrNull() ?: "Action")
        }
        val freshDeferred = async {
            HomeGenreRowCache.items(HomeContentMode.Anime, topGenres.getOrElse(1) { "Adventure" })
        }
        val acclaimedPool = acclaimedDeferred.await()
        val freshPool = freshDeferred.await()

        buildHomeRecommendationShelves(
            mode = HomeContentMode.Anime,
            picks = animePicks,
            recommendedPool = recPool,
            acclaimedPool = acclaimedPool,
            freshPool = freshPool,
            topGenres = topGenres,
        )
    }

    private fun aniListJsonToPreview(item: JsonObject): MetaPreview? {
        val id = (item["id"] as? JsonPrimitive)?.intOrNull ?: return null
        val format = (item["format"] as? JsonPrimitive)?.contentOrNull?.uppercase()
        val episodes = (item["episodes"] as? JsonPrimitive)?.intOrNull
        val titleObj = item["title"] as? JsonObject
        val name = (titleObj?.get("english") as? JsonPrimitive)?.contentOrNull
            ?: (titleObj?.get("userPreferred") as? JsonPrimitive)?.contentOrNull
            ?: (titleObj?.get("romaji") as? JsonPrimitive)?.contentOrNull
            ?: return null
        val poster = ((item["coverImage"] as? JsonObject)?.get("large") as? JsonPrimitive)?.contentOrNull
            ?: return null
        val score = (item["averageScore"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }?.let { tenths ->
            "${tenths / 10}.${tenths % 10}"
        }
        val genres = (item["genres"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        AnilumosAnimeBackend.rememberAniListSummary(item)
        return MetaPreview(
            id = "anilist:$id",
            type = if (format == "MOVIE" && (episodes == null || episodes <= 1)) "movie" else "series",
            name = name,
            poster = poster,
            banner = (item["bannerImage"] as? JsonPrimitive)?.contentOrNull,
            description = (item["description"] as? JsonPrimitive)?.contentOrNull
                ?.replace(Regex("<[^>]*>"), ""),
            releaseInfo = (item["seasonYear"] as? JsonPrimitive)?.intOrNull?.toString(),
            imdbRating = score,
            genres = genres,
        )
    }
}

/**
 * Multi-row curated & taste-driven recommendation block for Home.
 * Each shelf is emitted as its own LazyColumn item so Compose measures & fetches posters
 * incrementally per row instead of laying out 40+ cards in a single frame.
 */
internal fun LazyListScope.homeMultiRecommendationItems(
    mode: HomeContentMode,
    shelves: List<HomeRecommendationShelf>,
    sectionPadding: Dp,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
) {
    if (shelves.isEmpty()) return
    items(
        items = shelves,
        key = { it.id },
        contentType = { "rec_${it.style.name}" },
    ) { shelf ->
        val click: (MetaPreview) -> Unit = { onPosterClick?.invoke(it) }
        val showMore: (() -> Unit)? = shelf.genre?.let { genre ->
            onCatalogClick?.let { open -> { open(homeGenreSection(mode, genre)) } }
        }
        when (shelf.style) {
            RecommendationShelfStyle.EditorialSpotlight -> EditorialSpotlightShelf(
                shelf = shelf,
                sectionPadding = sectionPadding,
                onPosterClick = click,
            )
            RecommendationShelfStyle.GenreFeature -> GenreFeatureShelf(
                shelf = shelf,
                sectionPadding = sectionPadding,
                onPosterClick = click,
                onShowMore = showMore,
            )
            RecommendationShelfStyle.AcclaimedRanked -> AcclaimedRankedShelf(
                shelf = shelf,
                sectionPadding = sectionPadding,
                onPosterClick = click,
            )
            RecommendationShelfStyle.FreshFinds -> FreshFindsShelf(
                shelf = shelf,
                sectionPadding = sectionPadding,
                onPosterClick = click,
            )
        }
    }
}

@Composable
private fun EditorialSpotlightShelf(
    shelf: HomeRecommendationShelf,
    sectionPadding: Dp,
    onPosterClick: (MetaPreview) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
        ShowcaseSectionHeader(
            title = shelf.title,
            subtitle = shelf.subtitle,
            icon = Icons.Rounded.AutoAwesome,
            modifier = Modifier.padding(horizontal = sectionPadding),
        )
        Spacer(Modifier.height(14.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shelf.items, key = { "${shelf.id}_${it.stableKey()}" }) { item ->
                val shape = RoundedCornerShape(22.dp)
                Box(
                    modifier = Modifier
                        .width(276.dp)
                        .aspectRatio(1.42f)
                        .clip(shape)
                        .background(colors.surfaceCard)
                        .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
                        .clickable { onPosterClick(item) },
                ) {
                    AsyncImage(
                        model = item.banner ?: item.landscapePoster ?: item.poster,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.15f),
                                    0.45f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.92f),
                                ),
                            ),
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        shelf.badge?.let { badge ->
                            PillTag(
                                text = badge,
                                background = colors.accent.copy(alpha = 0.92f),
                                foreground = colors.onAccent,
                            )
                        }
                        RatingBadge(item.imdbRating)
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(
                            item.releaseInfo?.take(4)?.takeIf(String::isNotBlank),
                            item.genres.take(2).joinToString(" · ").takeIf(String::isNotBlank),
                        ).joinToString("  •  ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        item.description?.takeIf(String::isNotBlank)?.let { desc ->
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreFeatureShelf(
    shelf: HomeRecommendationShelf,
    sectionPadding: Dp,
    onPosterClick: (MetaPreview) -> Unit,
    onShowMore: (() -> Unit)?,
) {
    val colors = MaterialTheme.nuvio.colors
    val lead = shelf.items.firstOrNull() ?: return
    val rest = shelf.items.drop(1)
    val icon: ImageVector = shelf.genre?.let(::genreIcon) ?: Icons.Rounded.Diamond

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = sectionPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ShowcaseSectionHeader(
                title = shelf.title,
                subtitle = shelf.subtitle,
                icon = icon,
                modifier = Modifier.weight(1f),
            )
            if (onShowMore != null) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceCard)
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .clickable(onClick = onShowMore)
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "All",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        // Featured lead banner for the genre
        val leadShape = RoundedCornerShape(22.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sectionPadding)
                .aspectRatio(2.05f)
                .clip(leadShape)
                .background(colors.surfaceCard)
                .border(1.dp, Color.White.copy(alpha = 0.08f), leadShape)
                .clickable { onPosterClick(lead) },
        ) {
            AsyncImage(
                model = lead.banner ?: lead.landscapePoster ?: lead.poster,
                contentDescription = lead.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.88f),
                            0.62f to Color.Black.copy(alpha = 0.35f),
                            1f to Color.Transparent,
                        ),
                    ),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.4f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.82f),
                        ),
                    ),
            )
            RatingBadge(lead.imdbRating, Modifier.align(Alignment.TopEnd).padding(12.dp))
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.76f)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                shelf.badge?.let {
                    PillTag(
                        text = it,
                        background = Color.White.copy(alpha = 0.16f),
                        foreground = Color.White,
                    )
                }
                Text(
                    text = lead.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                lead.description?.takeIf(String::isNotBlank)?.let { desc ->
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (rest.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = sectionPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(rest, key = { "${shelf.id}_${it.stableKey()}" }) { item ->
                    Column(modifier = Modifier.width(120.dp)) {
                        ArtworkTile(
                            item = item,
                            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                            showTitle = true,
                            showRating = true,
                            onClick = onPosterClick,
                        )
                    }
                }
            }
        }
        if (onShowMore != null && rest.size >= 4) {
            Spacer(Modifier.height(14.dp))
            ShowMoreButton(onClick = onShowMore, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun AcclaimedRankedShelf(
    shelf: HomeRecommendationShelf,
    sectionPadding: Dp,
    onPosterClick: (MetaPreview) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
        ShowcaseSectionHeader(
            title = shelf.title,
            subtitle = shelf.subtitle,
            icon = Icons.Rounded.WorkspacePremium,
            modifier = Modifier.padding(horizontal = sectionPadding),
        )
        Spacer(Modifier.height(14.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(shelf.items, key = { _, it -> "${shelf.id}_${it.stableKey()}" }) { index, item ->
                Column(modifier = Modifier.width(136.dp)) {
                    Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
                        ArtworkTile(
                            item = item,
                            modifier = Modifier.fillMaxSize(),
                            showTitle = true,
                            showRating = true,
                            onClick = onPosterClick,
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .border(1.dp, Color(0xFFFFC53D).copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "#${index + 1}",
                                color = Color(0xFFFFC53D),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = listOfNotNull(
                            item.releaseInfo?.take(4)?.takeIf(String::isNotBlank),
                            item.genres.firstOrNull(),
                        ).joinToString(" · "),
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FreshFindsShelf(
    shelf: HomeRecommendationShelf,
    sectionPadding: Dp,
    onPosterClick: (MetaPreview) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
        ShowcaseSectionHeader(
            title = shelf.title,
            subtitle = shelf.subtitle,
            icon = Icons.Rounded.FiberNew,
            modifier = Modifier.padding(horizontal = sectionPadding),
        )
        Spacer(Modifier.height(14.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(shelf.items, key = { "${shelf.id}_${it.stableKey()}" }) { item ->
                Box(
                    modifier = Modifier
                        .width(142.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surfaceCard)
                        .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
                        .clickable { onPosterClick(item) },
                ) {
                    AsyncImage(
                        model = item.poster ?: item.banner,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))),
                    )
                    Row(
                        modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item.releaseInfo?.take(4)?.takeIf(String::isNotBlank)?.let { yr ->
                            PillTag(
                                text = yr,
                                background = Color.Black.copy(alpha = 0.68f),
                                foreground = Color.White,
                            )
                        }
                        RatingBadge(item.imdbRating)
                    }
                    Column(
                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.name,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        item.genres.firstOrNull()?.let { genre ->
                            Text(
                                text = genre.uppercase(),
                                color = colors.accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PillTag(
    text: String,
    background: Color,
    foreground: Color,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = foreground,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
        )
    }
}

private fun MetaPreview.ratingValue(): Double? =
    imdbRating?.trim()?.toDoubleOrNull()?.takeIf { it > 0.0 }
