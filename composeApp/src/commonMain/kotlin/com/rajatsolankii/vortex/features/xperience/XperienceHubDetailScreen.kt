package com.rajatsolankii.vortex.features.xperience

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.PlatformBackHandler
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.home.components.ArtworkEffectClock
import com.rajatsolankii.vortex.features.home.components.LocalXperienceSettings
import com.rajatsolankii.vortex.features.home.components.artworkDiagonalShine
import com.rajatsolankii.vortex.features.home.components.artworkDriftLayer
import com.rajatsolankii.vortex.features.home.components.artworkPulseBorder
import com.rajatsolankii.vortex.features.home.components.officialLogoUrlFor
import com.rajatsolankii.vortex.features.tmdb.TmdbSettingsRepository
import com.rajatsolankii.vortex.features.watched.WatchedRepository
import com.rajatsolankii.vortex.features.watching.application.WatchingState
import kotlinx.coroutines.delay

@Composable
fun XperienceHubDetailScreen(
    hubId: String,
    fallbackTitle: String,
    onBack: () -> Unit,
    onItemClick: (MetaPreview) -> Unit,
    onOpenSourcesSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    val xperienceSettings by remember {
        XperienceSettings.ensureLoaded()
        XperienceSettings.state
    }.collectAsStateWithLifecycle()
    val tmdbState by remember { TmdbSettingsRepository.uiState }.collectAsStateWithLifecycle()
    val animationsEnabled = xperienceSettings.hubAnimationsEnabled
    val watchedUiState by remember {
        WatchedRepository.ensureLoaded()
        WatchedRepository.uiState
    }.collectAsStateWithLifecycle()
    val fullyWatchedSeriesKeys by WatchedRepository.fullyWatchedSeriesKeys.collectAsStateWithLifecycle()
    var detail by remember(hubId) { mutableStateOf<XperienceHubDetail?>(null) }
    var loading by remember(hubId) { mutableStateOf(true) }
    val listState = rememberLazyListState()

    // Only run shimmer animation while loading skeleton is actually visible (never while viewing loaded content).
    val shimmerPhase = if (animationsEnabled && loading && detail == null) {
        val transition = rememberInfiniteTransition(label = "hub_detail_shimmer")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "hub_detail_shimmer_phase",
        ).value
    } else {
        0.5f
    }

    PlatformBackHandler(enabled = true, onBack = onBack)

    LaunchedEffect(hubId, tmdbState.apiKey) {
        loading = true
        detail = XperienceHubRepository.loadHubDetail(hubId)
        loading = false
    }

    CompositionLocalProvider(LocalXperienceSettings provides xperienceSettings) {
    val cardClockState = ArtworkEffectClock.subscribeState(
        enabled = animationsEnabled && xperienceSettings.artworkEffect != XperienceArtworkEffect.STATIC,
    )
    Box(modifier = modifier.fillMaxSize().background(colors.background)) {
        val loaded = detail
        if (loading && loaded == null) {
            HubDetailLoadingSkeleton(
                title = fallbackTitle,
                shimmerPhase = shimmerPhase,
            )
        } else if (loaded == null) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = fallbackTitle.ifBlank { "Hub" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                Text(
                    text = "Could not load hub items right now.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
        } else {
            val accent = Color(loaded.accentHex)
            var heroLoaded by remember(loaded.backdropUrl) { mutableStateOf(false) }
            val heroAlpha by animateFloatAsState(
                targetValue = if (!animationsEnabled || heroLoaded || loaded.backdropUrl.isNullOrBlank()) 1f else 0f,
                animationSpec = tween(durationMillis = if (animationsEnabled) 500 else 0, easing = FastOutSlowInEasing),
                label = "hub_hero_fade",
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 36.dp),
            ) {
                item(key = "hub_hero") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp)
                            .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                            .background(
                                Brush.verticalGradient(listOf(accent.copy(alpha = 0.65f), colors.background)),
                            ),
                    ) {
                        if (!loaded.backdropUrl.isNullOrBlank()) {
                            if (!heroLoaded) {
                                XperienceShimmerBox(
                                    phase = 0.5f,
                                    accent = accent,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            AsyncImage(
                                model = loaded.backdropUrl,
                                contentDescription = loaded.title,
                                contentScale = ContentScale.Crop,
                                onSuccess = { heroLoaded = true },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val offsetPx = if (animationsEnabled && listState.firstVisibleItemIndex == 0) {
                                            listState.firstVisibleItemScrollOffset.toFloat()
                                        } else {
                                            0f
                                        }
                                        alpha = heroAlpha
                                        translationY = offsetPx * 0.42f
                                        val s = 1f + (offsetPx / 2400f).coerceIn(0f, 0.14f)
                                        scaleX = s
                                        scaleY = s
                                    },
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = 0.50f),
                                        0.52f to Color.Black.copy(alpha = 0.24f),
                                        1f to colors.background,
                                    ),
                                ),
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .graphicsLayer {
                                    val offsetPx = if (animationsEnabled && listState.firstVisibleItemIndex == 0) {
                                        listState.firstVisibleItemScrollOffset.toFloat()
                                    } else {
                                        0f
                                    }
                                    translationY = offsetPx * 0.16f
                                },
                        ) {
                            Text(
                                text = loaded.title,
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = loaded.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.82f),
                            )
                        }
                    }
                }

                if (loaded.isProviderHub && !loaded.isLiveTmdb && !loaded.usesAniListOnly) {
                    item(key = "hub_tmdb_notice") {
                        TmdbProviderNoticeBanner(
                            onAddKeyClick = onOpenSourcesSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                        )
                    }
                }

                if (loaded.rows.isEmpty()) {
                    item(key = "hub_empty_state") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = when {
                                    loaded.usesAniListOnly ->
                                        "No ${loaded.title} titles returned from AniList right now. Check your network connection and try again."
                                    loaded.isLiveTmdb ->
                                        "No ${loaded.title} titles returned from TMDB right now. Check your TMDB key or network connection."
                                    else ->
                                        "No titles available for ${loaded.title} right now."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }

                loaded.rows.forEachIndexed { rowIdx, row ->
                    item(key = "hub_row_${rowIdx}_${row.title}") {
                        var rowVisible by remember(loaded.id, rowIdx) { mutableStateOf(!animationsEnabled) }
                        LaunchedEffect(loaded.id, rowIdx, animationsEnabled) {
                            if (animationsEnabled) {
                                delay((rowIdx * 85L).coerceAtMost(340L))
                                rowVisible = true
                            }
                        }
                        AnimatedVisibility(
                            visible = rowVisible,
                            enter = fadeIn(tween(380, easing = FastOutSlowInEasing)) +
                                slideInVertically(tween(420, easing = FastOutSlowInEasing)) { it / 5 },
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = row.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = colors.textPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(colors.surfaceCard),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 18.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    itemsIndexed(
                                        row.items,
                                        key = { idx, item -> "${item.type}:${item.id}#$idx" },
                                        contentType = { _, _ -> "hub_landscape_card" },
                                    ) { idx, item ->
                                        val isWatched = WatchingState.isPosterWatched(
                                            watchedKeys = watchedUiState.watchedKeys,
                                            item = item,
                                            fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                                        )
                                        HubLandscapeCard(
                                            item = item,
                                            rank = if (row.showRankNumbers) idx + 1 else null,
                                            isWatched = isWatched,
                                            xperienceState = xperienceSettings,
                                            clockState = cardClockState,
                                            animationsEnabled = animationsEnabled,
                                            onClick = { onItemClick(item) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Translucent floating back button
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.56f))
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White,
                )
            }
        }
    }
    }
}

@Composable
private fun TmdbProviderNoticeBanner(
    onAddKeyClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceCard)
            .border(1.dp, colors.accent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(18.dp).padding(top = 1.dp),
            )
            Text(
                text = "Showing curated Cinemeta picks. Add your free TMDB API key in Settings → Sources for better live results in providers and genre discovery.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
        }
        if (onAddKeyClick != null) {
            TextButton(
                onClick = onAddKeyClick,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(
                    text = "Add TMDB API key",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.accent,
                )
            }
        }
    }
}

@Composable
private fun HubDetailLoadingSkeleton(
    title: String,
    shimmerPhase: Float,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth().height(290.dp)) {
            XperienceShimmerBox(phase = shimmerPhase, modifier = Modifier.fillMaxSize())
            if (title.isNotBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Black,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(18.dp),
                )
            }
        }
        repeat(3) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                        .width(180.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surfaceCard),
                )
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    repeat(2) {
                        XperienceShimmerBox(
                            phase = shimmerPhase,
                            modifier = Modifier
                                .width(204.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubLandscapeCard(
    item: MetaPreview,
    rank: Int?,
    isWatched: Boolean,
    xperienceState: XperienceSettingsState,
    clockState: State<Long>,
    animationsEnabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    val artworkUrl = item.banner?.takeIf(String::isNotBlank)
        ?: item.landscapePoster?.takeIf(String::isNotBlank)
        ?: item.poster
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animationsEnabled) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "hub_item_press",
    )
    var imageLoaded by remember(artworkUrl) { mutableStateOf(false) }
    val imageAlpha by animateFloatAsState(
        targetValue = if (!animationsEnabled || imageLoaded || artworkUrl.isNullOrBlank()) 1f else 0f,
        animationSpec = tween(durationMillis = if (animationsEnabled) 360 else 0, easing = FastOutSlowInEasing),
        label = "hub_item_fade",
    )
    val cardShape = remember { RoundedCornerShape(14.dp) }

    Column(
        modifier = Modifier
            .width(204.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(cardShape)
                .background(colors.surfaceCard)
                .artworkPulseBorder(
                    enabled = animationsEnabled,
                    state = xperienceState,
                    clockState = clockState,
                    color = colors.accent,
                    cornerRadius = 14.dp,
                )
                .artworkDiagonalShine(
                    enabled = animationsEnabled,
                    state = xperienceState,
                    clockState = clockState,
                ),
        ) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                onSuccess = { imageLoaded = true },
                modifier = Modifier
                    .fillMaxSize()
                    .artworkDriftLayer(
                        enabled = animationsEnabled,
                        state = xperienceState,
                        clockState = clockState,
                        imageAlpha = { imageAlpha },
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.32f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.72f),
                        ),
                    ),
            )
            // Official transparent title logo overlaid on the widescreen artwork
            val logoUrl = remember(item.id, item.logo) { officialLogoUrlFor(item.id, item.logo) }
            var logoLoaded by remember(logoUrl) { mutableStateOf(false) }
            var logoFailed by remember(logoUrl) { mutableStateOf(false) }
            if (!logoUrl.isNullOrBlank() && !logoFailed) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                    onSuccess = { logoLoaded = true },
                    onError = { logoFailed = true },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .widthIn(max = 148.dp)
                        .heightIn(max = 40.dp)
                        .graphicsLayer { alpha = if (logoLoaded) 1f else 0f },
                )
            }
            if (logoUrl.isNullOrBlank() || logoFailed) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            if (rank != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color.Black.copy(alpha = 0.76f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "#$rank",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                    )
                }
            }
            if (isWatched) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Watched",
                    tint = colors.accent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = listOfNotNull(item.releaseInfo?.take(4), item.imdbRating?.let { "★ $it" }).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
