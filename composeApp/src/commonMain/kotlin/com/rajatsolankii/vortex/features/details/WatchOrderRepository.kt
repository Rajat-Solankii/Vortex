package com.rajatsolankii.vortex.features.details

import com.rajatsolankii.vortex.features.home.MetaPreview
import com.rajatsolankii.vortex.features.settings.ContentFilterSettings
import com.rajatsolankii.vortex.features.vortex.VortexAnimeBackend
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

enum class WatchOrderSortMode(val label: String) {
    RELEASE("Release Order"),
    TIMELINE("Timeline Order"),
}

data class WatchOrderItem(
    val id: String,
    val type: String,
    val title: String,
    val year: Int? = null,
    val badge: String? = null,
    val poster: String? = null,
    val releaseIndex: Int = 0,
    val timelineIndex: Int = 0,
    val isCurrent: Boolean = false,
    val relationNote: String? = null,
) {
    fun toMetaPreview(): MetaPreview = MetaPreview(
        id = id,
        type = type,
        name = title,
        poster = poster,
        releaseInfo = year?.toString(),
    )
}

data class WatchOrderGuide(
    val title: String,
    val subtitle: String? = null,
    val items: List<WatchOrderItem>,
    val supportsTimelineToggle: Boolean = false,
    val sourceLabel: String? = null,
) {
    fun ordered(mode: WatchOrderSortMode): List<WatchOrderItem> =
        if (mode == WatchOrderSortMode.TIMELINE && supportsTimelineToggle) {
            items.sortedBy { it.timelineIndex }
        } else {
            items.sortedBy { it.releaseIndex }
        }

    fun currentPosition(mode: WatchOrderSortMode): Int? {
        val idx = ordered(mode).indexOfFirst { it.isCurrent }
        return if (idx >= 0) idx + 1 else null
    }
}

/**
 * Provides numbered Watch Order guides for both:
 * - Movies: curated linked universes (MCU, Star Wars, Wizarding World, Middle-earth, DC, X-Men,
 *   Spider-Man, John Wick, Fast & Furious, Mission: Impossible, Jurassic, Matrix, Pirates,
 *   MonsterVerse, Conjuring, Dune, Dark Knight, Toy Story) with Release & Timeline orders, plus
 *   automatic fallback to `meta.collectionItems` when provided by TMDB metadata.
 * - Anime: live sequential franchise graph from AniList `relations` (no Vortex API proxy).
 */
object WatchOrderRepository {
    private val cacheLock = Mutex()
    private val animeCache = LinkedHashMap<Int, WatchOrderGuide?>()
    private const val MAX_ANIME_CACHE = 48
    private const val MAX_ANIME_NODES = 28

    private val ANIME_WATCH_FORMATS = setOf("TV", "TV_SHORT", "MOVIE", "OVA", "ONA", "SPECIAL")
    private val ANIME_WATCH_RELATIONS = setOf("PREQUEL", "SEQUEL", "PARENT", "SIDE_STORY")

    init {
        ContentFilterSettings.registerChangeListener {
            animeCache.clear()
        }
    }

    /** Instant synchronous lookup for movies in a curated universe or collection. */
    fun peekForMeta(meta: MetaDetails): WatchOrderGuide? {
        if (VortexAnimeBackend.parseAnilistId(meta.id) != null) return null
        return movieUniverseGuideFor(meta) ?: collectionGuideFor(meta)
    }

    /** Full watch order lookup (curated movie universe, collection fallback, or live AniList graph). */
    suspend fun loadForMeta(meta: MetaDetails): WatchOrderGuide? {
        val anilistId = VortexAnimeBackend.parseAnilistId(meta.id)
        if (anilistId != null) {
            return loadAnimeWatchOrder(anilistId)
        }
        return movieUniverseGuideFor(meta) ?: collectionGuideFor(meta)
    }

    internal data class UniverseHubSummary(
        val slug: String,
        val title: String,
        val kindLabel: String,
        val count: Int,
        val badgeText: String,
        val posterUrls: List<String>,
        val backdropUrl: String?,
    )

    internal fun universeSlug(title: String): String =
        title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    internal fun universeHubSummaries(): List<UniverseHubSummary> =
        MOVIE_UNIVERSES.map { u ->
            val slug = universeSlug(u.title)
            val featuredIds = u.entries.takeLast(4).reversed().map { it.imdbId }
            val heroId = u.entries.lastOrNull()?.imdbId ?: u.entries.first().imdbId
            UniverseHubSummary(
                slug = slug,
                title = u.title,
                kindLabel = u.kindLabel,
                count = u.entries.size,
                badgeText = "${u.entries.size} MOVIES",
                posterUrls = featuredIds.map { "https://images.metahub.space/poster/medium/$it/img" },
                backdropUrl = "https://images.metahub.space/background/medium/$heroId/img",
            )
        }

    internal fun universeGuideBySlug(slug: String): WatchOrderGuide? {
        val universe = MOVIE_UNIVERSES.firstOrNull { universeSlug(it.title) == slug } ?: return null
        val items = universe.entries.mapIndexed { idx, entry ->
            WatchOrderItem(
                id = entry.imdbId,
                type = "movie",
                title = entry.title,
                year = entry.year,
                badge = entry.badge,
                poster = "https://images.metahub.space/poster/medium/${entry.imdbId}/img",
                releaseIndex = idx,
                timelineIndex = entry.timelineOrder,
                isCurrent = false,
                relationNote = entry.note,
            )
        }
        return WatchOrderGuide(
            title = universe.title,
            subtitle = "${items.size} movies · ${universe.kindLabel}",
            items = items,
            supportsTimelineToggle = items.any { it.releaseIndex != it.timelineIndex },
            sourceLabel = universe.kindLabel,
        )
    }

    internal fun movieUniverseGuideFor(meta: MetaDetails): WatchOrderGuide? {
        val candidateIds = buildSet {
            meta.imdbId?.trim()?.lowercase()?.takeIf { it.startsWith("tt") }?.let(::add)
            val normalizedId = meta.id.trim().lowercase().substringBefore(':')
            if (normalizedId.startsWith("tt")) add(normalizedId)
        }
        if (candidateIds.isEmpty()) return null
        val universe = MOVIE_UNIVERSES.firstOrNull { u ->
            u.entries.any { it.imdbId.lowercase() in candidateIds }
        } ?: return null
        val items = universe.entries.mapIndexed { idx, entry ->
            WatchOrderItem(
                id = entry.imdbId,
                type = "movie",
                title = entry.title,
                year = entry.year,
                badge = entry.badge,
                poster = "https://images.metahub.space/poster/medium/${entry.imdbId}/img",
                releaseIndex = idx,
                timelineIndex = entry.timelineOrder,
                isCurrent = entry.imdbId.lowercase() in candidateIds,
                relationNote = entry.note,
            )
        }
        val hasDifferentOrder = items.any { it.releaseIndex != it.timelineIndex }
        return WatchOrderGuide(
            title = universe.title,
            subtitle = "${items.size} movies · ${universe.kindLabel}",
            items = items,
            supportsTimelineToggle = hasDifferentOrder,
            sourceLabel = universe.kindLabel,
        )
    }

    internal fun collectionGuideFor(meta: MetaDetails): WatchOrderGuide? {
        val name = meta.collectionName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (meta.collectionItems.size < 2) return null
        val sorted = meta.collectionItems
            .distinctBy { it.id }
            .sortedWith(
                compareBy<MetaPreview>(
                    { extractYear(it.releaseInfo) ?: Int.MAX_VALUE },
                    { it.name },
                ),
            )
        val items = sorted.mapIndexed { idx, preview ->
            WatchOrderItem(
                id = preview.id,
                type = preview.type.ifBlank { meta.type },
                title = preview.name,
                year = extractYear(preview.releaseInfo),
                badge = "Part ${idx + 1}",
                poster = preview.poster,
                releaseIndex = idx,
                timelineIndex = idx,
                isCurrent = preview.id == meta.id || (meta.imdbId != null && preview.id == meta.imdbId),
            )
        }
        return WatchOrderGuide(
            title = name,
            subtitle = "${items.size} titles · Collection order",
            items = items,
            supportsTimelineToggle = false,
            sourceLabel = "Collection",
        )
    }

    // ---- AniList Franchise Graph -------------------------------------------------------

    internal data class RawAnimeNode(
        val id: Int,
        val title: String,
        val format: String?,
        val year: Int?,
        val sortDateKey: Int,
        val poster: String?,
        val isAdult: Boolean,
        val prequels: List<Int>,
        val sequels: List<Int>,
        val related: List<Pair<Int, String>>, // (id, relationType)
    )

    private suspend fun loadAnimeWatchOrder(anchorId: Int): WatchOrderGuide? {
        cacheLock.withLock {
            if (animeCache.containsKey(anchorId)) return animeCache[anchorId]
        }
        val hideAdult = ContentFilterSettings.isHidingAdultContent()
        val fetched = LinkedHashMap<Int, RawAnimeNode>()
        var frontier = listOf(anchorId)
        var hops = 0
        while (frontier.isNotEmpty() && hops <= 2 && fetched.size < MAX_ANIME_NODES) {
            val toFetch = frontier.filterNot { it in fetched }.distinct().take(16)
            if (toFetch.isEmpty()) break
            val nodes = fetchAnimeRelationNodes(toFetch)
            if (nodes.isEmpty()) break
            val nextFrontier = LinkedHashSet<Int>()
            for (node in nodes) {
                if (hideAdult && node.isAdult && node.id != anchorId) continue
                fetched[node.id] = node
                if (hops < 2) {
                    node.related.forEach { (relId, relType) ->
                        if (relType in ANIME_WATCH_RELATIONS && relId !in fetched) {
                            nextFrontier += relId
                        }
                    }
                }
            }
            frontier = nextFrontier.toList()
            hops++
        }

        val guide = buildAnimeWatchOrderGuide(
            anchorId = anchorId,
            nodes = fetched,
            hideAdult = hideAdult,
        )
        cacheLock.withLock {
            if (animeCache.size >= MAX_ANIME_CACHE) {
                animeCache.entries.firstOrNull()?.key?.let(animeCache::remove)
            }
            animeCache[anchorId] = guide
        }
        return guide
    }

    internal fun buildAnimeWatchOrderGuide(
        anchorId: Int,
        nodes: Map<Int, RawAnimeNode>,
        hideAdult: Boolean,
    ): WatchOrderGuide? {
        val visible = nodes.values.filter { node ->
            (!hideAdult || !node.isAdult || node.id == anchorId) &&
                (node.format == null || node.format in ANIME_WATCH_FORMATS)
        }
        if (visible.size < 2) return null
        val byId = visible.associateBy { it.id }
        if (anchorId !in byId) return null

        // Keep only the component reachable from anchorId via watch-order relations.
        val visited = LinkedHashSet<Int>()
        val queue = ArrayDeque<Int>()
        queue += anchorId
        visited += anchorId
        while (queue.isNotEmpty() && visited.size < MAX_ANIME_NODES) {
            val cur = queue.removeFirst()
            val node = byId[cur] ?: continue
            for ((relId, relType) in node.related) {
                if (relType in ANIME_WATCH_RELATIONS && relId in byId && relId !in visited) {
                    visited += relId
                    queue += relId
                }
            }
        }
        if (visited.size < 2) return null
        val component = visited.mapNotNull { byId[it] }

        // Release order: chronological by startDate (with id tie-breaker).
        val releaseOrdered = component.sortedWith(compareBy<RawAnimeNode>({ it.sortDateKey }, { it.id }))
        val releaseIndexById = releaseOrdered.mapIndexed { idx, node -> node.id to idx }.toMap()

        // Story/Timeline order: topological sort respecting PREQUEL -> SEQUEL edges, ties broken by release order.
        val storyOrdered = topologicalAnimeOrder(component, releaseIndexById)
        val storyIndexById = storyOrdered.mapIndexed { idx, node -> node.id to idx }.toMap()

        val rootTitle = releaseOrdered.firstOrNull { it.format == "TV" }?.title ?: releaseOrdered.first().title
        val items = releaseOrdered.map { node ->
            val fmt = node.format
            val mediaType = if (fmt == "MOVIE") "movie" else "series"
            val relationLabel = when {
                node.id == anchorId -> null
                byId[anchorId]?.prequels?.contains(node.id) == true -> "Prequel"
                byId[anchorId]?.sequels?.contains(node.id) == true -> "Sequel"
                byId[anchorId]?.related?.any { it.first == node.id && it.second == "SIDE_STORY" } == true -> "Side Story"
                byId[anchorId]?.related?.any { it.first == node.id && it.second == "PARENT" } == true -> "Main Story"
                else -> null
            }
            WatchOrderItem(
                id = "anilist:${node.id}",
                type = mediaType,
                title = node.title,
                year = node.year,
                badge = formatAnimeBadge(fmt),
                poster = node.poster,
                releaseIndex = releaseIndexById[node.id] ?: 0,
                timelineIndex = storyIndexById[node.id] ?: 0,
                isCurrent = node.id == anchorId,
                relationNote = relationLabel,
            )
        }
        val supportsToggle = items.any { it.releaseIndex != it.timelineIndex }
        return WatchOrderGuide(
            title = "$rootTitle Watch Order",
            subtitle = "${items.size} entries · Powered by AniList",
            items = items,
            supportsTimelineToggle = supportsToggle,
            sourceLabel = "Powered by AniList",
        )
    }

    private fun topologicalAnimeOrder(
        nodes: List<RawAnimeNode>,
        releaseIndex: Map<Int, Int>,
    ): List<RawAnimeNode> {
        val ids = nodes.map { it.id }.toSet()
        val byId = nodes.associateBy { it.id }
        val inDegree = ids.associateWith { 0 }.toMutableMap()
        val outgoing = ids.associateWith { LinkedHashSet<Int>() }

        for (node in nodes) {
            for (preId in node.prequels) {
                if (preId in ids && preId != node.id && outgoing[preId]?.add(node.id) == true) {
                    inDegree[node.id] = (inDegree[node.id] ?: 0) + 1
                }
            }
            for (seqId in node.sequels) {
                if (seqId in ids && seqId != node.id && outgoing[node.id]?.add(seqId) == true) {
                    inDegree[seqId] = (inDegree[seqId] ?: 0) + 1
                }
            }
        }

        val ready = inDegree.filterValues { it == 0 }.keys.toMutableList()
        val result = ArrayList<RawAnimeNode>(nodes.size)
        val emitted = HashSet<Int>()
        while (ready.isNotEmpty()) {
            ready.sortBy { releaseIndex[it] ?: Int.MAX_VALUE }
            val current = ready.removeAt(0)
            if (!emitted.add(current)) continue
            byId[current]?.let(result::add)
            outgoing[current].orEmpty().forEach { next ->
                val updated = (inDegree[next] ?: 0) - 1
                inDegree[next] = updated
                if (updated == 0) ready += next
            }
        }
        // Append any cyclic/leftover nodes in release order.
        nodes.filterNot { it.id in emitted }
            .sortedBy { releaseIndex[it.id] ?: Int.MAX_VALUE }
            .forEach(result::add)
        return result
    }

    private suspend fun fetchAnimeRelationNodes(ids: List<Int>): List<RawAnimeNode> {
        val gql = """
            query (${'$'}ids: [Int]) {
              Page(page: 1, perPage: 25) {
                media(id_in: ${'$'}ids, type: ANIME) {
                  id
                  format
                  isAdult
                  seasonYear
                  startDate { year month day }
                  title { english romaji userPreferred }
                  coverImage { large }
                  relations {
                    edges {
                      relationType
                      node {
                        id
                        type
                        format
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val variables = buildJsonObject {
            put("ids", JsonArray(ids.map { JsonPrimitive(it) }))
        }
        val root = VortexAnimeBackend.postAniList(gql, variables) ?: return emptyList()
        val media = ((root["data"] as? JsonObject)?.get("Page") as? JsonObject)?.get("media") as? JsonArray
            ?: return emptyList()
        return media.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = obj.int("id") ?: return@mapNotNull null
            val titleObj = obj["title"] as? JsonObject
            val title = titleObj?.str("english")
                ?: titleObj?.str("userPreferred")
                ?: titleObj?.str("romaji")
                ?: return@mapNotNull null
            val startObj = obj["startDate"] as? JsonObject
            val year = startObj?.int("year") ?: obj.int("seasonYear")
            val month = startObj?.int("month") ?: 12
            val day = startObj?.int("day") ?: 31
            val sortKey = if (year != null) year * 10_000 + month * 100 + day else 99_999_999
            val prequels = mutableListOf<Int>()
            val sequels = mutableListOf<Int>()
            val related = mutableListOf<Pair<Int, String>>()
            val edges = (obj["relations"] as? JsonObject)?.get("edges") as? JsonArray
            edges.orEmpty().forEach { edgeElem ->
                val edge = edgeElem as? JsonObject ?: return@forEach
                val relType = edge.str("relationType")?.uppercase() ?: return@forEach
                val node = edge["node"] as? JsonObject ?: return@forEach
                if (node.str("type")?.uppercase() != "ANIME") return@forEach
                val fmt = node.str("format")?.uppercase()
                if (fmt != null && fmt !in ANIME_WATCH_FORMATS) return@forEach
                val nodeId = node.int("id") ?: return@forEach
                when (relType) {
                    "PREQUEL" -> prequels += nodeId
                    "SEQUEL" -> sequels += nodeId
                }
                if (relType in ANIME_WATCH_RELATIONS) {
                    related += nodeId to relType
                }
            }
            RawAnimeNode(
                id = id,
                title = title,
                format = obj.str("format")?.uppercase(),
                year = year,
                sortDateKey = sortKey,
                poster = (obj["coverImage"] as? JsonObject)?.str("large"),
                isAdult = (obj["isAdult"] as? JsonPrimitive)?.contentOrNull == "true",
                prequels = prequels,
                sequels = sequels,
                related = related,
            )
        }
    }

    private fun formatAnimeBadge(format: String?): String? = when (format) {
        "TV" -> "TV"
        "TV_SHORT" -> "Short"
        "MOVIE" -> "Movie"
        "OVA" -> "OVA"
        "ONA" -> "ONA"
        "SPECIAL" -> "Special"
        else -> null
    }

    private fun extractYear(releaseInfo: String?): Int? {
        if (releaseInfo.isNullOrBlank()) return null
        return Regex("""\b(19\d{2}|20\d{2})\b""").find(releaseInfo)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    // ---- Curated Linked Movie Universes (all IMDb IDs verified against Cinemeta v3) ----

    private data class UniverseEntry(
        val imdbId: String,
        val title: String,
        val year: Int,
        val badge: String? = null,
        val timelineOrder: Int,
        val note: String? = null,
    )

    private data class MovieUniverse(
        val title: String,
        val kindLabel: String,
        val entries: List<UniverseEntry>,
    )

    private val MOVIE_UNIVERSES: List<MovieUniverse> = listOf(
        MovieUniverse(
            title = "Marvel Cinematic Universe",
            kindLabel = "Linked Universe",
            entries = listOf(
                UniverseEntry("tt0371746", "Iron Man", 2008, "Phase 1", 2),
                UniverseEntry("tt0800080", "The Incredible Hulk", 2008, "Phase 1", 3),
                UniverseEntry("tt1228705", "Iron Man 2", 2010, "Phase 1", 4),
                UniverseEntry("tt0800369", "Thor", 2011, "Phase 1", 5),
                UniverseEntry("tt0458339", "Captain America: The First Avenger", 2011, "Phase 1", 0),
                UniverseEntry("tt0848228", "The Avengers", 2012, "Phase 1", 6),
                UniverseEntry("tt1300854", "Iron Man 3", 2013, "Phase 2", 7),
                UniverseEntry("tt1981115", "Thor: The Dark World", 2013, "Phase 2", 8),
                UniverseEntry("tt1843866", "Captain America: The Winter Soldier", 2014, "Phase 2", 9),
                UniverseEntry("tt2015381", "Guardians of the Galaxy", 2014, "Phase 2", 10),
                UniverseEntry("tt2395427", "Avengers: Age of Ultron", 2015, "Phase 2", 12),
                UniverseEntry("tt0478970", "Ant-Man", 2015, "Phase 2", 13),
                UniverseEntry("tt3498820", "Captain America: Civil War", 2016, "Phase 3", 14),
                UniverseEntry("tt1211837", "Doctor Strange", 2016, "Phase 3", 18),
                UniverseEntry("tt3896198", "Guardians of the Galaxy Vol. 2", 2017, "Phase 3", 11),
                UniverseEntry("tt2250912", "Spider-Man: Homecoming", 2017, "Phase 3", 17),
                UniverseEntry("tt3501632", "Thor: Ragnarok", 2017, "Phase 3", 19),
                UniverseEntry("tt1825683", "Black Panther", 2018, "Phase 3", 16),
                UniverseEntry("tt4154756", "Avengers: Infinity War", 2018, "Phase 3", 21),
                UniverseEntry("tt5095030", "Ant-Man and the Wasp", 2018, "Phase 3", 20),
                UniverseEntry("tt4154664", "Captain Marvel", 2019, "Phase 3", 1),
                UniverseEntry("tt4154796", "Avengers: Endgame", 2019, "Phase 3", 22),
                UniverseEntry("tt6320628", "Spider-Man: Far From Home", 2019, "Phase 3", 23),
                UniverseEntry("tt3480822", "Black Widow", 2021, "Phase 4", 15),
                UniverseEntry("tt9376612", "Shang-Chi", 2021, "Phase 4", 24),
                UniverseEntry("tt9032400", "Eternals", 2021, "Phase 4", 25),
                UniverseEntry("tt10872600", "Spider-Man: No Way Home", 2021, "Phase 4", 26),
                UniverseEntry("tt9419884", "Doctor Strange in the Multiverse of Madness", 2022, "Phase 4", 27),
                UniverseEntry("tt10648342", "Thor: Love and Thunder", 2022, "Phase 4", 28),
                UniverseEntry("tt9114286", "Black Panther: Wakanda Forever", 2022, "Phase 4", 29),
                UniverseEntry("tt10954600", "Ant-Man and the Wasp: Quantumania", 2023, "Phase 5", 30),
                UniverseEntry("tt6791350", "Guardians of the Galaxy Vol. 3", 2023, "Phase 5", 31),
                UniverseEntry("tt10676048", "The Marvels", 2023, "Phase 5", 32),
                UniverseEntry("tt6263850", "Deadpool & Wolverine", 2024, "Phase 5", 33),
                UniverseEntry("tt14513804", "Captain America: Brave New World", 2025, "Phase 5", 34),
                UniverseEntry("tt20969586", "Thunderbolts*", 2025, "Phase 5", 35),
                UniverseEntry("tt10676052", "The Fantastic Four: First Steps", 2025, "Phase 6", 36),
                UniverseEntry("tt21357150", "Avengers: Doomsday", 2026, "Phase 6", 37),
            ),
        ),
        MovieUniverse(
            title = "Star Wars",
            kindLabel = "Linked Saga",
            entries = listOf(
                UniverseEntry("tt0076759", "A New Hope", 1977, "Ep IV", 5),
                UniverseEntry("tt0080684", "The Empire Strikes Back", 1980, "Ep V", 6),
                UniverseEntry("tt0086190", "Return of the Jedi", 1983, "Ep VI", 7),
                UniverseEntry("tt0120915", "The Phantom Menace", 1999, "Ep I", 0),
                UniverseEntry("tt0121765", "Attack of the Clones", 2002, "Ep II", 1),
                UniverseEntry("tt0121766", "Revenge of the Sith", 2005, "Ep III", 2),
                UniverseEntry("tt2488496", "The Force Awakens", 2015, "Ep VII", 8),
                UniverseEntry("tt3748528", "Rogue One", 2016, "Anthology", 4),
                UniverseEntry("tt2527336", "The Last Jedi", 2017, "Ep VIII", 9),
                UniverseEntry("tt3778644", "Solo", 2018, "Anthology", 3),
                UniverseEntry("tt2527338", "The Rise of Skywalker", 2019, "Ep IX", 10),
            ),
        ),
        MovieUniverse(
            title = "Wizarding World",
            kindLabel = "Linked Saga",
            entries = listOf(
                UniverseEntry("tt0241527", "Harry Potter and the Sorcerer's Stone", 2001, "HP 1", 3),
                UniverseEntry("tt0295297", "Harry Potter and the Chamber of Secrets", 2002, "HP 2", 4),
                UniverseEntry("tt0304141", "Harry Potter and the Prisoner of Azkaban", 2004, "HP 3", 5),
                UniverseEntry("tt0330373", "Harry Potter and the Goblet of Fire", 2005, "HP 4", 6),
                UniverseEntry("tt0373889", "Harry Potter and the Order of the Phoenix", 2007, "HP 5", 7),
                UniverseEntry("tt0417741", "Harry Potter and the Half-Blood Prince", 2009, "HP 6", 8),
                UniverseEntry("tt0926084", "Deathly Hallows – Part 1", 2010, "HP 7", 9),
                UniverseEntry("tt1201607", "Deathly Hallows – Part 2", 2011, "HP 8", 10),
                UniverseEntry("tt3183660", "Fantastic Beasts and Where to Find Them", 2016, "FB 1", 0),
                UniverseEntry("tt4123430", "The Crimes of Grindelwald", 2018, "FB 2", 1),
                UniverseEntry("tt4123432", "The Secrets of Dumbledore", 2022, "FB 3", 2),
            ),
        ),
        MovieUniverse(
            title = "Middle-earth",
            kindLabel = "Linked Saga",
            entries = listOf(
                UniverseEntry("tt0120737", "The Fellowship of the Ring", 2001, "LOTR 1", 3),
                UniverseEntry("tt0167261", "The Two Towers", 2002, "LOTR 2", 4),
                UniverseEntry("tt0167260", "The Return of the King", 2003, "LOTR 3", 5),
                UniverseEntry("tt0903624", "The Hobbit: An Unexpected Journey", 2012, "Hobbit 1", 0),
                UniverseEntry("tt1170358", "The Hobbit: The Desolation of Smaug", 2013, "Hobbit 2", 1),
                UniverseEntry("tt2310332", "The Hobbit: The Battle of the Five Armies", 2014, "Hobbit 3", 2),
            ),
        ),
        MovieUniverse(
            title = "DC Universe",
            kindLabel = "Linked Universe",
            entries = listOf(
                UniverseEntry("tt0770828", "Man of Steel", 2013, "DCEU", 1),
                UniverseEntry("tt2975590", "Batman v Superman", 2016, "DCEU", 2),
                UniverseEntry("tt1386697", "Suicide Squad", 2016, "DCEU", 3),
                UniverseEntry("tt0451279", "Wonder Woman", 2017, "DCEU", 0),
                UniverseEntry("tt0974015", "Justice League", 2017, "DCEU", 4),
                UniverseEntry("tt1477834", "Aquaman", 2018, "DCEU", 5),
                UniverseEntry("tt0448115", "Shazam!", 2019, "DCEU", 6),
                UniverseEntry("tt7713068", "Birds of Prey", 2020, "DCEU", 7),
                UniverseEntry("tt7126948", "Wonder Woman 1984", 2020, "DCEU", 8),
                UniverseEntry("tt6334354", "The Suicide Squad", 2021, "DCEU", 9),
                UniverseEntry("tt6443346", "Black Adam", 2022, "DCEU", 10),
                UniverseEntry("tt10151854", "Shazam! Fury of the Gods", 2023, "DCEU", 11),
                UniverseEntry("tt0439572", "The Flash", 2023, "DCEU", 12),
                UniverseEntry("tt9362930", "Blue Beetle", 2023, "DCEU", 13),
                UniverseEntry("tt9663764", "Aquaman and the Lost Kingdom", 2023, "DCEU", 14),
                UniverseEntry("tt5950044", "Superman", 2025, "DCU", 15),
            ),
        ),
        MovieUniverse(
            title = "X-Men Universe",
            kindLabel = "Linked Universe",
            entries = listOf(
                UniverseEntry("tt0120903", "X-Men", 2000, "Original", 3),
                UniverseEntry("tt0290334", "X2: X-Men United", 2003, "Original", 4),
                UniverseEntry("tt0376994", "X-Men: The Last Stand", 2006, "Original", 5),
                UniverseEntry("tt0458525", "X-Men Origins: Wolverine", 2009, "Wolverine", 1),
                UniverseEntry("tt1270798", "X-Men: First Class", 2011, "Prequel", 0),
                UniverseEntry("tt1430132", "The Wolverine", 2013, "Wolverine", 6),
                UniverseEntry("tt1877832", "X-Men: Days of Future Past", 2014, "Crossover", 2),
                UniverseEntry("tt1431045", "Deadpool", 2016, "Deadpool", 8),
                UniverseEntry("tt3385516", "X-Men: Apocalypse", 2016, "Prequel", 7),
                UniverseEntry("tt3315342", "Logan", 2017, "Wolverine", 11),
                UniverseEntry("tt5463162", "Deadpool 2", 2018, "Deadpool", 10),
                UniverseEntry("tt6565702", "Dark Phoenix", 2019, "Prequel", 9),
            ),
        ),
        MovieUniverse(
            title = "Spider-Man Legacy",
            kindLabel = "Linked Saga",
            entries = listOf(
                UniverseEntry("tt0145487", "Spider-Man", 2002, "Raimi 1", 0),
                UniverseEntry("tt0316654", "Spider-Man 2", 2004, "Raimi 2", 1),
                UniverseEntry("tt0413300", "Spider-Man 3", 2007, "Raimi 3", 2),
                UniverseEntry("tt0948470", "The Amazing Spider-Man", 2012, "Webb 1", 3),
                UniverseEntry("tt1872181", "The Amazing Spider-Man 2", 2014, "Webb 2", 4),
            ),
        ),
        MovieUniverse(
            title = "Spider-Verse",
            kindLabel = "Watch Order",
            entries = listOf(
                UniverseEntry("tt4633694", "Into the Spider-Verse", 2018, "Part 1", 0),
                UniverseEntry("tt9362722", "Across the Spider-Verse", 2023, "Part 2", 1),
            ),
        ),
        MovieUniverse(
            title = "The Dark Knight Trilogy",
            kindLabel = "Watch Order",
            entries = listOf(
                UniverseEntry("tt0372784", "Batman Begins", 2005, "Part 1", 0),
                UniverseEntry("tt0468569", "The Dark Knight", 2008, "Part 2", 1),
                UniverseEntry("tt1345836", "The Dark Knight Rises", 2012, "Part 3", 2),
            ),
        ),
        MovieUniverse(
            title = "John Wick Universe",
            kindLabel = "Linked Universe",
            entries = listOf(
                UniverseEntry("tt2911666", "John Wick", 2014, "Ch. 1", 0),
                UniverseEntry("tt4425200", "John Wick: Chapter 2", 2017, "Ch. 2", 1),
                UniverseEntry("tt6146586", "John Wick: Chapter 3", 2019, "Ch. 3", 2),
                UniverseEntry("tt10366206", "John Wick: Chapter 4", 2023, "Ch. 4", 4),
                UniverseEntry("tt7181546", "Ballerina", 2025, "Spin-off", 3),
            ),
        ),
        MovieUniverse(
            title = "The Conjuring Universe",
            kindLabel = "Linked Universe",
            entries = listOf(
                UniverseEntry("tt1457767", "The Conjuring", 2013, "Conjuring 1", 4),
                UniverseEntry("tt3322940", "Annabelle", 2014, "Annabelle 1", 3),
                UniverseEntry("tt3065204", "The Conjuring 2", 2016, "Conjuring 2", 6),
                UniverseEntry("tt5140878", "Annabelle: Creation", 2017, "Annabelle 2", 1),
                UniverseEntry("tt5814060", "The Nun", 2018, "Nun 1", 0),
                UniverseEntry("tt8350360", "Annabelle Comes Home", 2019, "Annabelle 3", 5),
                UniverseEntry("tt7069210", "The Conjuring 3", 2021, "Conjuring 3", 7),
                UniverseEntry("tt10160976", "The Nun II", 2023, "Nun 2", 2),
            ),
        ),
        MovieUniverse(
            title = "Fast & Furious",
            kindLabel = "Linked Saga",
            entries = listOf(
                UniverseEntry("tt0232500", "The Fast and the Furious", 2001, "1", 0),
                UniverseEntry("tt0322259", "2 Fast 2 Furious", 2003, "2", 1),
                UniverseEntry("tt0463985", "Tokyo Drift", 2006, "3", 5),
                UniverseEntry("tt1013752", "Fast & Furious", 2009, "4", 2),
                UniverseEntry("tt1596343", "Fast Five", 2011, "5", 3),
                UniverseEntry("tt1905041", "Fast & Furious 6", 2013, "6", 4),
                UniverseEntry("tt2820852", "Furious 7", 2015, "7", 6),
                UniverseEntry("tt4630562", "The Fate of the Furious", 2017, "8", 7),
                UniverseEntry("tt6806448", "Hobbs & Shaw", 2019, "Spin-off", 8),
                UniverseEntry("tt5433138", "F9", 2021, "9", 9),
                UniverseEntry("tt5433140", "Fast X", 2023, "10", 10),
            ),
        ),
        MovieUniverse(
            title = "Mission: Impossible",
            kindLabel = "Watch Order",
            entries = listOf(
                UniverseEntry("tt0117060", "Mission: Impossible", 1996, "1", 0),
                UniverseEntry("tt0120755", "Mission: Impossible 2", 2000, "2", 1),
                UniverseEntry("tt0317919", "Mission: Impossible III", 2006, "3", 2),
                UniverseEntry("tt1229238", "Ghost Protocol", 2011, "4", 3),
                UniverseEntry("tt2381249", "Rogue Nation", 2015, "5", 4),
                UniverseEntry("tt4912910", "Fallout", 2018, "6", 5),
                UniverseEntry("tt9603212", "Dead Reckoning", 2023, "7", 6),
                UniverseEntry("tt9603208", "The Final Reckoning", 2025, "8", 7),
            ),
        ),
        MovieUniverse(
            title = "Jurassic World Saga",
            kindLabel = "Watch Order",
            entries = listOf(
                UniverseEntry("tt0107290", "Jurassic Park", 1993, "JP 1", 0),
                UniverseEntry("tt0119567", "The Lost World", 1997, "JP 2", 1),
                UniverseEntry("tt0163025", "Jurassic Park III", 2001, "JP 3", 2),
                UniverseEntry("tt0369610", "Jurassic World", 2015, "JW 1", 3),
                UniverseEntry("tt4881806", "Fallen Kingdom", 2018, "JW 2", 4),
                UniverseEntry("tt8041270", "Dominion", 2022, "JW 3", 5),
                UniverseEntry("tt31036941", "Rebirth", 2025, "JW 4", 6),
            ),
        ),
        MovieUniverse(
            title = "The Matrix",
            kindLabel = "Watch Order",
            entries = listOf(
                UniverseEntry("tt0133093", "The Matrix", 1999, "1", 0),
                UniverseEntry("tt0234215", "The Matrix Reloaded", 2003, "2", 1),
                UniverseEntry("tt0242653", "The Matrix Revolutions", 2003, "3", 2),
                UniverseEntry("tt10838180", "The Matrix Resurrections", 2021, "4", 3),
            ),
        ),
        MovieUniverse(
            title = "Pirates of the Caribbean",
            kindLabel = "Watch Order",
            entries = listOf(
                UniverseEntry("tt0325980", "The Curse of the Black Pearl", 2003, "1", 0),
                UniverseEntry("tt0383574", "Dead Man's Chest", 2006, "2", 1),
                UniverseEntry("tt0449088", "At World's End", 2007, "3", 2),
                UniverseEntry("tt1298650", "On Stranger Tides", 2011, "4", 3),
                UniverseEntry("tt1790809", "Dead Men Tell No Tales", 2017, "5", 4),
            ),
        ),
        MovieUniverse(
            title = "MonsterVerse",
            kindLabel = "Linked Universe",
            entries = listOf(
                UniverseEntry("tt0831387", "Godzilla", 2014, "MV 1", 1),
                UniverseEntry("tt3731562", "Kong: Skull Island", 2017, "MV 2", 0),
                UniverseEntry("tt3741700", "Godzilla: King of the Monsters", 2019, "MV 3", 2),
                UniverseEntry("tt5034838", "Godzilla vs. Kong", 2021, "MV 4", 3),
                UniverseEntry("tt14539740", "Godzilla x Kong: The New Empire", 2024, "MV 5", 4),
            ),
        ),
        MovieUniverse(
            title = "Dune",
            kindLabel = "Watch Order",
            entries = listOf(
                UniverseEntry("tt1160419", "Dune: Part One", 2021, "Part 1", 0),
                UniverseEntry("tt15239678", "Dune: Part Two", 2024, "Part 2", 1),
                UniverseEntry("tt31378509", "Dune: Part Three", 2026, "Part 3", 2),
            ),
        ),
        MovieUniverse(
            title = "Toy Story",
            kindLabel = "Watch Order",
            entries = listOf(
                UniverseEntry("tt0114709", "Toy Story", 1995, "1", 0),
                UniverseEntry("tt0120363", "Toy Story 2", 1999, "2", 1),
                UniverseEntry("tt0435761", "Toy Story 3", 2010, "3", 2),
                UniverseEntry("tt1979376", "Toy Story 4", 2019, "4", 3),
            ),
        ),
    )
}
