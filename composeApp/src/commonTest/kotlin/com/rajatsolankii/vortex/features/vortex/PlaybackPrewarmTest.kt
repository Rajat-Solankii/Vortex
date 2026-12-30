package com.rajatsolankii.vortex.features.vortex

import com.rajatsolankii.vortex.features.streams.PlaybackPrewarm
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.currentTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackPrewarmTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun leavingDetailsCancelsBeforeLookup() = runTest {
        val warmup = launch { PlaybackPrewarm.prewarmPlayback("movie", "tmdb:42", "tmdb:42", null, null) }
        runCurrent()
        warmup.cancel()
        warmup.join()
        assertTrue(warmup.isCancelled)
        assertEquals(0L, currentTime)
    }

    @Test
    fun nxshaShowsImmediatelyOnlyForDub() {
        val streams = VortexBuiltinAddon.instantStreamsFor("series", "anilist:151807:1:3", "anilist:151807", 1, 3)
        val source = streams.single { it.name == "Vortex Anime Server 7" }
        assertEquals("vortexanime://nxsha/151807/3/dub", source.url)
        assertEquals("dub", VortexAnimeServerRegistry.audioBucketOf(source))
        assertTrue(source in VortexAnimeServerRegistry.filterByAudioBucket(streams, true))
        assertTrue(source !in VortexAnimeServerRegistry.filterByAudioBucket(streams, false))
        val def = requireNotNull(VortexAnimeServerRegistry.find("nxsha", "dub"))
        assertTrue(def.eligibleForAuto(true))
        assertTrue(!def.eligibleForAuto(false))
        assertEquals(source.name, VortexAnimeBackend.displayNameForStreamUrl(source.url))
        assertTrue(source.url in VortexAnimeBackend.selectAutoRacePool(listOfNotNull(source.url)).first)
    }

    @Test
    fun mapsEpisodeAndFilmToSeparateNxshaRoutes() {
        val series = Json.parseToJsonElement("""{"mappings":{"themoviedb_id":"127532","type":"TV"},
            "episodes":{"3":{"seasonNumber":2,"episodeNumber":15}}}""").jsonObject
        val movie = Json.parseToJsonElement("""{"mappings":{"themoviedb_id":42,"type":"MOVIE"}}""").jsonObject
        val server = VortexServer.SERVER1
        assertEquals("https://nxsha.space/embed/tv/127532/2/15",
            server.embedUrl(requireNotNull(VortexAnimeBackend.mappedAnimeTarget(series, 3))))
        assertEquals("https://nxsha.space/embed/movie/42",
            server.embedUrl(requireNotNull(VortexAnimeBackend.mappedAnimeTarget(movie, 1))))
        assertNull(VortexAnimeBackend.mappedAnimeTarget(Json.parseToJsonElement("{}").jsonObject, 1))
    }
}
