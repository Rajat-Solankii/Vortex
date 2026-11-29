package com.rajatsolankii.vortex.core.deeplink

import io.ktor.http.Url
import io.ktor.http.encodeURLPathPart

/**
 * Public share links on watchvortex.me, using the website's own routes so one link works in
 * the app (Android App Links) and on the web:
 *
 * - Details:  https://watchvortex.me/movie/550, /tv/1399, /anime/16498
 * - Player:   https://watchvortex.me/movie/550/watch
 *             https://watchvortex.me/tv/1399/watch?s=1&e=3
 *             https://watchvortex.me/anime/16498/watch?s=1&e=3
 *
 * Numeric ids are TMDB ids (anime: AniList ids). Shared links carry `ref=app`, which lets the
 * website offer "open in app / install APK / continue on web" when the app isn't installed.
 */
object VortexShareLinks {
    const val HOST = "watchvortex.me"
    private const val BASE = "https://$HOST"
    private const val SHARE_REF = "ref=app"

    private val HOSTS = setOf(HOST, "www.$HOST")

    fun isShareHost(host: String): Boolean = host.lowercase() in HOSTS

    /** Link to a title's details page. */
    fun detailsUrl(type: String, id: String): String {
        val (segment, pathId) = pathFor(type, id)
        return "$BASE/$segment/$pathId?$SHARE_REF"
    }

    /** Link that opens the player; series links carry the season and episode. */
    fun watchUrl(type: String, id: String, season: Int? = null, episode: Int? = null): String {
        val (segment, pathId) = pathFor(type, id)
        return buildString {
            append("$BASE/$segment/$pathId/watch?")
            if (segment != "movie" && season != null && episode != null) {
                append("s=$season&e=$episode&")
            }
            append(SHARE_REF)
        }
    }

    /** Text placed in the share sheet: title, episode tag and the link. */
    fun shareText(title: String, url: String, season: Int? = null, episode: Int? = null): String =
        buildString {
            append("Watch ")
            append(title)
            if (season != null && episode != null) append(" · S$season E$episode")
            append(" on Vortex\n")
            append(url)
        }

    private fun pathFor(type: String, id: String): Pair<String, String> {
        val trimmed = id.trim()
        if (trimmed.startsWith("anilist:", ignoreCase = true)) {
            return "anime" to trimmed.substringAfter(':').substringBefore(':')
        }
        val segment = if (type.equals("movie", ignoreCase = true)) "movie" else "tv"
        val pathId = when {
            trimmed.startsWith("tmdb:", ignoreCase = true) -> trimmed.substringAfter(':').substringBefore(':')
            else -> trimmed.substringBefore(':').ifBlank { trimmed }
        }
        return segment to pathId.encodeURLPathPart()
    }

    /** Parses a watchvortex.me URL into a deep link, or null when it isn't one of ours. */
    internal fun parse(url: Url): AppDeepLink? {
        val segments = url.pathSegments.map(String::trim).filter(String::isNotBlank)
        if (segments.size < 2) return null
        val (type, id) = metaRef(segments[0], segments[1]) ?: return null
        val isWatch = segments.getOrNull(2)?.equals("watch", ignoreCase = true) == true
        if (!isWatch) return AppDeepLink.Meta(type = type, id = id)
        return AppDeepLink.Play(
            type = type,
            id = id,
            season = url.parameters["s"]?.toIntOrNull()?.takeIf { it >= 0 },
            episode = url.parameters["e"]?.toIntOrNull()?.takeIf { it > 0 },
        )
    }

    private fun metaRef(segment: String, rawId: String): Pair<String, String>? {
        val idPart = rawId.trim().takeIf(String::isNotBlank) ?: return null
        return when (segment.lowercase()) {
            "anime" -> idPart.toIntOrNull()?.takeIf { it > 0 }?.let { "series" to "anilist:$it" }
            "movie", "movies" -> "movie" to normalizeId(idPart)
            "tv", "series", "show" -> "series" to normalizeId(idPart)
            else -> null
        }
    }

    private fun normalizeId(raw: String): String = when {
        raw.all(Char::isDigit) -> "tmdb:$raw"
        raw.startsWith("tt", ignoreCase = true) -> raw.lowercase()
        else -> raw
    }
}
