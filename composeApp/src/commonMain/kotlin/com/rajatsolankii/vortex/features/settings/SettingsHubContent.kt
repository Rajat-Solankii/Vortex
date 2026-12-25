package com.rajatsolankii.vortex.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.profiles.AvatarRepository
import com.rajatsolankii.vortex.features.profiles.ProfileRepository
import com.rajatsolankii.vortex.features.profiles.profileAvatarImageUrl
import com.rajatsolankii.vortex.features.taste.TasteRepository
import com.rajatsolankii.vortex.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private data class HubTile(val page: SettingsPage, val title: StringResource)

private val HubTiles = listOf(
    HubTile(SettingsPage.Appearance, SettingsPage.Appearance.titleRes),
    HubTile(SettingsPage.Playback, Res.string.settings_root_playback_tile),
    HubTile(SettingsPage.PlaybackSubtitles, Res.string.settings_root_subtitles_tile),
    HubTile(SettingsPage.Sources, Res.string.settings_sources_title),
    HubTile(SettingsPage.Layout, SettingsPage.Layout.titleRes),
    HubTile(SettingsPage.Homescreen, SettingsPage.Homescreen.titleRes),
    HubTile(SettingsPage.Advanced, SettingsPage.Advanced.titleRes),
    HubTile(SettingsPage.About, SettingsPage.About.titleRes),
)

/**
 * The phone Settings home, laid out like Shuffler's profile tab: a profile card, quick rows for
 * taste, genre rows and sources, then every settings area as a two-column grid of tiles.
 */
internal fun LazyListScope.settingsHubContent(
    onPageClick: (SettingsPage) -> Unit,
    onSwitchProfileClick: (() -> Unit)?,
    onCollectionsClick: (() -> Unit)? = null,
) {
    item(key = "hub_profile") {
        HubProfileCard(
            onClick = { onPageClick(SettingsPage.Account) },
            onSwitchProfileClick = onSwitchProfileClick,
        )
    }
    item(key = "hub_rows") {
        val taste by remember { TasteRepository.ensureLoaded(); TasteRepository.taste }.collectAsStateWithLifecycle()
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HubRow(
                icon = SettingsPage.Taste.icon,
                title = stringResource(Res.string.taste_settings_title),
                subtitle = stringResource(
                    Res.string.taste_settings_summary,
                    taste.picksOf("movie").size,
                    taste.picksOf("series").size,
                    taste.picksOf("anime").size,
                ),
                onClick = { onPageClick(SettingsPage.Taste) },
            )
            HubRow(
                icon = SettingsPage.GenreRows.icon,
                title = stringResource(Res.string.genre_rows_title),
                subtitle = stringResource(Res.string.genre_rows_description),
                onClick = { onPageClick(SettingsPage.GenreRows) },
            )
            HubRow(
                icon = SettingsPage.Xperience.icon,
                title = stringResource(Res.string.settings_xperience_title),
                subtitle = stringResource(Res.string.settings_xperience_description),
                onClick = { onPageClick(SettingsPage.Xperience) },
            )
            if (onCollectionsClick != null) {
                HubRow(
                    icon = Icons.Default.CollectionsBookmark,
                    title = stringResource(Res.string.collections_header),
                    subtitle = stringResource(Res.string.settings_content_discovery_collections_description),
                    onClick = onCollectionsClick,
                )
            }
            HubRow(
                icon = SettingsPage.Account.icon,
                title = stringResource(SettingsPage.Account.titleRes),
                subtitle = stringResource(Res.string.compose_settings_root_account_description),
                onClick = { onPageClick(SettingsPage.Account) },
            )
        }
    }
    item(key = "hub_label") {
        Text(
            text = stringResource(Res.string.settings_root_settings_label).uppercase(),
            style = MaterialTheme.typography.labelLarge,
            letterSpacing = 1.5.sp,
            color = MaterialTheme.nuvio.colors.textMuted,
            modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 10.dp),
        )
    }
    HubTiles.chunked(2).forEachIndexed { index, pair ->
        item(key = "hub_tiles_$index") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { tile ->
                    HubTileCard(
                        icon = tile.page.icon,
                        title = stringResource(tile.title),
                        onClick = { onPageClick(tile.page) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    settingsFooterContent(isTablet = false)
}

@Composable
private fun HubProfileCard(onClick: () -> Unit, onSwitchProfileClick: (() -> Unit)?) {
    val colors = MaterialTheme.nuvio.colors
    val profileState by ProfileRepository.state.collectAsStateWithLifecycle()
    val avatars by AvatarRepository.avatars.collectAsStateWithLifecycle()
    val profile = profileState.activeProfile
    val name = profile?.name?.ifBlank { null } ?: "Vortex"
    val avatarColor = profile?.avatarColorHex?.let(::parseHexColor) ?: colors.accent
    val avatarItem = remember(profile?.avatarId, avatars) {
        profile?.avatarId?.let { id -> avatars.find { it.id == id } }
    }
    val avatarImageUrl = remember(profile?.avatarUrl, avatarItem) {
        profile?.let { profileAvatarImageUrl(it, avatarItem) }
    }
    val avatarBgColor = avatarItem?.bgColor?.let(::parseHexColor) ?: avatarColor
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    0f to colors.accent.copy(alpha = 0.32f),
                    1f to colors.surfaceCard,
                ),
            )
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .padding(20.dp),
    ) {
        Column {
            MemberBrandWordmark(height = 22.dp)
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(
                            if (avatarImageUrl != null) avatarBgColor else avatarColor.copy(alpha = 0.35f),
                        )
                        .border(2.dp, avatarColor, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (avatarImageUrl != null) {
                        AsyncImage(
                            model = avatarImageUrl,
                            contentDescription = name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                    } else {
                        Text(
                            text = name.take(1).uppercase(),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (onSwitchProfileClick != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.3f))
                                .clickable(onClick = onSwitchProfileClick)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(Res.string.settings_root_profile_switch),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                            )
                        }
                    }
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun HubRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val colors = MaterialTheme.nuvio.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.textMuted)
    }
}

@Composable
private fun HubTileCard(icon: ImageVector, title: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.nuvio.colors
    Box(
        modifier = modifier
            .height(104.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceCard)
            .clickable(onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent.copy(alpha = 0.18f),
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 12.dp, y = 14.dp).size(72.dp),
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp).size(24.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 14.dp, end = 28.dp),
        )
    }
}

private fun parseHexColor(hex: String): Color? {
    val clean = hex.removePrefix("#")
    val value = clean.toLongOrNull(16) ?: return null
    return when (clean.length) {
        6 -> Color(0xFF000000 or value)
        8 -> Color(value)
        else -> null
    }
}
