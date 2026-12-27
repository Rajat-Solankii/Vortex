package com.rajatsolankii.vortex.features.xperience

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.LocalScreenActive
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.home.components.ArtworkEffectClock
import com.rajatsolankii.vortex.features.home.components.CollectionCardRemoteImage
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XperienceHubRowSection(
    title: String,
    cards: List<XperienceHubCard>,
    sectionPadding: Dp,
    onHubClick: (XperienceHubCard) -> Unit,
    modifier: Modifier = Modifier,
    animationsEnabled: Boolean = false,
    helperNote: String? = null,
    onHelperClick: (() -> Unit)? = null,
) {
    if (cards.isEmpty()) return
    val colors = MaterialTheme.nuvio.colors
    val rowState = rememberLazyListState()
    var showAllSheet by remember(title) { mutableStateOf(false) }
    val hasNonGifAnimatedCards = remember(cards, animationsEnabled) {
        animationsEnabled && cards.any { it.gifUrl.isNullOrBlank() && it.logoUrl.isNullOrBlank() }
    }
    // Single shared vsync clock read ONLY in graphicsLayer/drawWithContent (zero recompositions/sec).
    val clockState = ArtworkEffectClock.subscribeState(enabled = hasNonGifAnimatedCards)
    val screenActive = LocalScreenActive.current

    Column(modifier = modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showAllSheet = true }
                .padding(horizontal = sectionPadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceCard)
                    .clickable { showAllSheet = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "See all $title",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (!helperNote.isNullOrBlank()) {
            Text(
                text = helperNote,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = sectionPadding)
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .then(
                        if (onHelperClick != null) Modifier.clickable(onClick = onHelperClick)
                        else Modifier,
                    )
                    .padding(vertical = 2.dp),
            )
        }
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = sectionPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(
                cards,
                key = { _, card -> card.id },
                contentType = { _, _ -> "xperience_hub_card" },
            ) { idx, card ->
                XperienceHubTileCard(
                    card = card,
                    index = idx,
                    clockState = clockState,
                    rowState = rowState,
                    animationsEnabled = animationsEnabled,
                    animateGif = screenActive && !showAllSheet,
                    onClick = { onHubClick(card) },
                )
            }
        }
    }

    if (showAllSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAllSheet = false },
            sheetState = sheetState,
            containerColor = colors.background,
            contentColor = colors.textPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { showAllSheet = false }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = colors.textSecondary,
                        )
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
                ) {
                    gridItemsIndexed(
                        cards,
                        key = { _, card -> "sheet_${card.id}" },
                        contentType = { _, _ -> "xperience_hub_card" },
                    ) { idx, card ->
                        XperienceHubTileCard(
                            card = card,
                            index = idx,
                            clockState = clockState,
                            rowState = null,
                            animationsEnabled = animationsEnabled,
                            animateGif = screenActive,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                showAllSheet = false
                                onHubClick(card)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun XperienceHubTileCard(
    card: XperienceHubCard,
    index: Int,
    clockState: State<Long>,
    rowState: LazyListState?,
    animationsEnabled: Boolean,
    animateGif: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(220.dp),
) {
    val accent = remember(card.accentHex) { Color(card.accentHex) }
    val shape = remember { RoundedCornerShape(16.dp) }
    val cardBg = remember(accent) {
        Brush.linearGradient(colors = listOf(accent.copy(alpha = 0.85f), Color(0xFF0E1015)))
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && animationsEnabled) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "hub_card_press",
    )
    var imageLoaded by remember(card.backdropUrl) { mutableStateOf(false) }
    val imageAlpha by animateFloatAsState(
        targetValue = if (!animationsEnabled || imageLoaded || card.backdropUrl.isNullOrBlank()) 1f else 0f,
        animationSpec = tween(durationMillis = if (animationsEnabled) 420 else 0, easing = FastOutSlowInEasing),
        label = "hub_image_alpha",
    )
    val phaseOffset = index * 1.17f
    val borderBaseColor = remember(accent) { accent.compositeOverWhite(0.18f) }

    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(cardBg)
            .drawWithContent {
                drawContent()
                val glowAlpha = if (animationsEnabled) {
                    val phase = (clockState.value % 12_000L).toFloat() / 12_000f
                    val wave = sin(phase * 2f * PI.toFloat() + phaseOffset)
                    0.16f + 0.14f * ((wave + 1f) / 2f)
                } else {
                    0.12f
                }
                val r = 16.dp.toPx()
                drawRoundRect(
                    color = borderBaseColor.copy(alpha = glowAlpha),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        val playOfficialGif = animationsEnabled && !card.gifUrl.isNullOrBlank()
        val driftModifier = Modifier.graphicsLayer {
            alpha = imageAlpha
            if (animationsEnabled) {
                val phase = (clockState.value % 12_000L).toFloat() / 12_000f
                val wave = sin(phase * 2f * PI.toFloat() + phaseOffset)
                val scrollParallax = if (rowState != null) {
                    val info = rowState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                    if (info != null) {
                        val center = rowState.layoutInfo.viewportEndOffset / 2f
                        val itemCenter = info.offset + info.size / 2f
                        ((itemCenter - center) / center.coerceAtLeast(1f)).coerceIn(-1f, 1f)
                    } else {
                        0f
                    }
                } else {
                    0f
                }
                val s = 1.07f + 0.045f * wave
                scaleX = s
                scaleY = s
                translationX = (-10f * wave) + (-14f * scrollParallax)
            }
        }
        when {
            playOfficialGif -> {
                CollectionCardRemoteImage(
                    imageUrl = card.gifUrl.orEmpty(),
                    contentDescription = card.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    animateIfPossible = animateGif,
                )
            }
            !card.logoUrl.isNullOrBlank() -> {
                val radialBg = remember(accent) {
                    Brush.radialGradient(colors = listOf(accent.copy(alpha = 0.55f), Color(0xFF0E1015)))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(radialBg)
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 46.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (card.logoOnLightSurface) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = card.logoUrl,
                                contentDescription = card.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .widthIn(max = 140.dp)
                                    .height(34.dp),
                            )
                        }
                    } else {
                        AsyncImage(
                            model = card.logoUrl,
                            contentDescription = card.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    }
                }
            }
            !card.backdropUrl.isNullOrBlank() -> {
                if (!imageLoaded) {
                    XperienceShimmerBox(
                        phase = 0.5f,
                        accent = accent,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                AsyncImage(
                    model = card.backdropUrl,
                    contentDescription = card.title,
                    contentScale = ContentScale.Crop,
                    onSuccess = { imageLoaded = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .then(driftModifier),
                )
            }
            card.posterUrls.isNotEmpty() -> {
                DynamicPosterWallCover(
                    imageUrls = card.posterUrls,
                    title = card.title,
                    style = XperienceCoverStyle.COLLAGE,
                    accentColor = accent,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (animationsEnabled) {
                                val phase = (clockState.value % 12_000L).toFloat() / 12_000f
                                val wave = sin(phase * 2f * PI.toFloat() + phaseOffset)
                                val s = 1.07f + 0.045f * wave
                                scaleX = s
                                scaleY = s
                                translationX = -10f * wave
                            }
                        },
                )
            }
        }
        val showOverlayLabels = !(playOfficialGif && card.hasEmbeddedTitle)
        if (showOverlayLabels) {
            // Dark cinema vignette scrim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to accent.copy(alpha = 0.16f),
                            0.42f to Color.Black.copy(alpha = 0.22f),
                            1f to Color.Black.copy(alpha = 0.90f),
                        ),
                    ),
            )
            card.badgeText?.let { badge ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            letterSpacing = 1.sp,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                        color = Color.White,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = card.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun XperienceShimmerBox(
    phase: Float,
    modifier: Modifier = Modifier,
    accent: Color = Color(0xFF2B3040),
) {
    val startX = -300f + phase * 900f
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF14171F),
                    accent.copy(alpha = 0.26f),
                    Color(0xFF1E2230),
                    Color(0xFF14171F),
                ),
                start = Offset(startX, 0f),
                end = Offset(startX + 260f, 180f),
            ),
        ),
    )
}

private fun Color.compositeOverWhite(mix: Float): Color = Color(
    red = red + (1f - red) * mix,
    green = green + (1f - green) * mix,
    blue = blue + (1f - blue) * mix,
    alpha = alpha,
)

/**
 * Dynamic cover art built from actual poster URLs inside a collection or hub.
 * Supports a 2x2 Poster Wall Collage or a Duotone 2-panel Split.
 */
@Composable
fun DynamicPosterWallCover(
    imageUrls: List<String>,
    title: String,
    style: XperienceCoverStyle,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.nuvio.colors.accent,
) {
    val cleanUrls = imageUrls.filter { it.isNotBlank() }.distinct().take(4)
    if (cleanUrls.isEmpty()) {
        Box(
            modifier = modifier.background(
                Brush.linearGradient(listOf(accentColor.copy(alpha = 0.5f), Color(0xFF12141A))),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title.take(2).uppercase(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
            )
        }
        return
    }

    Box(modifier = modifier.background(Color(0xFF101218))) {
        if (style == XperienceCoverStyle.DUOTONE || cleanUrls.size == 1) {
            if (cleanUrls.size == 1) {
                AsyncImage(
                    model = cleanUrls[0],
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = cleanUrls[0],
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    Spacer(Modifier.width(1.5.dp).fillMaxHeight().background(Color.Black.copy(alpha = 0.6f)))
                    AsyncImage(
                        model = cleanUrls[1],
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.34f),
                                Color.Black.copy(alpha = 0.28f),
                            ),
                        ),
                    ),
            )
        } else {
            val tiles = List(4) { idx -> cleanUrls[idx % cleanUrls.size] }
            Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AsyncImage(
                        model = tiles[0],
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    Spacer(Modifier.width(1.5.dp).fillMaxHeight().background(Color.Black))
                    AsyncImage(
                        model = tiles[1],
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                Spacer(Modifier.height(1.5.dp).fillMaxWidth().background(Color.Black))
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AsyncImage(
                        model = tiles[2],
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    Spacer(Modifier.width(1.5.dp).fillMaxHeight().background(Color.Black))
                    AsyncImage(
                        model = tiles[3],
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}
