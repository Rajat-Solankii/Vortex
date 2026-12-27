package com.rajatsolankii.vortex.features.player

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenStreamTrackSelectionTest {

    @Test
    fun displayLanguageOrNullRejectsUnknownAndGarbageTags() {
        assertNull(OpenStreamTrackSelection.displayLanguageOrNull(null, Locale.US))
        assertNull(OpenStreamTrackSelection.displayLanguageOrNull("", Locale.US))
        assertNull(OpenStreamTrackSelection.displayLanguageOrNull("und", Locale.US))
        assertNull(OpenStreamTrackSelection.displayLanguageOrNull("unk", Locale.US))
        assertNull(OpenStreamTrackSelection.displayLanguageOrNull("unknown", Locale.US))
        assertNull(OpenStreamTrackSelection.displayLanguageOrNull("```", Locale.US))
        assertNull(OpenStreamTrackSelection.displayLanguageOrNull("123", Locale.US))
        assertEquals("English", OpenStreamTrackSelection.displayLanguageOrNull("en", Locale.US))
        assertEquals("Japanese", OpenStreamTrackSelection.displayLanguageOrNull("jpn", Locale.US))
        assertEquals("Hindi", OpenStreamTrackSelection.displayLanguageOrNull("hi", Locale.US))
        assertEquals("Portuguese", OpenStreamTrackSelection.displayLanguageOrNull("pt-BR", Locale.US))
    }

    @Test
    fun buildAudioTrackLabelNeverReturnsUnknown() {
        assertEquals(
            "Default",
            OpenStreamTrackSelection.buildAudioTrackLabel(
                languageName = null,
                rawLabel = "und",
                isSingleTrack = true,
                ordinal = 1,
            ),
        )
        assertEquals(
            "Track 2",
            OpenStreamTrackSelection.buildAudioTrackLabel(
                languageName = null,
                rawLabel = "```",
                isSingleTrack = false,
                ordinal = 2,
            ),
        )
        assertEquals(
            "Commentary",
            OpenStreamTrackSelection.buildAudioTrackLabel(
                languageName = null,
                rawLabel = "Commentary",
                isSingleTrack = false,
                ordinal = 2,
            ),
        )
        assertEquals(
            "English",
            OpenStreamTrackSelection.buildAudioTrackLabel(
                languageName = "English",
                rawLabel = "English Stereo",
                isSingleTrack = false,
                ordinal = 1,
            ),
        )
    }

    @Test
    fun buildAudioTrackDetailIncludesDistinctLabelCodecAndChannels() {
        assertEquals(
            "AAC · Stereo",
            OpenStreamTrackSelection.buildAudioTrackDetail(
                languageName = "English",
                rawLabel = "English",
                codecName = "AAC",
                channelLayout = "Stereo",
            ),
        )
        assertEquals(
            "Director Commentary · E-AC-3 · 5.1",
            OpenStreamTrackSelection.buildAudioTrackDetail(
                languageName = "English",
                rawLabel = "Director Commentary",
                codecName = "E-AC-3",
                channelLayout = "5.1",
            ),
        )
        assertNull(
            OpenStreamTrackSelection.buildAudioTrackDetail(
                languageName = null,
                rawLabel = "und",
                codecName = null,
                channelLayout = null,
            ),
        )
    }

    @Test
    fun deduplicateAudioTracksKeepsSelectedRenditionAndReindexes() {
        val raw = listOf(
            AudioTrack(0, "a1", "English", "en", isSelected = false, detail = "AAC · Stereo", groupIndex = 0, trackIndex = 0, formatKey = "k1"),
            AudioTrack(1, "a2", "English", "en", isSelected = true, detail = "AAC · Stereo", groupIndex = 0, trackIndex = 1, formatKey = "k2"),
            AudioTrack(2, "a3", "Hindi", "hi", isSelected = false, detail = "AAC · Stereo", groupIndex = 1, trackIndex = 0, formatKey = "k3"),
        )
        val deduped = OpenStreamTrackSelection.deduplicateAudioTracks(raw)
        assertEquals(2, deduped.size)
        assertEquals(0, deduped[0].index)
        assertEquals("k2", deduped[0].formatKey)
        assertEquals(1, deduped[0].trackIndex)
        assertTrue(deduped[0].isSelected)
        assertEquals(1, deduped[1].index)
        assertEquals("Hindi", deduped[1].label)
        assertEquals("k3", deduped[1].formatKey)
    }

    @Test
    fun buildVideoQualityOptionsSortsDeduplicatesAndTracksManualSelection() {
        val candidates = listOf(
            VideoQualityTrack(1, "480p", 854, 480, bitrate = 800_000, codec = "avc1"),
            VideoQualityTrack(2, "1080p", 1920, 1080, bitrate = 5_000_000, codec = "avc1"),
            VideoQualityTrack(3, "1080p", 1920, 1080, bitrate = 3_000_000, codec = "avc1"),
            VideoQualityTrack(4, "720p", 1280, 720, bitrate = 2_500_000, codec = "avc1"),
        )
        val autoOptions = OpenStreamTrackSelection.buildVideoQualityOptions(candidates, manualSelection = null)
        assertEquals(listOf("Auto", "1080p", "720p", "480p"), autoOptions.map { it.label })
        assertTrue(autoOptions[0].isAuto && autoOptions[0].isSelected)
        assertFalse(autoOptions[1].isSelected)

        val locked = autoOptions[2]
        val lockedOptions = OpenStreamTrackSelection.buildVideoQualityOptions(candidates, manualSelection = locked)
        assertFalse(lockedOptions[0].isSelected)
        assertTrue(lockedOptions[2].isSelected)
        assertEquals("720p", lockedOptions[2].label)
    }

    @Test
    fun genericUnknownTrackLabelsAreFiltered() {
        assertTrue(isGenericUnknownTrackLabel("Unknown"))
        assertTrue(isGenericUnknownTrackLabel("Unknown (AAC)"))
        assertTrue(isGenericUnknownTrackLabel("Unknown, Stereo (AAC)"))
        assertTrue(isGenericUnknownTrackLabel("und"))
        assertFalse(isGenericUnknownTrackLabel("English (AAC)"))
        assertFalse(isGenericUnknownTrackLabel("Track 1"))
    }
}
