package com.rajatsolankii.vortex.features.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.NuvioInputField
import kotlinx.coroutines.delay

private const val MAX_VISIBLE_AVATARS = 48
private const val AVATAR_PAGE_SIZE = 12

/** Netflix/Crunchyroll style avatar chooser: anime characters and movie stars, searchable. */
@Composable
internal fun AvatarGallery(
    selectedImageUrl: String?,
    onAvatarSelected: (GalleryAvatar) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var categoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var avatars by remember { mutableStateOf<List<GalleryAvatar>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var visibleCount by rememberSaveable(query, categoryName) { mutableStateOf(AVATAR_PAGE_SIZE) }

    LaunchedEffect(query) {
        if (query.isNotBlank()) delay(400)
        isLoading = true
        avatars = AvatarGalleryRepository.load(query)
        isLoading = false
    }

    val category = categoryName?.let { name -> AvatarGalleryCategory.entries.firstOrNull { it.name == name } }
    val matching = avatars.filter { category == null || it.category == category }.take(MAX_VISIBLE_AVATARS)
    val visible = matching.take(visibleCount)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NuvioInputField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search characters or actors",
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GalleryChip("All", selected = category == null) { categoryName = null }
            GalleryChip("Anime", selected = category == AvatarGalleryCategory.ANIME) {
                categoryName = AvatarGalleryCategory.ANIME.name
            }
            GalleryChip("Movies & TV", selected = category == AvatarGalleryCategory.MOVIES) {
                categoryName = AvatarGalleryCategory.MOVIES.name
            }
        }

        when {
            isLoading && visible.isEmpty() -> Box(
                modifier = Modifier.fillMaxWidth().height(120.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
            visible.isEmpty() -> Text(
                text = if (query.isBlank()) "Couldn't load avatars. Check your connection." else "No avatars found for \"$query\".",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                AvatarGrid(visible, selectedImageUrl, onAvatarSelected)
                if (matching.size > visible.size) {
                    GalleryChip("Show more", selected = false) { visibleCount += AVATAR_PAGE_SIZE }
                }
            }
        }
    }
}

@Composable
private fun AvatarGrid(
    avatars: List<GalleryAvatar>,
    selectedImageUrl: String?,
    onAvatarSelected: (GalleryAvatar) -> Unit,
) {
    val spacing = 12.dp
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + spacing) / (76.dp + spacing)).toInt().coerceIn(3, 6)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            avatars.chunked(columns).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    row.forEach { avatar ->
                        GalleryAvatarItem(
                            avatar = avatar,
                            isSelected = avatar.imageUrl == selectedImageUrl,
                            onClick = { onAvatarSelected(avatar) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun GalleryAvatarItem(
    avatar: GalleryAvatar,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = if (isSelected) 3.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                ),
        ) {
            AsyncImage(
                model = avatar.imageUrl,
                contentDescription = avatar.name,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        }
        Text(
            text = avatar.name,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun GalleryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            )
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
