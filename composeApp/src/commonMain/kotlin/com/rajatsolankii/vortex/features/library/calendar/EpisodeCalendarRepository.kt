package com.rajatsolankii.vortex.features.library.calendar

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.core.time.SimpleDate
import com.rajatsolankii.vortex.features.home.HomeContentMode
import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.library.LibraryItem
import com.rajatsolankii.vortex.features.library.LibraryRepository
import com.rajatsolankii.vortex.features.tmdb.TmdbService
import com.rajatsolankii.vortex.features.vortex.AnilumosAnimeBackend
import com.rajatsolankii.vortex.features.vortex.VortexApi
import com.rajatsolankii.vortex.features.vortex.VortexBuiltinAddon
import com.rajatsolankii.vortex.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** One entry on the calendar: an episode airing, or a movie coming out. */
data class CalendarEntry(
    val date: SimpleDate,
    val title: String,
    val poster: String?,
    val season: Int?,
    val episode: Int?,
    /** Local time of day as "7:30 PM", when known (AniList gives exact times). */
    val time: String?,
    val sortMinutes: Int,
    val preview: MetaPreview,
)

/**
 * Data for the episode calendar. Movies and Series come from TMDB; Anime comes from AniList's
 * airing schedule, called straight from the device. "Explore" is everything; "My List" is only
 * titles in the viewer's library.
 */
object EpisodeCalendarRepository {
    private val log = Logger.withTag("EpisodeCalendar")
    private val lock = Mutex()
    private val cache = HashMap<String, List<CalendarEntry>>()
    private val seasonCache = HashMap<String, List<JsonObject>>()

    /** Minutes the phone's clock is ahead of UTC. */
    fun utcOffsetMinutes(): Int {
        val today = CurrentDateProvider.todayIsoDate()
        val localStart = CurrentDateProvider.localStartOfDayEpochMs(today) ?: return 0
        val utcStart = (SimpleDate.parseIso(today) ?: return 0).epochDay() * 86_400_000L
        return ((utcStart - localStart) / 60_000L).toInt()
    }

    fun today(): SimpleDate = SimpleDate.parseIso(CurrentDateProvider.todayIsoDate())
        ?: com.rajatsolankii.vortex.core.time.CalendarMath.today()

    fun clear() {
        cache.clear()
    }

    /** Entries between [start] and [end] inclusive, for [mode] and scope. */
    suspend fun entries(
        mode: HomeContentMode,
        myListOnly: Boolean,
        start: SimpleDate,
        end: SimpleDate,
    ): List<CalendarEntry> {
        val key = "${mode.key}|$myListOnly|${start.isoString()}|${end.isoString()}"
        lock.withLock { cache[key] }?.let { return it }
        val result = runCatching {
            when {
                mode.isAnime -> animeEntries(myListOnly, start, end)
                myListOnly -> libraryEntries(mode, start, end)
                else -> exploreEntries(mode, start, end)
            }
        }.onFailure { log.w { "Calendar load failed: ${it.message}" } }.getOrThrow()
        val sorted = result.sortedWith(compareBy<CalendarEntry> { it.date }.thenBy { it.sortMinutes })
        lock.withLock { cache[key] = sorted }
        return sorted
    }

    // ---- AniList ------------------------------------------------------------------------

    private suspend fun animeEntries(myListOnly: Boolean, start: SimpleDate, end: SimpleDate): List<CalendarEntry> {
        val offset = utcOffsetMinutes()
        val startSec = (start.epochDay() * 86_400L) - offset * 60L
        val endSec = ((end.epochDay() + 1) * 86_400L) - offset * 60L
        val libraryIds = if (myListOnly) libraryAnilistIds() else null
        if (libraryIds != null && libraryIds.isEmpty()) return emptyList()
        val gql = """
            query (${'$'}page: Int, ${'$'}start: Int, ${'$'}end: Int, ${'$'}ids: [Int]) {
              Page(page: ${'$'}page, perPage: 50) {
                pageInfo { hasNextPage }
                airingSchedules(airingAt_greater: ${'$'}start, airingAt_lesser: ${'$'}end, mediaId_in: ${'$'}ids, sort: TIME) {
                  airingAt
                  episode
                  media { id isAdult format episodes title { english userPreferred romaji } coverImage { large } }
                }
              }
            }
        """.trimIndent()
        val entries = mutableListOf<CalendarEntry>()
        var page = 1
        while (page <= 8) {
            val variables = buildJsonObject {
                put("page", page)
                put("start", startSec)
                put("end", endSec)
                if (libraryIds != null) put("ids", kotlinx.serialization.json.JsonArray(libraryIds.map { JsonPrimitive(it) }))
            }
            val root = AnilumosAnimeBackend.postAniList(gql, variables) ?: break
            val pageObj = (root["data"] as? JsonObject)?.get("Page") as? JsonObject ?: break
            (pageObj["airingSchedules"] as? JsonArray).orEmpty().forEach { element ->
                val schedule = element as? JsonObject ?: return@forEach
                val media = schedule["media"] as? JsonObject ?: return@forEach
                if ((media["isAdult"] as? JsonPrimitive)?.contentOrNull == "true") return@forEach
                val id = media.int("id") ?: return@forEach
                val airingAt = (schedule["airingAt"] as? JsonPrimitive)?.longOrNull ?: return@forEach
                val localMinutesTotal = airingAt / 60 + offset
                val date = SimpleDate.fromEpochDay(localMinutesTotal.floorDiv(1440L))
                val minuteOfDay = localMinutesTotal.mod(1440L).toInt()
                val title = media["title"] as? JsonObject
                val name = title?.str("english") ?: title?.str("userPreferred") ?: title?.str("romaji") ?: return@forEach
                val poster = (media["coverImage"] as? JsonObject)?.str("large")
                val format = media.str("format")?.uppercase()
                val type = if (format == "MOVIE" && (media.int("episodes") ?: 1) <= 1) "movie" else "series"
                entries += CalendarEntry(
                    date = date,
                    title = name,
                    poster = poster,
                    season = null,
                    episode = schedule.int("episode"),
                    time = formatTime(minuteOfDay),
                    sortMinutes = minuteOfDay,
                    preview = MetaPreview(id = "anilist:$id", type = type, name = name, poster = poster),
                )
            }
            val hasNext = (pageObj["pageInfo"] as? JsonObject)?.get("hasNextPage")?.let { (it as? JsonPrimitive)?.contentOrNull } == "true"
            if (!hasNext) break
            page++
        }
        return entries
    }

    private fun libraryAnilistIds(): List<Int> =
        LibraryRepository.uiState.value.items.mapNotNull { AnilumosAnimeBackend.parseAnilistId(it.id) }.distinct()

    // ---- TMDB: everything airing --------------------------------------------------------

    private suspend fun exploreEntries(mode: HomeContentMode, start: SimpleDate, end: SimpleDate): List<CalendarEntry> {
        val isSeries = mode == HomeContentMode.Series
        val days = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.toList()
        return coroutineScope {
            days.map { day ->
                async {
                    val query = buildMap {
                        put("sort_by", "popularity.desc")
                        put("page", "1")
                        put("include_adult", "false")
                        if (isSeries) {
                            put("air_date.gte", day.isoString())
                            put("air_date.lte", day.isoString())
                            put("vote_count.gte", "5")
                        } else {
                            put("primary_release_date.gte", day.isoString())
                            put("primary_release_date.lte", day.isoString())
                            put("with_release_type", "2|3|4")
                        }
                    }
                    val results = runCatching { VortexApi.tmdb(if (isSeries) "discover/tv" else "discover/movie", query) }
                        .getOrNull()?.get("results") as? JsonArray
                    results.orEmpty().mapNotNull { element ->
                        val item = element as? JsonObject ?: return@mapNotNull null
                        if (VortexBuiltinAddon.isTmdbJapaneseAnime(item)) return@mapNotNull null
                        val id = item.int("id") ?: return@mapNotNull null
                        val name = item.str("name") ?: item.str("title") ?: return@mapNotNull null
                        val poster = VortexApi.image(item.str("poster_path"), "w342") ?: return@mapNotNull null
                        CalendarEntry(
                            date = day,
                            title = name,
                            poster = poster,
                            season = null,
                            episode = null,
                            time = null,
                            sortMinutes = 0,
                            preview = MetaPreview(id = "tmdb:$id", type = if (isSeries) "series" else "movie", name = name, poster = poster),
                        )
                    }
                }
            }.awaitAll().flatten()
        }
    }

    // ---- TMDB: the viewer's library -----------------------------------------------------

    private suspend fun libraryEntries(mode: HomeContentMode, start: SimpleDate, end: SimpleDate): List<CalendarEntry> {
        val wantSeries = mode == HomeContentMode.Series
        val items = LibraryRepository.uiState.value.items.filter { item ->
            AnilumosAnimeBackend.parseAnilistId(item.id) == null &&
                (if (wantSeries) item.type == "series" || item.type == "tv" else item.type == "movie")
        }
        val gate = Semaphore(6)
        return coroutineScope {
            items.map { item ->
                async { gate.withPermit { runCatching { libraryItemEntries(item, wantSeries, start, end) }.getOrDefault(emptyList()) } }
            }.awaitAll().flatten()
        }
    }

    private suspend fun libraryItemEntries(
        item: LibraryItem,
        isSeries: Boolean,
        start: SimpleDate,
        end: SimpleDate,
    ): List<CalendarEntry> {
        val type = if (isSeries) "series" else "movie"
        val tmdbId = when {
            item.id.startsWith("tmdb:") -> item.id.removePrefix("tmdb:").substringBefore(':').toIntOrNull()
            item.id.startsWith("tt") -> TmdbService.ensureTmdbId(item.id.substringBefore(':'), type)?.toIntOrNull()
            else -> item.id.toIntOrNull()
        } ?: return emptyList()
        val preview = MetaPreview(id = item.id, type = type, name = item.name, poster = item.poster)
        if (!isSeries) {
            val details = VortexApi.tmdb("movie/$tmdbId")
            val date = SimpleDate.parseIso(details.str("release_date")) ?: return emptyList()
            if (date < start || date > end) return emptyList()
            return listOf(CalendarEntry(date, item.name, item.poster, null, null, null, 0, preview))
        }
        val episodes = seasonEpisodes(tmdbId)
        return episodes.mapNotNull { episode ->
            val date = SimpleDate.parseIso(episode.str("air_date")) ?: return@mapNotNull null
            if (date < start || date > end) return@mapNotNull null
            CalendarEntry(
                date = date,
                title = item.name,
                poster = item.poster,
                season = episode.int("season_number"),
                episode = episode.int("episode_number"),
                time = null,
                sortMinutes = 0,
                preview = preview,
            )
        }
    }

    /** Episodes of the show's latest and upcoming seasons, cached per show. */
    private suspend fun seasonEpisodes(tmdbId: Int): List<JsonObject> {
        val key = tmdbId.toString()
        lock.withLock { seasonCache[key] }?.let { return it }
        val details = VortexApi.tmdb("tv/$tmdbId")
        val seasons = listOfNotNull(
            (details["last_episode_to_air"] as? JsonObject)?.int("season_number"),
            (details["next_episode_to_air"] as? JsonObject)?.int("season_number"),
        ).distinct()
        val episodes = seasons.flatMap { season ->
            runCatching { VortexApi.tmdb("tv/$tmdbId/season/$season") }.getOrNull()
                ?.get("episodes")?.let { it as? JsonArray }.orEmpty()
                .mapNotNull { it as? JsonObject }
        }
        lock.withLock { seasonCache[key] = episodes }
        return episodes
    }

    private fun formatTime(minuteOfDay: Int): String {
        val hour24 = minuteOfDay / 60
        val minute = minuteOfDay % 60
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return "$hour12:${minute.toString().padStart(2, '0')} ${if (hour24 < 12) "AM" else "PM"}"
    }
}

private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull
