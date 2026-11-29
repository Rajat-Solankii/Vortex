package com.rajatsolankii.vortex.features.details

import com.rajatsolankii.vortex.core.format.extractReleaseYearForDisplay
import com.rajatsolankii.vortex.core.format.formatReleaseDateForDisplay
import com.rajatsolankii.vortex.core.time.EpisodeReleaseDatePlatform
import com.rajatsolankii.vortex.core.time.isEpisodeReleaseAired

/** Release state of a movie that is not out yet. */
internal sealed interface UpcomingRelease {
    /** Known date (already formatted for display), or a year when only that is known. */
    data class On(val displayDate: String) : UpcomingRelease

    /** Not released and no usable date (e.g. TMDB status "Planned"/"In Production"). */
    data object ComingSoon : UpcomingRelease
}

private val unreleasedStatuses = setOf(
    "planned",
    "in production",
    "post production",
    "rumored",
    "announced",
    "upcoming",
)

private fun isSeriesType(type: String): Boolean =
    when (type.trim().lowercase()) {
        "series", "tv", "show", "tvshow", "anime" -> true
        else -> false
    }

/**
 * Returns the upcoming release for a movie that has not been released yet, or null when it is
 * released (or it is a series, whose episodes have their own availability handling).
 */
internal fun MetaDetails.upcomingMovieRelease(
    todayIsoDate: String,
    hasEpisodes: Boolean,
    nowEpochMs: Long = EpisodeReleaseDatePlatform.nowEpochMs(),
): UpcomingRelease? {
    if (isSeriesType(type) || hasEpisodes) return null

    val candidates = listOfNotNull(
        released?.trim()?.takeIf { it.isNotEmpty() },
        releaseInfo?.trim()?.takeIf { it.isNotEmpty() },
    )

    // A full date wins: released only once that moment has passed.
    candidates.forEach { raw ->
        isEpisodeReleaseAired(raw, nowEpochMs)?.let { aired ->
            return if (aired) null else UpcomingRelease.On(formatReleaseDateForDisplay(raw))
        }
    }

    val currentYear = todayIsoDate.take(4).toIntOrNull()
    val year = candidates.firstNotNullOfOrNull(::extractReleaseYearForDisplay)
    if (year != null && currentYear != null && year > currentYear) {
        return UpcomingRelease.On(year.toString())
    }

    val normalizedStatus = status?.trim()?.lowercase()
    if (normalizedStatus != null && normalizedStatus in unreleasedStatuses) {
        return if (year != null && currentYear != null && year >= currentYear) {
            UpcomingRelease.On(year.toString())
        } else {
            UpcomingRelease.ComingSoon
        }
    }
    return null
}

/** Shares a watchvortex.me link to this title's details page. */
internal fun shareMetaDetails(meta: MetaDetails) {
    val url = com.rajatsolankii.vortex.core.deeplink.VortexShareLinks.detailsUrl(meta.type, meta.id)
    com.rajatsolankii.vortex.core.share.shareText(
        text = com.rajatsolankii.vortex.core.deeplink.VortexShareLinks.shareText(meta.name, url),
        subject = meta.name,
    )
}
