package com.rajatsolankii.vortex.features.taste

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.NuvioPrimaryButton
import com.rajatsolankii.vortex.core.ui.PlatformBackHandler
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.generated.resources.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

enum class TastePickerMode { Onboarding, Settings }

private sealed interface TasteGridState {
    data object Loading : TasteGridState
    data object Failed : TasteGridState
    data class Ready(val items: List<TasteCandidate>) : TasteGridState
}

/**
 * "Pick your taste": Movies / Series tabs, search, and a poster grid. The grid shows the
 * viewer's picks first, then titles like them, then well-known titles.
 */
@Composable
fun TastePickerScreen(
    mode: TastePickerMode,
    onDone: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    val taste by remember {
        TasteRepository.ensureLoaded()
        TasteRepository.taste
    }.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf("movie") }
    var query by rememberSaveable(tab) { mutableStateOf("") }
    var grid by remember(tab) { mutableStateOf<TasteGridState>(TasteGridState.Loading) }
    var retryKey by remember { mutableStateOf(0) }

    val movieCount = taste.picksOf("movie").size
    val seriesCount = taste.picksOf("series").size
    val animeCount = taste.picksOf("anime").size
    val mangaCount = taste.picksOf("manga").size
    val min = TasteRepository.MIN_PICKS_PER_TYPE
    val canContinue = movieCount >= min && seriesCount >= min
    val typePicks = taste.picksOf(tab)
    // Recompute suggestions after every few picks rather than every tap, so the grid stays put.
    val suggestionKey = typePicks.size / 2

    PlatformBackHandler(enabled = onBack != null) { onBack?.invoke() }

    LaunchedEffect(tab, query, suggestionKey, retryKey) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) delay(350)
        if (grid !is TasteGridState.Ready) grid = TasteGridState.Loading
        val result = runCatching {
            when (tab) {
                "manga" -> {
                    val items = if (trimmed.isNotEmpty()) {
                        com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend.discover(query = trimmed, perPage = 24).items
                    } else {
                        val picks = TasteRepository.snapshot().picksOf("manga")
                        val recs = if (picks.isNotEmpty()) {
                            com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend.tasteRecommendations(picks, 24)
                        } else {
                            emptyList()
                        }
                        val popular = com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend.discover(
                            order = com.rajatsolankii.vortex.features.manga.MangaOrder.POPULAR,
                            perPage = 24,
                        ).items
                        (recs + popular).distinctBy { it.stableId }
                    }
                    items.mapNotNull { m ->
                        val numericId = com.rajatsolankii.vortex.features.manga.MangaDiscoveryBackend.parseAnilistMangaId(m.stableId) ?: return@mapNotNull null
                        com.rajatsolankii.vortex.features.taste.TasteCandidate(
                            tmdbId = numericId,
                            type = "manga",
                            name = m.title,
                            poster = m.bestCover,
                            genreIds = emptyList(),
                            genres = m.genres,
                        )
                    }
                }
                "anime" -> {
                    if (trimmed.isNotEmpty()) {
                        TasteAnime.search(trimmed)
                    } else {
                        val picks = TasteRepository.snapshot().picksOf("anime")
                        val similar = if (picks.isNotEmpty()) TasteAnime.similarTo(picks).take(30) else emptyList()
                        (similar + TasteAnime.starterCandidates()).distinctBy { it.tmdbId }
                    }
                }
                else -> if (trimmed.isNotEmpty()) {
                    TasteTmdb.search(tab, trimmed)
                } else {
                    val picks = TasteRepository.snapshot().picksOf(tab)
                    val similar = if (picks.isNotEmpty()) TasteTmdb.similarTo(tab, picks).take(30) else emptyList()
                    similar + TasteTmdb.starterCandidates(tab)
                }
            }
        }
        grid = result.fold(
            onSuccess = { items ->
                if (items.isEmpty() && trimmed.isEmpty()) TasteGridState.Failed else TasteGridState.Ready(items)
            },
            onFailure = { TasteGridState.Failed },
        )
    }

    Column(modifier = modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(Res.string.action_back), tint = colors.textPrimary)
                }
            } else {
                Spacer(Modifier.size(16.dp))
            }
            Text(
                text = stringResource(if (mode == TastePickerMode.Settings) Res.string.taste_settings_title else Res.string.taste_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (mode == TastePickerMode.Onboarding) {
                TextButton(onClick = onDone) {
                    Text(stringResource(Res.string.taste_skip), color = colors.textMuted, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Text(
            text = stringResource(Res.string.taste_subtitle, min),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
        )

        TasteTabs(
            selected = tab,
            movieLabel = if (movieCount >= min) stringResource(Res.string.taste_tab_movies_done) else stringResource(Res.string.taste_tab_movies, movieCount, min),
            seriesLabel = if (seriesCount >= min) stringResource(Res.string.taste_tab_series_done) else stringResource(Res.string.taste_tab_series, seriesCount, min),
            animeLabel = if (animeCount >= min) stringResource(Res.string.taste_tab_anime_done, animeCount) else stringResource(Res.string.taste_tab_anime, animeCount),
            mangaLabel = if (mangaCount >= min) stringResource(Res.string.taste_tab_manga_done, mangaCount) else stringResource(Res.string.taste_tab_manga, mangaCount),
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )

        TasteSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(
                when (tab) {
                    "series" -> Res.string.taste_search_series
                    "anime" -> Res.string.taste_search_anime
                    "manga" -> Res.string.taste_search_manga
                    else -> Res.string.taste_search_movies
                },
            ),
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val gridColumns = if (maxWidth < 600.dp) GridCells.Fixed(3) else GridCells.Adaptive(minSize = 130.dp)
            when (val state = grid) {
                TasteGridState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    NuvioLoadingIndicator()
                }
                TasteGridState.Failed -> Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(Res.string.taste_load_failed), color = colors.textSecondary)
                    TextButton(onClick = { retryKey++ }) {
                        Text(stringResource(Res.string.action_retry), color = colors.accent)
                    }
                }
                is TasteGridState.Ready -> {
                    val showPicksFirst = query.isBlank()
                    val rest = state.items.filter { candidate ->
                        !showPicksFirst || typePicks.none { it.matches(candidate.type, candidate.tmdbId, candidate.imdbId) }
                    }
                    val gridState = rememberLazyGridState()
                    LazyVerticalGrid(
                        columns = gridColumns,
                        state = gridState,
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (showPicksFirst && typePicks.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "picks_header") {
                                SectionLabel(stringResource(Res.string.taste_your_picks))
                            }
                            items(typePicks.reversed(), key = { "pick_${it.type}_${it.stableKey()}" }) { pick ->
                                TastePosterCard(
                                    name = pick.name,
                                    poster = pick.poster,
                                    selected = true,
                                    onClick = { TasteRepository.togglePick(pick) },
                                )
                            }
                            item(span = { GridItemSpan(maxLineSpan) }, key = "more_header") {
                                SectionLabel(stringResource(Res.string.taste_more_like_this))
                            }
                        }
                        if (rest.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                                Text(
                                    stringResource(Res.string.taste_no_results),
                                    color = colors.textMuted,
                                    modifier = Modifier.padding(vertical = 32.dp),
                                )
                            }
                        }
                        items(rest, key = { "c_${it.type}_${it.stableKey()}" }) { candidate ->
                            TastePosterCard(
                                name = candidate.name,
                                poster = candidate.poster,
                                selected = typePicks.any { it.matches(candidate.type, candidate.tmdbId, candidate.imdbId) },
                                onClick = { TasteRepository.togglePick(candidate.toPick()) },
                            )
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            val label = when {
                mode == TastePickerMode.Settings -> stringResource(Res.string.taste_save)
                canContinue -> stringResource(Res.string.action_continue)
                else -> stringResource(Res.string.taste_pick_more, min)
            }
            NuvioPrimaryButton(
                text = label,
                enabled = mode == TastePickerMode.Settings || canContinue,
                onClick = onDone,
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.nuvio.colors.textSecondary,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun TasteTabs(
    selected: String,
    movieLabel: String,
    seriesLabel: String,
    animeLabel: String,
    mangaLabel: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.surfaceCard)
            .padding(4.dp),
    ) {
        listOf("movie" to movieLabel, "series" to seriesLabel, "anime" to animeLabel, "manga" to mangaLabel).forEach { (type, label) ->
            val active = type == selected
            val bg by animateColorAsState(if (active) colors.textPrimary else Color.Transparent, label = "taste_tab_bg")
            val fg by animateColorAsState(if (active) colors.background else colors.textSecondary, label = "taste_tab_fg")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable { onSelect(type) }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun TasteSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(colors.surfaceCard)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(26.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.textMuted)
        Spacer(Modifier.size(12.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, color = colors.textMuted, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = colors.textMuted)
            }
        }
    }
}

@Composable
private fun TastePosterCard(
    name: String,
    poster: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    val shape = RoundedCornerShape(14.dp)
    val scale by animateFloatAsState(if (selected) 0.95f else 1f, label = "taste_card_scale")
    val borderColor by animateColorAsState(if (selected) colors.accent else Color.Transparent, label = "taste_card_border")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(colors.surfaceCard)
            .border(2.5.dp, borderColor, shape)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = poster,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.85f),
                    ),
                ),
        )
        Text(
            text = name,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(16.dp))
            }
        }
    }
}
