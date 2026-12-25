package com.rajatsolankii.vortex.features.mood

import com.rajatsolankii.vortex.features.home.MetaPreview

/**
 * Where the random suggestion deck draws from: the whole catalog ([ANYTHING]),
 * the viewer's own Library ([MY_LIST]), or one of Vortex Anime's 12 mood chips.
 */
data class MoodSource(
    val key: String,
    val label: String,
    val anilistGenre: String? = null,
    val tmdbMovieGenreId: Int? = null,
    val tmdbTvGenreId: Int? = null,
) {
    val isAnything: Boolean get() = key == ANYTHING_KEY
    val isForYou: Boolean get() = key == FOR_YOU_KEY
    val isMyList: Boolean get() = key == MY_LIST_KEY
    val isMood: Boolean get() = anilistGenre != null || tmdbMovieGenreId != null || tmdbTvGenreId != null

    companion object {
        const val ANYTHING_KEY = "any"
        const val FOR_YOU_KEY = "for_you"
        const val MY_LIST_KEY = "my_list"

        val ANYTHING = MoodSource(ANYTHING_KEY, "Anything")
        val FOR_YOU = MoodSource(FOR_YOU_KEY, "For You")
        val MY_LIST = MoodSource(MY_LIST_KEY, "My List")

        val MOODS: List<MoodSource> = listOf(
            MoodSource("mood:comfort", "Comfort", anilistGenre = "Slice of Life", tmdbMovieGenreId = 35, tmdbTvGenreId = 10751),
            MoodSource("mood:adrenaline", "Adrenaline", anilistGenre = "Action", tmdbMovieGenreId = 28, tmdbTvGenreId = 10759),
            MoodSource("mood:emotional", "Emotional", anilistGenre = "Drama", tmdbMovieGenreId = 18, tmdbTvGenreId = 18),
            MoodSource("mood:laugh", "Laugh", anilistGenre = "Comedy", tmdbMovieGenreId = 35, tmdbTvGenreId = 35),
            MoodSource("mood:mind", "Mind-bending", anilistGenre = "Psychological", tmdbMovieGenreId = 9648, tmdbTvGenreId = 9648),
            MoodSource("mood:romance", "Romance", anilistGenre = "Romance", tmdbMovieGenreId = 10749, tmdbTvGenreId = 10749),
            MoodSource("mood:mystery", "Mystery", anilistGenre = "Mystery", tmdbMovieGenreId = 9648, tmdbTvGenreId = 9648),
            MoodSource("mood:fantasy", "Escape", anilistGenre = "Fantasy", tmdbMovieGenreId = 14, tmdbTvGenreId = 10765),
            MoodSource("mood:thrill", "Suspense", anilistGenre = "Thriller", tmdbMovieGenreId = 53, tmdbTvGenreId = 80),
            MoodSource("mood:adventure", "Adventure", anilistGenre = "Adventure", tmdbMovieGenreId = 12, tmdbTvGenreId = 10759),
            MoodSource("mood:dark", "Dark", anilistGenre = "Horror", tmdbMovieGenreId = 27, tmdbTvGenreId = 27),
            MoodSource("mood:sports", "Motivated", anilistGenre = "Sports", tmdbMovieGenreId = 18, tmdbTvGenreId = 99),
        )
    }
}

/** One suggestion card in the swipe deck. */
data class MoodDiscoveryCard(
    val id: String,
    val type: String,
    val title: String,
    val poster: String?,
    val banner: String? = null,
    val year: String? = null,
    val rating: String? = null,
    val genres: List<String> = emptyList(),
    val description: String? = null,
    val nextAiringText: String? = null,
    val isAnime: Boolean = false,
) {
    fun toMetaPreview(): MetaPreview = MetaPreview(
        id = id,
        type = type,
        name = title,
        poster = poster,
        banner = banner,
        description = description,
        releaseInfo = year,
        imdbRating = rating,
        genres = genres,
    )
}

/**
 * Adapted from Vortex Anime's `MoodPolicy`: requires the selected genre and excludes
 * tonally conflicting genres/tags so "Comfort" never deals Horror or Gore.
 */
internal object MoodPolicy {
    fun excludedAnilistGenres(genre: String): Set<String> = when (genre) {
        "Romance" -> setOf("Horror", "Thriller")
        "Slice of Life" -> setOf("Action", "Horror", "Thriller", "Psychological", "Ecchi")
        "Comedy" -> setOf("Horror", "Thriller", "Psychological")
        "Drama", "Psychological" -> setOf("Ecchi")
        "Sports" -> setOf("Horror")
        else -> emptySet()
    }

    fun excludedTmdbGenres(moodKey: String, isSeries: Boolean): String? = when (moodKey) {
        "mood:comfort" -> if (isSeries) "27,80,53" else "27,53,80"
        "mood:romance" -> "27,53"
        "mood:laugh" -> "27,53"
        "mood:sports" -> "27"
        else -> null
    }

    fun excludedCinemetaGenres(moodKey: String): Set<String> = when (moodKey) {
        "mood:comfort" -> setOf("Horror", "Crime", "Thriller")
        "mood:romance" -> setOf("Horror", "Thriller")
        "mood:laugh" -> setOf("Horror", "Thriller")
        "mood:sports" -> setOf("Horror")
        else -> emptySet()
    }

    fun matchesAnime(
        genres: List<String>,
        status: String?,
        wantedGenre: String,
    ): Boolean {
        if (wantedGenre !in genres) return false
        val excluded = excludedAnilistGenres(wantedGenre)
        if (genres.any { it in excluded }) return false
        if (status.equals("NOT_YET_RELEASED", true) || status.equals("CANCELLED", true)) return false
        return true
    }
}
