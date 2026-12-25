package com.rajatsolankii.vortex.features.mood

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.imageLoader
import coil3.request.ImageRequest
import com.rajatsolankii.vortex.core.ui.LocalNuvioBottomNavigationOverlayPadding
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.nuvioBottomNavigationExtraVerticalPadding
import com.rajatsolankii.vortex.features.home.HomeContentModeRepository
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.home.components.HomeModeSwitcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private const val DecisionFraction = 0.28f
private const val MaxTiltDegrees = 13f
private const val FlingVelocity = 850f
private const val ThrowDistance = 1.45f
private const val UnderScale = 0.93f
private const val UnderTiltDegrees = -2.0f
private const val MinThrowSpeed = 1_450f
private const val LeanMs = 130
private const val LeanHoldMs = 110L
private const val CardAspect = 1.38f

private val CardSurface = Color(0xFF111115)
private val WatchAccent = Color(0xFF22C55E)
private val SkipAccent = Color(0xFFFF4D5A)
private val StarGold = Color(0xFFFBBF24)
private val CardHomeSpring = spring<Offset>(dampingRatio = 0.64f, stiffness = Spring.StiffnessMediumLow)

/**
 * AniLumos-inspired Pick / Mood Discovery swipe deck matching Vortex's glass aesthetic.
 *
 * - Reuses `HomeModeSwitcher` so `Movies | Series | Anime` never clips and matches Home.
 * - Uses a solid-bottom editorial card so metadata never clashes with baked-in poster logos.
 * - Renders an ambient blurred glow from the already-cached poster (zero extra data usage).
 * - Clears the floating navigation pill + system nav bar inset cleanly.
 */
@Composable
fun MoodDiscoveryScreen(
    shuffleRequests: Flow<Unit>,
    onPosterClick: ((MetaPreview) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state by MoodDiscoveryRepository.uiState.collectAsState()
    val homeMode by HomeContentModeRepository.mode.collectAsState()
    val scope = rememberCoroutineScope()
    val platformContext = LocalPlatformContext.current
    val bottomOverlayPadding = LocalNuvioBottomNavigationOverlayPadding.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Match FloatingNavigationBar height (track + extra padding + 8dp) plus a clean 16dp air gap.
    val bottomClearance = if (bottomOverlayPadding > 0.dp) {
        navBarInset + bottomOverlayPadding + nuvioBottomNavigationExtraVerticalPadding + 20.dp
    } else {
        16.dp
    }

    LaunchedEffect(homeMode) {
        HomeContentModeRepository.ensureLoaded()
        MoodDiscoveryRepository.syncWithHomeMode(homeMode)
    }

    LaunchedEffect(shuffleRequests) {
        shuffleRequests.collect {
            if (!state.isLoading) {
                MoodDiscoveryRepository.skip()
            }
        }
    }

    // Preload only the single card sitting right underneath — keeps mobile data minimal.
    LaunchedEffect(state.upNext?.poster) {
        val nextPoster = state.upNext?.poster ?: return@LaunchedEffect
        val request = ImageRequest.Builder(platformContext)
            .data(nextPoster)
            .build()
        platformContext.imageLoader.enqueue(request)
    }

    val swipe = remember(state.current?.id) { SwipeDeckState() }
    val onSkip: () -> Unit = { scope.launch { MoodDiscoveryRepository.skip() } }
    val onOpen: (MoodDiscoveryCard) -> Unit = { card ->
        onPosterClick?.invoke(card.toMetaPreview())
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Subtle ambient glow reusing the current card's cached poster (zero extra bandwidth).
        AnimatedContent(
            targetState = state.current?.poster,
            transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(420)) },
            label = "mood_ambient",
            modifier = Modifier.fillMaxSize(),
        ) { posterUrl ->
            if (!posterUrl.isNullOrBlank()) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(64.dp)
                            .alpha(0.28f),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.62f),
                                    0.45f to MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                                    1.0f to MaterialTheme.colorScheme.background,
                                ),
                            ),
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topInset + 8.dp, bottom = bottomClearance),
        ) {
            val isCompactLandscape = maxWidth > maxHeight && maxHeight < 600.dp
            val containerW = maxWidth
            val containerH = maxHeight
            if (isCompactLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val maxCardH = (containerH - 8.dp).coerceAtLeast(210.dp)
                        val maxCardW = min(containerW * 0.44f, maxCardH / CardAspect).coerceAtLeast(160.dp)
                        val cardH = min(maxCardH, maxCardW * CardAspect).coerceAtLeast(210.dp)
                        SwipeCardStack(
                            state = state,
                            swipe = swipe,
                            onSkip = onSkip,
                            onOpen = onOpen,
                            onRetry = { scope.launch { MoodDiscoveryRepository.retry() } },
                            modifier = Modifier.size(width = maxCardW, height = cardH),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HomeModeSwitcher(
                            mode = state.mode,
                            onModeSelected = { mode ->
                                if (mode != state.mode) {
                                    HomeContentModeRepository.setMode(mode)
                                }
                            },
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        ) {
                            state.sources.forEach { source ->
                                val selected = state.selectedSource.key == source.key
                                Surface(
                                    onClick = { scope.launch { MoodDiscoveryRepository.selectSource(source) } },
                                    shape = CircleShape,
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.08f),
                                    border = if (selected) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                                ) {
                                    Text(
                                        text = source.label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) Color.Black else Color.White.copy(alpha = 0.82f),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = buildAnnotatedString {
                                append("Swipe ")
                                withStyle(SpanStyle(color = SkipAccent, fontWeight = FontWeight.SemiBold)) {
                                    append("left to skip")
                                }
                                append("  ·  ")
                                withStyle(SpanStyle(color = WatchAccent, fontWeight = FontWeight.SemiBold)) {
                                    append(if (state.mode.isManga) "right to read" else "right to watch")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassActionButton(
                                icon = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo last skip",
                                iconTint = Color.White.copy(alpha = 0.85f),
                                containerColor = Color.White.copy(alpha = 0.09f),
                                borderColor = Color.White.copy(alpha = 0.14f),
                                enabled = state.canUndo && !state.isLoading,
                                sizeDp = 40,
                                onClick = { MoodDiscoveryRepository.undo() },
                            )
                            GlassActionButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = "Skip",
                                iconTint = SkipAccent,
                                containerColor = SkipAccent.copy(alpha = 0.14f),
                                borderColor = SkipAccent.copy(alpha = 0.42f),
                                enabled = state.current != null && !state.isLoading,
                                sizeDp = 48,
                                onClick = { scope.launch { swipe.leanAndThrow(-1, onSkip) } },
                            )
                            GlassActionButton(
                                icon = Icons.Rounded.PlayArrow,
                                contentDescription = if (state.mode.isManga) "Read" else "Watch",
                                iconTint = Color.Black,
                                containerColor = WatchAccent,
                                borderColor = WatchAccent,
                                enabled = state.current != null && !state.isLoading,
                                sizeDp = 48,
                                onClick = {
                                    val card = state.current ?: return@GlassActionButton
                                    scope.launch { swipe.leanAndThrow(1) { onOpen(card) } }
                                },
                            )
                            GlassActionButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "Shuffle",
                                iconTint = Color.White.copy(alpha = 0.85f),
                                containerColor = Color.White.copy(alpha = 0.09f),
                                borderColor = Color.White.copy(alpha = 0.14f),
                                enabled = !state.isLoading,
                                sizeDp = 40,
                                onClick = { scope.launch { MoodDiscoveryRepository.retry() } },
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Centered Vortex HomeModeSwitcher — matches Home 1:1 and never clips "Anime".
                    HomeModeSwitcher(
                        mode = state.mode,
                        onModeSelected = { mode ->
                            if (mode != state.mode) {
                                // Update the shared Home mode so Home, Search, and Pick all stay in sync.
                                HomeContentModeRepository.setMode(mode)
                            }
                        },
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Source / Mood chips with matching glass styling
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.sources.forEach { source ->
                            val selected = state.selectedSource.key == source.key
                            Surface(
                                onClick = { scope.launch { MoodDiscoveryRepository.selectSource(source) } },
                                shape = CircleShape,
                                color = if (selected) {
                                    Color.White
                                } else {
                                    Color.White.copy(alpha = 0.08f)
                                },
                                border = if (selected) null else BorderStroke(
                                    1.dp,
                                    Color.White.copy(alpha = 0.12f),
                                ),
                            ) {
                                Text(
                                    text = source.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) Color.Black else Color.White.copy(alpha = 0.82f),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Tactile swipe card stack
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val maxCardW = min(maxWidth, 356.dp)
                        val maxCardH = min(maxCardW * CardAspect, maxHeight).coerceAtLeast(220.dp)
                        val cardW = min(maxCardW, maxCardH / CardAspect).coerceAtLeast(180.dp)

                        SwipeCardStack(
                            state = state,
                            swipe = swipe,
                            onSkip = onSkip,
                            onOpen = onOpen,
                            onRetry = { scope.launch { MoodDiscoveryRepository.retry() } },
                            modifier = Modifier.size(width = cardW, height = maxCardH),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Color-coded swipe hint matching AniLumos
                    Text(
                        text = buildAnnotatedString {
                            append("Swipe ")
                            withStyle(SpanStyle(color = SkipAccent, fontWeight = FontWeight.SemiBold)) {
                                append("left to skip")
                            }
                            append("  ·  ")
                            withStyle(SpanStyle(color = WatchAccent, fontWeight = FontWeight.SemiBold)) {
                                append("right to watch")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Refined action controls clearly separated above the floating pill nav bar
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassActionButton(
                            icon = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = "Undo last skip",
                            iconTint = Color.White.copy(alpha = 0.85f),
                            containerColor = Color.White.copy(alpha = 0.09f),
                            borderColor = Color.White.copy(alpha = 0.14f),
                            enabled = state.canUndo && !state.isLoading,
                            sizeDp = 44,
                            onClick = { MoodDiscoveryRepository.undo() },
                        )
                        GlassActionButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "Skip",
                            iconTint = SkipAccent,
                            containerColor = SkipAccent.copy(alpha = 0.14f),
                            borderColor = SkipAccent.copy(alpha = 0.42f),
                            enabled = state.current != null && !state.isLoading,
                            sizeDp = 56,
                            onClick = { scope.launch { swipe.leanAndThrow(-1, onSkip) } },
                        )
                        GlassActionButton(
                            icon = Icons.Rounded.PlayArrow,
                            contentDescription = "Watch",
                            iconTint = Color.Black,
                            containerColor = WatchAccent,
                            borderColor = WatchAccent,
                            enabled = state.current != null && !state.isLoading,
                            sizeDp = 56,
                            onClick = {
                                val card = state.current ?: return@GlassActionButton
                                scope.launch { swipe.leanAndThrow(1) { onOpen(card) } }
                            },
                        )
                        GlassActionButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "Shuffle",
                            iconTint = Color.White.copy(alpha = 0.85f),
                            containerColor = Color.White.copy(alpha = 0.09f),
                            borderColor = Color.White.copy(alpha = 0.14f),
                            enabled = !state.isLoading,
                            sizeDp = 44,
                            onClick = { scope.launch { MoodDiscoveryRepository.retry() } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipeCardStack(
    state: MoodDiscoveryUiState,
    swipe: SwipeDeckState,
    onSkip: () -> Unit,
    onOpen: (MoodDiscoveryCard) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = state.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .onSizeChanged { swipe.size = it }
            .then(
                if (current == null) {
                    Modifier.pointerInput(state.errorMessage) {
                        detectTapGestures { if (state.errorMessage != null) onRetry() }
                    }
                } else {
                    Modifier
                        .pointerInput(current.id) {
                            val tracker = VelocityTracker()
                            detectDragGestures(
                                onDragStart = { down ->
                                    tracker.resetTracking()
                                    swipe.grabbedTop = down.y < size.height / 2f
                                },
                                onDragEnd = {
                                    val velocity = tracker.calculateVelocity()
                                    scope.launch {
                                        swipe.release(
                                            velocity = velocity,
                                            onSkip = onSkip,
                                            onOpen = { onOpen(current) },
                                        )
                                    }
                                },
                                onDragCancel = { scope.launch { swipe.home() } },
                            ) { change, amount ->
                                if (swipe.thrown) return@detectDragGestures
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val next = swipe.offset.value + amount
                                if (swipe.crossesDecision(next.x)) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                scope.launch { swipe.offset.snapTo(next) }
                            }
                        }
                        .pointerInput(current.id) {
                            detectTapGestures {
                                scope.launch { swipe.leanAndThrow(1) { onOpen(current) } }
                            }
                        }
                        .semantics {
                            contentDescription = current.title
                            customActions = listOf(
                                CustomAccessibilityAction("Watch") {
                                    scope.launch { swipe.leanAndThrow(1) { onOpen(current) } }
                                    true
                                },
                                CustomAccessibilityAction("Skip") {
                                    scope.launch { swipe.leanAndThrow(-1, onSkip) }
                                    true
                                },
                            )
                        }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (current == null) {
            EmptyOrLoadingCard(isLoading = state.isLoading, errorMessage = state.errorMessage)
            return@Box
        }

        // Physical deck peek underneath: slightly rotated, dropped down, and dimmed.
        state.upNext?.let { nextCard ->
            key(nextCard.id) {
                val appear = remember { Animatable(0f) }
                LaunchedEffect(Unit) { appear.animateTo(1f, tween(240)) }
                SuggestionCardFace(
                    card = nextCard,
                    swipeProgress = 0f,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val lift = abs(swipe.progress)
                            val s = UnderScale + (1f - UnderScale) * lift
                            scaleX = s
                            scaleY = s
                            rotationZ = UnderTiltDegrees * (1f - lift)
                            translationY = 12.dp.toPx() * (1f - lift)
                            alpha = appear.value * (0.68f + 0.32f * lift)
                        },
                )
            }
        }

        // Active top card
        SuggestionCardFace(
            card = current,
            swipeProgress = swipe.progress,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val o = swipe.offset.value
                    translationX = o.x
                    translationY = o.y
                    rotationZ = swipe.rotation
                },
        )
    }
}

/**
 * Editorial split-tone card: clean artwork on top with a soft fade into a solid dark info footer
 * below, preventing baked-in poster title logos from clashing with the card's crisp typography.
 */
@Composable
private fun SuggestionCardFace(
    card: MoodDiscoveryCard,
    swipeProgress: Float,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(CardSurface)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Upper artwork window (~68% of card height) — TopCenter crop avoids baked-in bottom logos.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.68f)
                    .background(Color(0xFF1A1A22)),
            ) {
                val imageUrl = card.poster ?: card.banner
                if (!imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = card.title,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Feather the bottom edge of the artwork seamlessly into CardSurface.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.55f to CardSurface.copy(alpha = 0.65f),
                                1.0f to CardSurface,
                            ),
                        ),
                )
                // Optional top-left rating badge for instant glanceability
                card.rating?.takeIf(String::isNotBlank)?.let { rating ->
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.62f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = StarGold,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = rating,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            // Solid dark metadata footer — crisp typography with zero artwork collision.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.32f)
                    .background(CardSurface)
                    .padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.Bottom),
            ) {
                if (card.nextAiringText != null) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = card.nextAiringText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Text(
                    text = card.title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 25.sp,
                    ),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                val metaParts = buildList {
                    card.year?.takeIf(String::isNotBlank)?.let(::add)
                    if (card.genres.isNotEmpty()) addAll(card.genres.take(2))
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString("  ·  "),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                card.description?.takeIf(String::isNotBlank)?.let { synopsis ->
                    Text(
                        text = synopsis,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Subtle green/red swipe wash
        val absProgress = abs(swipeProgress)
        if (absProgress > 0.04f) {
            val washColor = if (swipeProgress > 0f) WatchAccent else SkipAccent
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(washColor.copy(alpha = (absProgress * 0.22f).coerceAtMost(0.22f))),
            )
        }

        // Rubber-stamp WATCH / SKIP verdict
        if (swipeProgress > 0.08f) {
            SwipeStamp(
                text = "WATCH",
                color = WatchAccent,
                strength = ((swipeProgress - 0.08f) / 0.72f).coerceIn(0f, 1f),
                rotationDegrees = -14f,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(22.dp),
            )
        } else if (swipeProgress < -0.08f) {
            SwipeStamp(
                text = "SKIP",
                color = SkipAccent,
                strength = ((-swipeProgress - 0.08f) / 0.72f).coerceIn(0f, 1f),
                rotationDegrees = 14f,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(22.dp),
            )
        }
    }
}

@Composable
private fun SwipeStamp(
    text: String,
    color: Color,
    strength: Float,
    rotationDegrees: Float,
    modifier: Modifier = Modifier,
) {
    val scale = 1.2f - 0.2f * strength
    Box(
        modifier = modifier
            .graphicsLayer {
                alpha = strength
                rotationZ = rotationDegrees
                scaleX = scale
                scaleY = scale
            }
            .border(3.dp, color, RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = 2.5.sp,
            ),
        )
    }
}

@Composable
private fun EmptyOrLoadingCard(
    isLoading: Boolean,
    errorMessage: String?,
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(CardSurface)
            .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NuvioLoadingIndicator()
                Text(
                    text = "Finding your next watch…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
        } else {
            Text(
                text = errorMessage ?: "No suggestions available. Tap to retry.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun GlassActionButton(
    icon: ImageVector,
    contentDescription: String,
    iconTint: Color,
    containerColor: Color,
    borderColor: Color,
    enabled: Boolean,
    sizeDp: Int,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .size(sizeDp.dp)
            .alpha(if (enabled) 1f else 0.38f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size((sizeDp * 0.45f).dp),
            )
        }
    }
}

@Stable
private class SwipeDeckState {
    val offset = Animatable(Offset.Zero, Offset.VectorConverter)
    var size by mutableStateOf(IntSize.Zero)
    var grabbedTop = true
    var thrown = false
        private set
    private var decided = false

    private val width: Float get() = size.width.coerceAtLeast(1).toFloat()

    val progress: Float get() = (offset.value.x / (width * DecisionFraction)).coerceIn(-1f, 1f)
    val rotation: Float get() = offset.value.x / width * MaxTiltDegrees * if (grabbedTop) 1f else -1f

    fun crossesDecision(x: Float): Boolean {
        val now = abs(x) >= width * DecisionFraction
        if (now == decided) return false
        decided = now
        return true
    }

    suspend fun release(velocity: Velocity, onSkip: () -> Unit, onOpen: () -> Unit) {
        val x = offset.value.x
        val flung = abs(velocity.x) > FlingVelocity && sign(velocity.x) == sign(x) && abs(x) > width * 0.08f
        when {
            x >= width * DecisionFraction || (flung && x > 0) -> throwCard(1, velocity, onOpen)
            x <= -width * DecisionFraction || (flung && x < 0) -> throwCard(-1, velocity, onSkip)
            else -> home()
        }
    }

    suspend fun home() {
        decided = false
        offset.animateTo(Offset.Zero, CardHomeSpring)
    }

    suspend fun leanAndThrow(direction: Int, then: () -> Unit) {
        if (thrown) return
        grabbedTop = true
        offset.animateTo(Offset(direction * width * DecisionFraction, 0f), tween(LeanMs))
        delay(LeanHoldMs)
        throwCard(direction, Velocity(direction * MinThrowSpeed, 0f), then)
    }

    suspend fun throwCard(direction: Int, velocity: Velocity, then: () -> Unit) {
        if (thrown) return
        thrown = true
        val start = offset.value
        val targetX = direction * width * ThrowDistance
        val slope = when {
            abs(velocity.x) > 300f -> velocity.y / velocity.x
            abs(start.x) > 1f -> start.y / start.x
            else -> 0f
        }.coerceIn(-1.2f, 1.2f)
        val target = Offset(targetX, start.y + (targetX - start.x) * slope)
        val speed = maxOf(abs(velocity.x), MinThrowSpeed)
        val millis = (abs(targetX - start.x) / speed * 1000f).toInt().coerceIn(140, 340)
        offset.animateTo(target, tween(millis))
        then()
    }
}
