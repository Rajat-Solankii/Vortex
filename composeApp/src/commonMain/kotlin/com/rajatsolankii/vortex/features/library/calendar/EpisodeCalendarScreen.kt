package com.rajatsolankii.vortex.features.library.calendar

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.rajatsolankii.vortex.core.time.SimpleDate
import com.rajatsolankii.vortex.core.ui.NuvioLoadingIndicator
import com.rajatsolankii.vortex.core.ui.PlatformBackHandler
import com.rajatsolankii.vortex.core.ui.nuvio
import com.rajatsolankii.vortex.features.home.HomeContentMode
import com.rajatsolankii.vortex.features.home.HomeContentModeRepository
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.home.components.HomeModeSwitcher
import com.rajatsolankii.vortex.generated.resources.*
import org.jetbrains.compose.resources.stringResource

private val MONTH_NAMES = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)
private val SHORT_MONTH_NAMES = listOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)
private val WEEKDAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")

internal fun formatMovieReleaseLabel(releaseDate: SimpleDate, today: SimpleDate): String {
    val shortDate = "${SHORT_MONTH_NAMES[releaseDate.month - 1]} ${releaseDate.day}, ${releaseDate.year}"
    return when {
        releaseDate < today -> "Movie released · $shortDate"
        releaseDate == today -> "Releases today · $shortDate"
        else -> "Releases · $shortDate"
    }
}

internal fun selectFallbackMonthMovies(
    entries: List<CalendarEntry>,
    selected: SimpleDate,
    today: SimpleDate,
): Pair<String, List<CalendarEntry>>? {
    val sameMonth = entries.filter { it.date.year == selected.year && it.date.month == selected.month }
    if (sameMonth.isEmpty()) return null
    val monthName = MONTH_NAMES[selected.month - 1]
    val releasedUpToCutoff = sameMonth
        .filter { it.date <= minOf(selected, today) }
        .sortedWith(compareByDescending<CalendarEntry> { it.date }.thenBy { it.title })
    if (releasedUpToCutoff.isNotEmpty()) {
        return "Released in $monthName" to releasedUpToCutoff
    }
    val upcoming = sameMonth.sortedWith(compareBy<CalendarEntry> { it.date }.thenBy { it.title })
    return "Coming in $monthName" to upcoming
}

private sealed interface CalendarLoad {
    data object Loading : CalendarLoad
    data object Failed : CalendarLoad
    data class Ready(val entries: List<CalendarEntry>) : CalendarLoad
}

/**
 * Episode calendar: a week strip (or the full month) with dots on days that have something,
 * Explore / My List, and one card per episode. Follows the Home mode: Movies and Series show
 * TMDB titles only, Anime shows AniList's airing schedule only.
 */
@Composable
fun EpisodeCalendarScreen(
    onBack: () -> Unit,
    onItemClick: (MetaPreview) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    val mode by remember {
        HomeContentModeRepository.ensureLoaded()
        HomeContentModeRepository.mode
    }.collectAsStateWithLifecycle()
    val today = remember { EpisodeCalendarRepository.today() }
    var selectedDay by rememberSaveable { mutableStateOf(today.epochDay()) }
    var myListOnly by rememberSaveable { mutableStateOf(false) }
    var fullMonth by rememberSaveable { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    val selected = SimpleDate.fromEpochDay(selectedDay)

    PlatformBackHandler(enabled = true, onBack = onBack)

    // The range drawn in the strip: the Monday-start week, or the whole month.
    val rangeStart = if (fullMonth) {
        SimpleDate(selected.year, selected.month, 1).let { it.plusDays(-(it.isoDayOfWeek() - 1)) }
    } else {
        selected.plusDays(-(selected.isoDayOfWeek() - 1))
    }
    val rangeEnd = if (fullMonth) {
        SimpleDate(selected.year, selected.month, SimpleDate.daysInMonth(selected.year, selected.month))
            .let { it.plusDays(7 - it.isoDayOfWeek()) }
    } else {
        rangeStart.plusDays(6)
    }
    // Explore for Series uses daily TVMaze schedules; Movies load the full month (cached per year)
    // so dots appear across the strip and recently released movies can be shown when a day is empty.
    val isMovies = mode == HomeContentMode.Movies
    val perDay = mode == HomeContentMode.Series && !myListOnly
    val monthGridStart = SimpleDate(selected.year, selected.month, 1).let { it.plusDays(-(it.isoDayOfWeek() - 1)) }
    val monthGridEnd = SimpleDate(selected.year, selected.month, SimpleDate.daysInMonth(selected.year, selected.month))
        .let { it.plusDays(7 - it.isoDayOfWeek()) }
    val loadStart = when {
        perDay -> selected
        isMovies && !myListOnly -> minOf(rangeStart, monthGridStart)
        else -> rangeStart
    }
    val loadEnd = when {
        perDay -> selected
        isMovies && !myListOnly -> maxOf(rangeEnd, monthGridEnd)
        else -> rangeEnd
    }

    var load by remember { mutableStateOf<CalendarLoad>(CalendarLoad.Loading) }
    LaunchedEffect(mode, myListOnly, loadStart.epochDay(), loadEnd.epochDay(), refreshKey) {
        load = CalendarLoad.Loading
        load = runCatching { EpisodeCalendarRepository.entries(mode, myListOnly, loadStart, loadEnd) }
            .fold(onSuccess = { CalendarLoad.Ready(it) }, onFailure = { CalendarLoad.Failed })
    }
    val allEntries = (load as? CalendarLoad.Ready)?.entries.orEmpty()
    val daysWithEntries = if (perDay) emptySet() else allEntries.map { it.date.epochDay() }.toSet()
    val dayEntries = allEntries.filter { it.date == selected }
    val fallbackMovies = if (isMovies && !myListOnly && dayEntries.isEmpty()) {
        selectFallbackMonthMovies(allEntries, selected, today)
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(Res.string.action_back), tint = colors.textPrimary)
            }
            Text(
                stringResource(if (isMovies) Res.string.calendar_title_movies else Res.string.calendar_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            IconButton(onClick = {
                EpisodeCalendarRepository.clear()
                refreshKey++
            }) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(Res.string.calendar_refresh), tint = colors.textPrimary)
            }
        }

        HomeModeSwitcher(
            mode = mode,
            onModeSelected = HomeContentModeRepository::setMode,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { selectedDay = selected.plusDays(if (fullMonth) -SimpleDate.daysInMonth(selected.year, selected.month) else -7).epochDay() }) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = stringResource(Res.string.calendar_previous), tint = colors.textSecondary)
            }
            Row(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { fullMonth = !fullMonth }.padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${MONTH_NAMES[selected.month - 1]} ${selected.year}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                Icon(
                    if (fullMonth) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(Res.string.calendar_full_month),
                    tint = colors.textPrimary,
                )
            }
            IconButton(onClick = { selectedDay = selected.plusDays(if (fullMonth) SimpleDate.daysInMonth(selected.year, selected.month) else 7).epochDay() }) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = stringResource(Res.string.calendar_next), tint = colors.textSecondary)
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            WEEKDAY_LETTERS.forEach { letter ->
                Text(
                    letter,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textMuted,
                )
            }
        }
        val days = generateSequence(rangeStart) { it.plusDays(1) }.takeWhile { it <= rangeEnd }.toList()
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
                week.forEach { day ->
                    DayCell(
                        day = day,
                        selected = day == selected,
                        isToday = day == today,
                        inMonth = !fullMonth || day.month == selected.month,
                        hasEntries = day.epochDay() in daysWithEntries,
                        onClick = { selectedDay = day.epochDay() },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScopeChip(stringResource(Res.string.calendar_explore), !myListOnly) { myListOnly = false }
            Spacer(Modifier.width(8.dp))
            ScopeChip(stringResource(Res.string.calendar_my_list), myListOnly) { myListOnly = true }
            Spacer(Modifier.weight(1f))
            if (load is CalendarLoad.Ready) {
                val countLabel = if (isMovies) {
                    val count = if (dayEntries.isNotEmpty()) dayEntries.size else fallbackMovies?.second?.size ?: 0
                    if (count == 1) stringResource(Res.string.calendar_movie_count_one)
                    else stringResource(Res.string.calendar_movie_count, count)
                } else {
                    stringResource(Res.string.calendar_episode_count, dayEntries.size)
                }
                Text(
                    countLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val state = load) {
                CalendarLoad.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { NuvioLoadingIndicator() }
                CalendarLoad.Failed -> Text(
                    stringResource(Res.string.taste_load_failed),
                    color = colors.textSecondary,
                    modifier = Modifier.align(Alignment.Center),
                )
                is CalendarLoad.Ready -> if (dayEntries.isEmpty() && fallbackMovies == null) {
                    Text(
                        stringResource(
                            when {
                                myListOnly && isMovies -> Res.string.calendar_empty_my_list_movies
                                myListOnly -> Res.string.calendar_empty_my_list
                                isMovies -> Res.string.calendar_empty_movies
                                else -> Res.string.calendar_empty
                            },
                        ),
                        color = colors.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                } else if (dayEntries.isEmpty() && fallbackMovies != null) {
                    val (sectionHeading, movies) = fallbackMovies
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "movie-fallback-header") {
                            Column(modifier = Modifier.padding(bottom = 2.dp)) {
                                Text(
                                    text = "No movies released on ${SHORT_MONTH_NAMES[selected.month - 1]} ${selected.day}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = sectionHeading,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary,
                                )
                            }
                        }
                        items(movies, key = { "${it.preview.id}|${it.date}" }) { entry ->
                            CalendarEntryCard(
                                entry = entry,
                                isMovie = true,
                                today = today,
                                onClick = { onItemClick(entry.preview) },
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(dayEntries, key = { "${it.preview.id}|${it.season}|${it.episode}|${it.sortMinutes}" }) { entry ->
                            CalendarEntryCard(
                                entry = entry,
                                isMovie = isMovies || entry.preview.type == "movie",
                                today = today,
                                onClick = { onItemClick(entry.preview) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: SimpleDate,
    selected: Boolean,
    isToday: Boolean,
    inMonth: Boolean,
    hasEntries: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.nuvio.colors
    val bg by animateColorAsState(if (selected) colors.accent else Color.Transparent, label = "day_bg")
    Column(
        modifier = modifier
            .padding(horizontal = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            day.day.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (isToday || selected) FontWeight.ExtraBold else FontWeight.Medium,
            color = when {
                selected -> colors.onAccent
                !inMonth -> colors.textDisabled
                isToday -> colors.accent
                else -> colors.textPrimary
            },
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(
                    when {
                        !hasEntries -> Color.Transparent
                        selected -> colors.onAccent
                        else -> colors.accent
                    },
                ),
        )
    }
}

@Composable
private fun ScopeChip(label: String, active: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.nuvio.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) colors.accent else colors.surfaceCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(
            label,
            color = if (active) colors.onAccent else colors.textPrimary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun CalendarEntryCard(
    entry: CalendarEntry,
    isMovie: Boolean,
    today: SimpleDate,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.nuvio.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceCard)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = entry.poster,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.width(38.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val line = when {
                entry.season != null && entry.episode != null ->
                    "S${entry.season} E${entry.episode}" + (entry.time?.let { "  •  $it" } ?: "")
                entry.episode != null ->
                    "Episode ${entry.episode}" + (entry.time?.let { "  •  $it" } ?: "")
                isMovie -> formatMovieReleaseLabel(entry.date, today)
                else -> entry.time.orEmpty()
            }
            if (line.isNotBlank()) {
                Text(line, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            }
        }
    }
}
