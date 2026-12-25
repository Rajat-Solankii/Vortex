package com.rajatsolankii.vortex.features.home.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SentimentVeryDissatisfied
import androidx.compose.material.icons.rounded.SportsMartialArts
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.home.HomeCatalogSection
import com.rajatsolankii.vortex.features.home.HomeContentMode
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.home.stableKey
import com.rajatsolankii.vortex.generated.resources.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

// ---- Mode switch --------------------------------------------------------------------------

@Composable
fun HomeModeSwitcher(
    mode: HomeContentMode,
    onModeSelected: (HomeContentMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
            .padding(4.dp),
    ) {
        HomeContentMode.entries.forEach { entry ->
            val active = entry == mode
            val bg by animateColorAsState(if (active) Color.White else Color.Transparent, label = "mode_bg")
            val fg by animateColorAsState(if (active) Color.Black else Color.White.copy(alpha = 0.78f), label = "mode_fg")
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(bg)
                    .clickable { onModeSelected(entry) }
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        when (entry) {
                            HomeContentMode.Movies -> Res.string.home_tab_movies
                            HomeContentMode.Series -> Res.string.home_tab_series
                            HomeContentMode.Anime -> Res.string.home_tab_anime
                            HomeContentMode.Manga -> Res.string.home_tab_manga
                        },
                    ),
                    color = fg,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

// ---- Shared bits --------------------------------------------------------------------------

@Composable
fun ShowcaseSectionHeader(
    title: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val colors = MaterialTheme.nuvio.colors
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }
    }
}

@Composable
fun RatingBadge(rating: String?, modifier: Modifier = Modifier) {
    val value = rating?.takeIf { it.isNotBlank() && it != "0" && it != "0.0" } ?: return
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Star, contentDescription = null, tint = Color(0xFFFFC53D), modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(3.dp))
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

internal fun officialLogoUrlFor(id: String, explicitLogo: String?): String? {
    explicitLogo?.takeIf(String::isNotBlank)?.let { return it }
    val base = id.trim().substringBefore(':').lowercase()
    return if (base.startsWith("tt") && base.length >= 4 && base.drop(2).all(Char::isDigit)) {
        "https://images.metahub.space/logo/medium/$base/img"
    } else {
        null
    }
}

/**
 * Renders the official transparent title logo PNG on top of artwork with a smooth fade-in,
 * falling back cleanly to bold white text when no logo exists or if loading fails.
 */
@Composable
internal fun OfficialLogoOrTitle(
    id: String,
    explicitLogo: String?,
    title: String,
    modifier: Modifier = Modifier,
    maxLogoWidth: Dp = 152.dp,
    maxLogoHeight: Dp = 44.dp,
    logoAlignment: Alignment = Alignment.BottomStart,
    textStyle: TextStyle = MaterialTheme.typography.titleSmall,
    maxLines: Int = 2,
    textColor: Color = Color.White,
    textAlign: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Unspecified,
) {
    val logoUrl = remember(id, explicitLogo) { officialLogoUrlFor(id, explicitLogo) }
    var loaded by remember(logoUrl) { mutableStateOf(false) }
    var failed by remember(logoUrl) { mutableStateOf(false) }
    val logoAlpha by animateFloatAsState(
        targetValue = if (loaded) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "artwork_logo_fade",
    )
    if (!logoUrl.isNullOrBlank() && !failed) {
        AsyncImage(
            model = logoUrl,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = logoAlignment,
            onSuccess = { loaded = true },
            onError = { failed = true },
            modifier = modifier
                .widthIn(max = maxLogoWidth)
                .heightIn(max = maxLogoHeight)
                .graphicsLayer { alpha = logoAlpha },
        )
    } else {
        Text(
            text = title,
            color = textColor,
            style = textStyle,
            fontWeight = FontWeight.Bold,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}

internal data class ArtworkMotionState(
    val scale: Float = 1f,
    val translationX: Float = 0f,
    val shineProgress: Float = -1f,
    val glowAlpha: Float = 0f,
    val shineAlpha: Float = 0f,
)

/**
 * Single shared frame clock so every visible artwork card (For You, Continue Watching,
 * Top 10, Featured, Genre tiles, Hub cards) animates in lockstep together instead of
 * drifting out of sync when scrolling new cards into view.
 */
private object ArtworkEffectClock {
    private val timeMs = androidx.compose.runtime.mutableLongStateOf(0L)
    private var activeConsumers = 0
    private var startMark: kotlin.time.TimeSource.Monotonic.ValueTimeMark? = null
    private var tickerJob: kotlinx.coroutines.Job? = null
    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate,
    )

    @Composable
    fun subscribe(enabled: Boolean): Long {
        if (!enabled) return 0L
        androidx.compose.runtime.DisposableEffect(Unit) {
            if (activeConsumers == 0) {
                val base = startMark ?: kotlin.time.TimeSource.Monotonic.markNow().also { startMark = it }
                tickerJob = scope.launch {
                    while (true) {
                        timeMs.longValue = base.elapsedNow().inWholeMilliseconds
                        delay(16L)
                    }
                }
            }
            activeConsumers += 1
            onDispose {
                activeConsumers = (activeConsumers - 1).coerceAtLeast(0)
                if (activeConsumers == 0) {
                    tickerJob?.cancel()
                    tickerJob = null
                }
            }
        }
        return timeMs.longValue
    }
}

/**
 * Shared GPU-only artwork motion helper driven by the user's Canvas artwork effect setting
 * (Diagonal Shine, Ken Burns Drift, Shine + Drift, Border Glow, or Static).
 * All cards share [ArtworkEffectClock] so diagonal shine sweeps and motion run in perfect sync.
 */
@Composable
internal fun rememberArtworkMotion(
    seedKey: String,
    enabled: Boolean,
    state: com.rajatsolankii.vortex.features.xperience.XperienceSettingsState,
): ArtworkMotionState {
    val effect = state.artworkEffect
    if (!enabled || effect == com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.STATIC) {
        return ArtworkMotionState()
    }
    val wantsShine = effect == com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.SHIMMER_SWEEP ||
        effect == com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.SHIMMER_AND_DRIFT
    val wantsDrift = effect == com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.KEN_BURNS ||
        effect == com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.SHIMMER_AND_DRIFT
    val wantsGlow = effect == com.rajatsolankii.vortex.features.xperience.XperienceArtworkEffect.PULSE_GLOW
    val speed = state.artworkEffectSpeed
    val intensity = state.artworkEffectIntensity
    val nowMs = ArtworkEffectClock.subscribe(enabled = true)

    val shineDur = speed.shimmerDurationMs.toLong().coerceAtLeast(1L)
    val driftDur = speed.driftDurationMs.toLong().coerceAtLeast(1L)
    val shinePhase = (nowMs % shineDur).toFloat() / shineDur.toFloat()
    val driftPhase = (nowMs % driftDur).toFloat() / driftDur.toFloat()
    val glowWave = (1f - kotlin.math.abs((shinePhase * 2f) - 1f)).coerceIn(0f, 1f)

    // Synchronized across all visible cards; active sweep occupies 0..0.52 of the cycle with a calm pause after.
    val shineProgress = if (wantsShine && shinePhase <= 0.52f) {
        shinePhase / 0.52f
    } else {
        -1f
    }
    val driftWave = kotlin.math.sin(driftPhase * 6.283185f)
    val scale = if (wantsDrift) 1.045f + 0.03f * driftWave else 1f
    val shiftX = if (wantsDrift) -5f * driftWave else 0f
    val glowAlpha = if (wantsGlow) intensity.glowAlpha * (0.35f + 0.65f * glowWave) else 0f
    return ArtworkMotionState(
        scale = scale,
        translationX = shiftX,
        shineProgress = shineProgress,
        glowAlpha = glowAlpha,
        shineAlpha = intensity.shineAlpha,
    )
}

/** Draws a diagonal glossy light beam sweeping smoothly from top-left to bottom-right. */
@Composable
internal fun ArtworkDiagonalShineOverlay(
    progress: Float,
    maxAlpha: Float,
    modifier: Modifier = Modifier,
) {
    if (progress < 0f || progress > 1f || maxAlpha <= 0f) return
    Box(
        modifier = modifier.drawWithContent {
            val w = size.width
            val h = size.height
            val bandW = (w * 0.42f).coerceAtLeast(36f)
            val startX = -bandW + progress * (w + bandW * 2.2f)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = maxAlpha * 0.42f),
                        Color.White.copy(alpha = maxAlpha),
                        Color.White.copy(alpha = maxAlpha * 0.42f),
                        Color.Transparent,
                    ),
                    start = androidx.compose.ui.geometry.Offset(startX, -h * 0.25f),
                    end = androidx.compose.ui.geometry.Offset(startX + bandW, h * 1.15f),
                ),
            )
        },
    )
}

@Composable
internal fun ArtworkTile(
    item: MetaPreview,
    modifier: Modifier,
    preferLandscape: Boolean = false,
    showTitle: Boolean = true,
    showRating: Boolean = false,
    titleStyle: TextStyle = MaterialTheme.typography.titleSmall,
    onClick: (MetaPreview) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    val shape = RoundedCornerShape(18.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val xperienceState by remember {
        com.rajatsolankii.vortex.features.xperience.XperienceSettings.ensureLoaded()
        com.rajatsolankii.vortex.features.xperience.XperienceSettings.state
    }.collectAsStateWithLifecycle()
    val animationsOn = xperienceState.hubAnimationsEnabled && xperienceState.canvasArtworkEnabled
    val scale by animateFloatAsState(
        targetValue = if (pressed && animationsOn) 0.95f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "artwork_tile_press",
    )
    val motion = rememberArtworkMotion(
        seedKey = item.id,
        enabled = animationsOn,
        state = xperienceState,
    )
    val image = if (preferLandscape) item.banner ?: item.landscapePoster ?: item.poster else item.poster ?: item.banner
    var imageLoaded by remember(image) { mutableStateOf(false) }
    val imageAlpha by animateFloatAsState(
        targetValue = if (imageLoaded || image.isNullOrBlank() || !animationsOn) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "artwork_tile_fade",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(colors.surfaceCard)
            .then(
                if (motion.glowAlpha > 0f) {
                    Modifier.border(1.5.dp, colors.accent.copy(alpha = motion.glowAlpha), shape)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) { onClick(item) },
    ) {
        AsyncImage(
            model = image,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            onSuccess = { imageLoaded = true },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = imageAlpha
                    scaleX = motion.scale
                    scaleY = motion.scale
                    translationX = motion.translationX
                },
        )
        ArtworkDiagonalShineOverlay(
            progress = motion.shineProgress,
            maxAlpha = motion.shineAlpha,
            modifier = Modifier.fillMaxSize(),
        )
        if (showTitle) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(0.42f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.86f))),
            )
            OfficialLogoOrTitle(
                id = item.id,
                explicitLogo = item.logo,
                title = item.name,
                maxLogoWidth = if (preferLandscape) 136.dp else 170.dp,
                maxLogoHeight = if (preferLandscape) 38.dp else 54.dp,
                textStyle = titleStyle,
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
            )
        }
        if (showRating) {
            RatingBadge(item.imdbRating, Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
    }
}

@Composable
fun ShowMoreButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.nuvio.colors
    Row(
        modifier = modifier
            .clip(CircleShape)
            .border(1.dp, colors.borderDefault, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(Res.string.home_show_more), color = colors.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

private fun MetaPreview.yearAndGenre(): String =
    listOfNotNull(releaseInfo?.take(4)?.takeIf { it.isNotBlank() }, genres.firstOrNull()?.uppercase())
        .joinToString(" · ")

// ---- For You mosaic -----------------------------------------------------------------------

/** One big tile with two stacked beside it, then a row of three. */
@Composable
fun HomeMosaicSection(
    section: HomeCatalogSection,
    sectionPadding: Dp,
    title: String,
    subtitle: String?,
    icon: ImageVector?,
    onPosterClick: (MetaPreview) -> Unit,
    onShowMore: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val items = section.items.distinctBy { it.stableKey() }
    if (items.size < 3) return
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = sectionPadding)) {
        ShowcaseSectionHeader(title = title, icon = icon, subtitle = subtitle)
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth().aspectRatio(1.28f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ArtworkTile(
                item = items[0],
                modifier = Modifier.weight(1.4f).fillMaxHeight(),
                titleStyle = MaterialTheme.typography.titleMedium,
                onClick = onPosterClick,
            )
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ArtworkTile(item = items[1], modifier = Modifier.weight(1f).fillMaxWidth(), preferLandscape = true, onClick = onPosterClick)
                ArtworkTile(item = items[2], modifier = Modifier.weight(1f).fillMaxWidth(), preferLandscape = true, onClick = onPosterClick)
            }
        }
        val rest = items.drop(3).take(3)
        if (rest.size == 3) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rest.forEach { item ->
                    ArtworkTile(
                        item = item,
                        modifier = Modifier.weight(1f).aspectRatio(2f / 3f),
                        showTitle = false,
                        showRating = true,
                        onClick = onPosterClick,
                    )
                }
            }
        }
        if (onShowMore != null) {
            Spacer(Modifier.height(14.dp))
            ShowMoreButton(onClick = onShowMore, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

// ---- Top 10 -------------------------------------------------------------------------------

/** A row of posters with a huge outlined rank numeral behind each one. */
@Composable
fun HomeTop10Section(
    section: HomeCatalogSection,
    sectionPadding: Dp,
    title: String,
    onPosterClick: (MetaPreview) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    val items = section.items.distinctBy { it.stableKey() }.take(10)
    if (items.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        ShowcaseSectionHeader(
            title = title,
            icon = Icons.Rounded.LocalFireDepartment,
            modifier = Modifier.padding(horizontal = sectionPadding),
        )
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(items, key = { _, item -> item.stableKey() }) { index, item ->
                val rank = index + 1
                val isDoubleDigit = rank >= 10
                Box(modifier = Modifier.width(if (isDoubleDigit) 242.dp else 188.dp).height(210.dp)) {
                    Text(
                        text = rank.toString(),
                        style = TextStyle(
                            fontSize = 118.sp,
                            fontWeight = FontWeight.Black,
                            drawStyle = Stroke(width = 5f),
                            letterSpacing = if (isDoubleDigit) (-8).sp else (-4).sp,
                        ),
                        color = colors.textSecondary.copy(alpha = 0.78f),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .offset(y = 14.dp),
                    )
                    Column(modifier = Modifier.align(Alignment.TopEnd).width(124.dp)) {
                        ArtworkTile(
                            item = item,
                            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                            showTitle = false,
                            showRating = true,
                            onClick = onPosterClick,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.yearAndGenre(),
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// ---- Featured wide cards ------------------------------------------------------------------

@Composable
fun HomeFeaturedSection(
    section: HomeCatalogSection,
    sectionPadding: Dp,
    title: String,
    icon: ImageVector?,
    onPosterClick: (MetaPreview) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = section.items.distinctBy { it.stableKey() }.take(12)
    if (items.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        ShowcaseSectionHeader(title = title, icon = icon, modifier = Modifier.padding(horizontal = sectionPadding))
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.stableKey() }) { item ->
                Box(
                    modifier = Modifier
                        .width(300.dp)
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(20.dp))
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
                            .background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))),
                    )
                    Column(modifier = Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                        Text(
                            item.name,
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = item.yearAndGenre()
                        if (meta.isNotBlank()) {
                            Text(meta, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium, letterSpacing = 1.sp)
                        }
                    }
                }
            }
        }
    }
}

// ---- Three-column grid --------------------------------------------------------------------

@Composable
fun HomeGridSection(
    section: HomeCatalogSection,
    sectionPadding: Dp,
    title: String,
    icon: ImageVector?,
    onPosterClick: (MetaPreview) -> Unit,
    onShowMore: (() -> Unit)?,
    modifier: Modifier = Modifier,
    rows: Int = 2,
) {
    val colors = MaterialTheme.nuvio.colors
    val items = section.items.distinctBy { it.stableKey() }.take(rows * 3)
    if (items.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = sectionPadding)) {
        ShowcaseSectionHeader(title = title, icon = icon)
        Spacer(Modifier.height(12.dp))
        items.chunked(3).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowItems.forEach { item ->
                    Column(modifier = Modifier.weight(1f)) {
                        ArtworkTile(
                            item = item,
                            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                            showTitle = false,
                            showRating = true,
                            onClick = onPosterClick,
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = item.yearAndGenre(),
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (onShowMore != null) {
            ShowMoreButton(onClick = onShowMore, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

// ---- Genre tiles --------------------------------------------------------------------------

/** Two rows of genre tiles that scroll sideways, each with a large faint icon in the corner. */
@Composable
fun HomeGenreTiles(
    genres: List<String>,
    sectionPadding: Dp,
    onGenreClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (genres.isEmpty()) return
    val columns = genres.chunked(2)
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = sectionPadding),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(columns, key = { it.joinToString("|") }) { pair ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { genre -> GenreTile(genre = genre, onClick = { onGenreClick(genre) }) }
            }
        }
    }
}

@Composable
fun GenreTile(
    genre: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(158.dp).height(78.dp),
    selected: Boolean = false,
) {
    val colors = MaterialTheme.nuvio.colors
    val tint = genreAccentColor(genre)
    val startAlpha = if (selected) 0.56f else 0.30f
    val endAlpha = if (selected) 0.24f else 0.09f
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "genre_tile_press",
    )
    val xperienceState by remember {
        com.rajatsolankii.vortex.features.xperience.XperienceSettings.ensureLoaded()
        com.rajatsolankii.vortex.features.xperience.XperienceSettings.state
    }.collectAsStateWithLifecycle()
    val tileMotion = rememberArtworkMotion(
        seedKey = "genre_$genre",
        enabled = xperienceState.hubAnimationsEnabled && xperienceState.canvasArtworkEnabled,
        state = xperienceState,
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceCard)
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = listOf(tint.copy(alpha = startAlpha), tint.copy(alpha = endAlpha)),
                ),
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = tint.copy(
                    alpha = if (selected) 0.92f else (0.36f + tileMotion.glowAlpha * 0.5f).coerceAtMost(1f),
                ),
                shape = RoundedCornerShape(18.dp),
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        ArtworkDiagonalShineOverlay(
            progress = tileMotion.shineProgress,
            maxAlpha = tileMotion.shineAlpha * 0.55f,
            modifier = Modifier.fillMaxSize(),
        )
        Icon(
            imageVector = genreIcon(genre),
            contentDescription = null,
            tint = tint.copy(alpha = if (selected) 0.72f else 0.50f),
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 10.dp, y = 12.dp).size(62.dp),
        )
        Text(
            text = genre,
            color = colors.textPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, end = 14.dp),
        )
    }
}

/** Genre chips over a poster row; the selected genre's titles load below. */
@Composable
fun GenreChipRow(
    genres: List<String>,
    selected: String?,
    sectionPadding: Dp,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    LazyRow(
        contentPadding = PaddingValues(horizontal = sectionPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(genres, key = { it }) { genre ->
            val active = genre == selected
            val tint = genreAccentColor(genre)
            val activeFg = if (isLightColor(tint)) Color(0xFF0E1015) else Color.White
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val chipScale by animateFloatAsState(
                targetValue = if (pressed) 0.92f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                label = "genre_chip_press",
            )
            val chipBg by animateColorAsState(
                targetValue = if (active) tint else tint.copy(alpha = 0.16f),
                animationSpec = tween(220),
                label = "genre_chip_bg",
            )
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = chipScale
                        scaleY = chipScale
                    }
                    .clip(CircleShape)
                    .background(chipBg)
                    .border(
                        width = 1.dp,
                        color = if (active) tint else tint.copy(alpha = 0.38f),
                        shape = CircleShape,
                    )
                    .clickable(interactionSource = interactionSource, indication = null) { onSelect(genre) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    genreIcon(genre),
                    contentDescription = null,
                    tint = if (active) activeFg else tint,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    genre,
                    color = if (active) activeFg else colors.textPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
fun PosterRatingRow(
    items: List<MetaPreview>,
    sectionPadding: Dp,
    onPosterClick: (MetaPreview) -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    LazyRow(
        contentPadding = PaddingValues(horizontal = sectionPadding),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items, key = { it.stableKey() }) { item ->
            Column(modifier = Modifier.width(126.dp)) {
                ArtworkTile(
                    item = item,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                    showTitle = true,
                    showRating = true,
                    onClick = onPosterClick,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    item.yearAndGenre(),
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

fun genreIcon(genre: String): ImageVector {
    val g = genre.lowercase()
    return when {
        "action" in g || "martial" in g -> Icons.Rounded.LocalFireDepartment
        "adventure" in g -> Icons.Rounded.Explore
        "anim" in g || "kids" in g || "family" in g -> Icons.Rounded.ChildCare
        "comedy" in g -> Icons.Rounded.EmojiEmotions
        "crime" in g || "politic" in g -> Icons.Rounded.Gavel
        "documentary" in g || "reality" in g -> Icons.Rounded.Visibility
        "drama" in g || "soap" in g -> Icons.Rounded.TheaterComedy
        "fantasy" in g || "magic" in g || "supernatural" in g -> Icons.Rounded.AutoAwesome
        "history" in g || "war" in g || "western" in g -> Icons.Rounded.History
        "horror" in g -> Icons.Rounded.SentimentVeryDissatisfied
        "music" in g -> Icons.Rounded.MusicNote
        "mystery" in g || "thriller" in g || "psycholog" in g -> Icons.Rounded.Psychology
        "romance" in g -> Icons.Rounded.Favorite
        "sci" in g || "mecha" in g -> Icons.Rounded.RocketLaunch
        "sport" in g -> Icons.Rounded.SportsMartialArts
        "slice" in g || "talk" in g -> Icons.Rounded.Public
        "movie" in g -> Icons.Rounded.Movie
        else -> Icons.Rounded.Category
    }
}

private val GENRE_FALLBACK_PALETTE = listOf(
    Color(0xFFE53935),
    Color(0xFF00ACC1),
    Color(0xFF8E24AA),
    Color(0xFF43A047),
    Color(0xFFFB8C00),
    Color(0xFF3949AB),
    Color(0xFFD81B60),
    Color(0xFF00897B),
)

/** Distinct, high-contrast accent color per genre for tiles and chips across Home and Discover. */
fun genreAccentColor(genre: String): Color {
    val g = genre.trim().lowercase()
    return when {
        "action" in g || "martial" in g -> Color(0xFFEF5350)
        "adventure" in g -> Color(0xFF26A69A)
        "anim" in g -> Color(0xFFFF7043)
        "biography" in g -> Color(0xFF26C6DA)
        "comedy" in g -> Color(0xFFFFA726)
        "crime" in g -> Color(0xFFD32F2F)
        "documentary" in g -> Color(0xFF8D6E63)
        "drama" in g -> Color(0xFF42A5F5)
        "family" in g || "kids" in g -> Color(0xFF66BB6A)
        "fantasy" in g || "magic" in g -> Color(0xFF7E57C2)
        "history" in g -> Color(0xFFA1887F)
        "horror" in g -> Color(0xFFC2185B)
        "mecha" in g -> Color(0xFF2979FF)
        "music" in g -> Color(0xFFAB47BC)
        "mystery" in g -> Color(0xFF5C6BC0)
        "psycholog" in g -> Color(0xFF9575CD)
        "reality" in g -> Color(0xFFEC407A)
        "romance" in g -> Color(0xFFF06292)
        "sci" in g -> Color(0xFF29B6F6)
        "slice" in g -> Color(0xFF4DB6AC)
        "sport" in g -> Color(0xFF00BFA5)
        "supernatural" in g -> Color(0xFFBA68C8)
        "thriller" in g -> Color(0xFF00897B)
        "war" in g -> Color(0xFF78909C)
        "western" in g -> Color(0xFFD84315)
        "talk" in g || "soap" in g -> Color(0xFF7CB342)
        else -> {
            val idx = (g.hashCode() and 0x7FFFFFFF) % GENRE_FALLBACK_PALETTE.size
            GENRE_FALLBACK_PALETTE[idx]
        }
    }
}

private fun isLightColor(c: Color): Boolean =
    (0.299f * c.red + 0.587f * c.green + 0.114f * c.blue) > 0.62f
