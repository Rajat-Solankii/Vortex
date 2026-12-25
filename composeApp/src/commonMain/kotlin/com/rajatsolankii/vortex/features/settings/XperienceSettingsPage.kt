package com.rajatsolankii.vortex.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.xperience.XperienceCoverStyle
import com.rajatsolankii.vortex.features.xperience.XperienceSettings
import com.rajatsolankii.vortex.features.xperience.XperienceShuffleMode

/**
 * Dedicated Settings -> Xperience features page. Every Xperience capability can be
 * toggled on or off independently per profile.
 */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.xperienceSettingsContent(isTablet: Boolean) {
    item(key = "xperience_watch_discovery") {
        val state by remember {
            XperienceSettings.ensureLoaded()
            XperienceSettings.state
        }.collectAsStateWithLifecycle()
        val colors = MaterialTheme.nuvio.colors
        SettingsSection(title = "Discovery & Watch History", isTablet = isTablet) {
            SettingsGroup(isTablet = isTablet) {
                SettingsSwitchRow(
                    title = "Hide watched titles",
                    description = "Hide movies, series, and anime you have already watched from Home and Discover.",
                    checked = state.hideWatched,
                    isTablet = isTablet,
                    onCheckedChange = XperienceSettings::setHideWatched,
                )
                SettingsGroupDivider(isTablet = isTablet)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Row shuffle mode",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = state.shuffleMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        XperienceShuffleMode.entries.forEach { mode ->
                            val selected = state.shuffleMode == mode
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.accent else colors.surfaceCard)
                                    .clickable { XperienceSettings.setShuffleMode(mode) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) colors.onAccent else colors.textPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    item(key = "xperience_hubs_covers") {
        val state by remember {
            XperienceSettings.ensureLoaded()
            XperienceSettings.state
        }.collectAsStateWithLifecycle()
        val colors = MaterialTheme.nuvio.colors
        SettingsSection(title = "Home Hubs & Dynamic Covers", isTablet = isTablet) {
            SettingsGroup(isTablet = isTablet) {
                SettingsSwitchRow(
                    title = "Streaming platforms row",
                    description = "Show Netflix, Apple TV+, Prime Video, Paramount+, Disney+, Max, and Hulu hubs with live Cinemeta data.",
                    checked = state.streamingHubsEnabled,
                    isTablet = isTablet,
                    onCheckedChange = XperienceSettings::setStreamingHubsEnabled,
                )
                SettingsGroupDivider(isTablet = isTablet)
                SettingsSwitchRow(
                    title = "Franchise & universe hubs",
                    description = "Show the Cinematic universe row (Marvel, DC, Star Wars, Wizarding World, and more) on Home.",
                    checked = state.franchiseHubsEnabled,
                    isTablet = isTablet,
                    onCheckedChange = XperienceSettings::setFranchiseHubsEnabled,
                )
                SettingsGroupDivider(isTablet = isTablet)
                SettingsSwitchRow(
                    title = "Animation & category hubs",
                    description = "Show Animation, Anime, Upcoming, Now Playing, and genre hub cards with multi-row pages.",
                    checked = state.categoryHubsEnabled,
                    isTablet = isTablet,
                    onCheckedChange = XperienceSettings::setCategoryHubsEnabled,
                )
                SettingsGroupDivider(isTablet = isTablet)
                SettingsSwitchRow(
                    title = "Canvas (animated clips)",
                    description = "Master switch for animated Canvas clips and artwork motion. Choose individual sections below.",
                    checked = state.hubAnimationsEnabled,
                    isTablet = isTablet,
                    onCheckedChange = XperienceSettings::setHubAnimationsEnabled,
                )
                if (state.hubAnimationsEnabled) {
                    SettingsGroupDivider(isTablet = isTablet)
                    SettingsSwitchRow(
                        title = "Canvas · Streaming platforms",
                        description = "Play official animated brand clips on Netflix, Prime Video, Disney+, Crunchyroll, and more.",
                        checked = state.canvasProvidersEnabled,
                        isTablet = isTablet,
                        onCheckedChange = XperienceSettings::setCanvasProvidersEnabled,
                    )
                    SettingsGroupDivider(isTablet = isTablet)
                    SettingsSwitchRow(
                        title = "Canvas · Cinematic universes",
                        description = "Play official intro clips on Marvel, DC, Star Wars, and subtle motion on universe hubs.",
                        checked = state.canvasUniversesEnabled,
                        isTablet = isTablet,
                        onCheckedChange = XperienceSettings::setCanvasUniversesEnabled,
                    )
                    SettingsGroupDivider(isTablet = isTablet)
                    SettingsSwitchRow(
                        title = "Canvas · Discover & Anime hubs",
                        description = "Play looping clips on Animation, Anime, Upcoming, Now Playing, Sci-Fi, Action, and Horror hubs.",
                        checked = state.canvasCategoriesEnabled,
                        isTablet = isTablet,
                        onCheckedChange = XperienceSettings::setCanvasCategoriesEnabled,
                    )
                    SettingsGroupDivider(isTablet = isTablet)
                    SettingsSwitchRow(
                        title = "Canvas · Continue Watching",
                        description = "Subtle cinematic artwork motion and smooth fade-in on Continue Watching cards.",
                        checked = state.canvasContinueWatchingEnabled,
                        isTablet = isTablet,
                        onCheckedChange = XperienceSettings::setCanvasContinueWatchingEnabled,
                    )
                    SettingsGroupDivider(isTablet = isTablet)
                    SettingsSwitchRow(
                        title = "Canvas · For You & Artwork",
                        description = "Subtle motion, fade-in, and bouncy spring press on For You, Top 10, Featured, and grid artworks.",
                        checked = state.canvasArtworkEnabled,
                        isTablet = isTablet,
                        onCheckedChange = XperienceSettings::setCanvasArtworkEnabled,
                    )
                    SettingsGroupDivider(isTablet = isTablet)
                    SettingsSwitchRow(
                        title = "Canvas · Collections",
                        description = "Animate GIF covers inside custom collection folder rows.",
                        checked = state.canvasCollectionsEnabled,
                        isTablet = isTablet,
                        onCheckedChange = XperienceSettings::setCanvasCollectionsEnabled,
                    )
                    SettingsGroupDivider(isTablet = isTablet)
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Artwork effect",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = state.artworkEffect.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.entries.forEach { effect ->
                                val selected = state.artworkEffect == effect
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) colors.accent else colors.surfaceCard)
                                        .clickable { XperienceSettings.setArtworkEffect(effect) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = effect.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) colors.onAccent else colors.textPrimary,
                                    )
                                }
                            }
                        }
                        if (state.artworkEffect != com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.STATIC) {
                            Text(
                                text = "Effect speed",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.rajatsolankii.vortex.features.xperience.XperienceEffectSpeed.entries.forEach { speed ->
                                    val selected = state.artworkEffectSpeed == speed
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) colors.accent else colors.surfaceCard)
                                            .clickable { XperienceSettings.setArtworkEffectSpeed(speed) }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = speed.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) colors.onAccent else colors.textPrimary,
                                        )
                                    }
                                }
                            }
                        }
                        if (
                            state.artworkEffect == com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.SHIMMER_SWEEP ||
                            state.artworkEffect == com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.SHIMMER_AND_DRIFT ||
                            state.artworkEffect == com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.PULSE_GLOW
                        ) {
                            Text(
                                text = "Shine / glow intensity",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.rajatsolankii.vortex.features.xperience.XperienceEffectIntensity.entries.forEach { intensity ->
                                    val selected = state.artworkEffectIntensity == intensity
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) colors.accent else colors.surfaceCard)
                                            .clickable { XperienceSettings.setArtworkEffectIntensity(intensity) }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = intensity.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) colors.onAccent else colors.textPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                SettingsGroupDivider(isTablet = isTablet)
                SettingsSwitchRow(
                    title = "Dynamic collection covers",
                    description = "Auto-generate Poster Wall or Duotone artwork for collection folders without a custom image.",
                    checked = state.dynamicCollectionCovers,
                    isTablet = isTablet,
                    onCheckedChange = XperienceSettings::setDynamicCollectionCovers,
                )
                if (state.dynamicCollectionCovers) {
                    SettingsGroupDivider(isTablet = isTablet)
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Dynamic cover style",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            XperienceCoverStyle.entries.forEach { style ->
                                val selected = state.dynamicCoverStyle == style
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) colors.accent else colors.surfaceCard)
                                        .clickable { XperienceSettings.setDynamicCoverStyle(style) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = style.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) colors.onAccent else colors.textPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    item(key = "xperience_filters") {
        val state by remember {
            XperienceSettings.ensureLoaded()
            XperienceSettings.state
        }.collectAsStateWithLifecycle()
        val colors = MaterialTheme.nuvio.colors
        SettingsSection(title = "Home & Discover Filters", isTablet = isTablet) {
            SettingsGroup(isTablet = isTablet) {
                SettingsSwitchRow(
                    title = "Hide unreleased titles",
                    description = "Hide upcoming or future-dated movies, series, and anime from Home and Discover rows.",
                    checked = state.hideUnreleased,
                    isTablet = isTablet,
                    onCheckedChange = XperienceSettings::setHideUnreleased,
                )
                SettingsGroupDivider(isTablet = isTablet)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Minimum rating",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = if (state.minRating > 0.0) {
                            "Only show titles rated ${state.minRating}+ (unrated titles stay hidden while active)."
                        } else {
                            "Show all titles regardless of rating."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        XperienceSettings.RATING_OPTIONS.forEach { (value, label) ->
                            val selected = kotlin.math.abs(state.minRating - value) < 0.01
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.accent else colors.surfaceCard)
                                    .clickable { XperienceSettings.setMinRating(value) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) colors.onAccent else colors.textPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    item(key = "xperience_regions") {
        val state by remember {
            XperienceSettings.ensureLoaded()
            XperienceSettings.state
        }.collectAsStateWithLifecycle()
        SettingsSection(title = "Exclude Languages & Regions", isTablet = isTablet) {
            SettingsGroup(isTablet = isTablet) {
                XperienceSettings.REGION_OPTIONS.forEachIndexed { idx, (key, label) ->
                    if (idx > 0) SettingsGroupDivider(isTablet = isTablet)
                    SettingsSwitchRow(
                        title = "Hide $label",
                        description = "Filter out titles tagged as $label on Home and Discover rows.",
                        checked = key in state.excludedRegions,
                        isTablet = isTablet,
                        onCheckedChange = { excluded -> XperienceSettings.setRegionExcluded(key, excluded) },
                    )
                }
            }
        }
    }

    item(key = "xperience_reset") {
        val colors = MaterialTheme.nuvio.colors
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTablet) 24.dp else 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = XperienceSettings::resetDefaults) {
                Text(
                    text = "Reset Xperience features to defaults",
                    color = colors.accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
