package com.rajatsolankii.vortex.features.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajatsolankii.vortex.core.ui.NuvioCardDepthSurface
import com.rajatsolankii.vortex.core.ui.LocalScreenActive
import com.rajatsolankii.vortex.core.ui.NuvioShelfSection
import com.rajatsolankii.vortex.core.ui.PosterLandscapeAspectRatio
import com.rajatsolankii.vortex.core.ui.landscapePosterWidth
import com.rajatsolankii.vortex.core.ui.nuvioCardDepth
import com.rajatsolankii.vortex.core.ui.posterCardClickable
import com.rajatsolankii.vortex.core.ui.rememberPosterCardStyleUiState
import com.rajatsolankii.vortex.features.collection.Collection
import com.rajatsolankii.vortex.features.collection.CollectionFolder
import com.rajatsolankii.vortex.features.home.PosterShape
import com.rajatsolankii.vortex.features.xperience.DynamicPosterWallCover
import com.rajatsolankii.vortex.features.xperience.XperienceSettings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rajatsolankii.vortex.features.addons.AddonRepository
import com.rajatsolankii.vortex.features.catalog.fetchCatalogPage
import com.rajatsolankii.vortex.features.collection.findCollectionCatalog
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private object DynamicFolderCoverCache {
    private val lock = Mutex()
    private val cache = LinkedHashMap<String, List<String>>()

    suspend fun postersFor(folder: CollectionFolder): List<String> {
        val source = folder.resolvedCatalogSources.firstOrNull() ?: return emptyList()
        val key = "${source.addonId}|${source.type}|${source.catalogId}|${source.genre.orEmpty()}"
        lock.withLock { cache[key] }?.let { return it }
        val addon = AddonRepository.uiState.value.addons.findCollectionCatalog(source)?.addon ?: return emptyList()
        val urls = runCatching {
            fetchCatalogPage(
                manifestUrl = addon.manifestUrl,
                type = source.type,
                catalogId = source.catalogId,
                genre = source.genre,
                maxItems = 4,
            ).items.mapNotNull { it.poster?.takeIf(String::isNotBlank) }.take(4)
        }.getOrDefault(emptyList())
        if (urls.isNotEmpty()) {
            lock.withLock {
                if (cache.size > 60) cache.remove(cache.keys.first())
                cache[key] = urls
            }
        }
        return urls
    }
}

@Composable
fun HomeCollectionRowSection(
    collection: Collection,
    modifier: Modifier = Modifier,
    sectionPadding: Dp? = null,
    animateGifs: Boolean = true,
    onFolderClick: ((collectionId: String, folderId: String) -> Unit)? = null,
) {
    if (collection.folders.isEmpty()) return

    if (sectionPadding != null) {
        HomeCollectionRowSectionContent(
            collection = collection,
            modifier = modifier.fillMaxWidth(),
            sectionPadding = sectionPadding,
            animateGifs = animateGifs,
            onFolderClick = onFolderClick,
        )
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
            HomeCollectionRowSectionContent(
                collection = collection,
                modifier = Modifier.fillMaxWidth(),
                sectionPadding = homeSectionHorizontalPaddingForWidth(maxWidth.value),
                animateGifs = animateGifs,
                onFolderClick = onFolderClick,
            )
        }
    }
}

@Composable
private fun HomeCollectionRowSectionContent(
    collection: Collection,
    modifier: Modifier,
    sectionPadding: Dp,
    animateGifs: Boolean,
    onFolderClick: ((collectionId: String, folderId: String) -> Unit)?,
) {
    NuvioShelfSection(
        title = collection.title,
        entries = collection.folders,
        modifier = modifier,
        headerHorizontalPadding = sectionPadding,
        rowContentPadding = PaddingValues(horizontal = sectionPadding),
        key = { folder -> "collection_${collection.id}_folder_${folder.id}" },
    ) { folder ->
        CollectionFolderCard(
            folder = folder,
            animateGifs = animateGifs,
            onClick = onFolderClick?.let { { it(collection.id, folder.id) } },
        )
    }
}

@Composable
private fun CollectionFolderCard(
    folder: CollectionFolder,
    modifier: Modifier = Modifier,
    animateGifs: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val posterCardStyle = rememberPosterCardStyleUiState()
    val isLandscapeMode = posterCardStyle.catalogLandscapeModeEnabled
    val shape = if (isLandscapeMode) PosterShape.Landscape else folder.posterShape
    val cardWidth: Dp
    val aspectRatio: Float

    when (shape) {
        PosterShape.Poster -> {
            cardWidth = posterCardStyle.widthDp.dp
            aspectRatio = 0.675f
        }
        PosterShape.Landscape -> {
            cardWidth = landscapePosterWidth(posterCardStyle.widthDp)
            aspectRatio = PosterLandscapeAspectRatio
        }
        PosterShape.Square -> {
            cardWidth = posterCardStyle.widthDp.dp
            aspectRatio = 1f
        }
    }

    Column(
        modifier = modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val shapeCorner = RoundedCornerShape(posterCardStyle.cornerRadiusDp.dp)
        val imageUrl = collectionFolderCardImageUrl(folder)
        val xperienceState by remember {
            XperienceSettings.ensureLoaded()
            XperienceSettings.state
        }.collectAsStateWithLifecycle()
        val dynamicPosters by produceState(
            initialValue = emptyList<String>(),
            key1 = folder.id,
            key2 = xperienceState.dynamicCollectionCovers,
            key3 = imageUrl,
        ) {
            value = if (xperienceState.dynamicCollectionCovers && imageUrl.isNullOrBlank()) {
                DynamicFolderCoverCache.postersFor(folder)
            } else {
                emptyList()
            }
        }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .nuvioCardDepth(
                    shape = shapeCorner,
                    surface = NuvioCardDepthSurface.Posters,
                ),
            shape = shapeCorner,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
            elevation = CardDefaults.cardElevation(
                defaultElevation = 2.dp,
            ),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    !imageUrl.isNullOrBlank() -> {
                        CollectionCardRemoteImage(
                            imageUrl = imageUrl,
                            contentDescription = folder.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            animateIfPossible = animateGifs &&
                                xperienceState.hubAnimationsEnabled &&
                                xperienceState.canvasCollectionsEnabled &&
                                isAnimatedCollectionFolderImage(folder, imageUrl) &&
                                LocalScreenActive.current,
                        )
                    }
                    xperienceState.dynamicCollectionCovers && dynamicPosters.isNotEmpty() -> {
                        DynamicPosterWallCover(
                            imageUrls = dynamicPosters,
                            title = folder.title,
                            style = xperienceState.dynamicCoverStyle,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    !folder.coverEmoji.isNullOrBlank() -> {
                        Text(
                            text = folder.coverEmoji,
                            fontSize = 36.sp,
                        )
                    }
                    else -> {
                        Text(
                            text = folder.title.take(2).uppercase(),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                if (onClick != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .posterCardClickable(onClick = onClick, onLongClick = null),
                    )
                }
            }
        }

        if (!folder.hideTitle) {
            Text(
                text = folder.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun collectionFolderCardImageUrl(folder: CollectionFolder): String? {
    return if (folder.mobileFocusGifEnabled) {
        firstNonBlank(folder.focusGifUrl, folder.coverImageUrl)
    } else {
        firstNonBlank(folder.coverImageUrl)
    }
}

private fun firstNonBlank(vararg candidates: String?): String? {
    return candidates.firstOrNull { !it.isNullOrBlank() }?.trim()
}

private fun isAnimatedCollectionFolderImage(
    folder: CollectionFolder,
    imageUrl: String,
): Boolean {
    val gifUrl = firstNonBlank(folder.focusGifUrl) ?: return false
    return folder.mobileFocusGifEnabled && imageUrl == gifUrl
}
