package com.rajatsolankii.vortex.features.downloads

import com.rajatsolankii.vortex.features.player.isLocalPlaybackUrl
import com.rajatsolankii.vortex.features.player.useVodCacheForSource
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidHlsDownloadTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun picksHighestBandwidthVariant() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2"
            hi/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2000000
            mid/index.m3u8
        """.trimIndent()
        val picked = selectHlsVariant(master, "https://cdn.test/path/master.m3u8".toHttpUrl())
        assertEquals("https://cdn.test/path/hi/index.m3u8", picked.toString())
    }

    @Test
    fun parsesKeysByteRangesAndInitSegment() {
        val media = """
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:7
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-KEY:METHOD=AES-128,URI="/key.bin",IV=0x0000000000000000000000000000000A
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:100@0
            seg.m4s
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:50
            seg.m4s
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsed = parseHlsMediaPlaylist(media, "https://cdn.test/a/b.m3u8".toHttpUrl())
        assertEquals("https://cdn.test/a/init.mp4", parsed.initSegment?.url.toString())
        assertEquals(2, parsed.segments.size)
        assertEquals(7L, parsed.segments[0].sequence)
        assertEquals(0L..99L, parsed.segments[0].byteRange)
        assertEquals("https://cdn.test/key.bin", parsed.segments[0].key?.url.toString())
        assertEquals(10, parsed.segments[0].key?.iv?.last()?.toInt())
        assertEquals(100L..149L, parsed.segments[1].byteRange)
        assertEquals(null, parsed.segments[1].key)
    }

    @Test
    fun downloadsAndDecryptsSegmentsIntoOneFile() = runBlocking {
        val key = ByteArray(16) { it.toByte() }
        val plain = listOf("first-segment-".toByteArray(), "second-segment".toByteArray(), "third".toByteArray())
        // Second segment is encrypted with the implicit IV (its media sequence number, 1).
        val iv = ByteArray(16).also { it[15] = 1 }
        val encrypted = Cipher.getInstance("AES/CBC/PKCS5Padding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            doFinal(plain[1])
        }
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/master.m3u8" -> MockResponse().setBody(
                    "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000\nmedia.m3u8\n",
                )
                "/media.m3u8" -> MockResponse().setBody(
                    """
                    #EXTM3U
                    #EXT-X-MEDIA-SEQUENCE:0
                    #EXTINF:4,
                    s0.ts
                    #EXT-X-KEY:METHOD=AES-128,URI="k.bin"
                    #EXTINF:4,
                    s1.ts
                    #EXT-X-KEY:METHOD=NONE
                    #EXTINF:4,
                    s2.ts
                    #EXT-X-ENDLIST
                    """.trimIndent(),
                )
                "/k.bin" -> MockResponse().setBody(Buffer().write(key))
                "/s0.ts" -> MockResponse().setBody(Buffer().write(plain[0]))
                "/s1.ts" -> MockResponse().setBody(Buffer().write(encrypted))
                "/s2.ts" -> MockResponse().setBody(Buffer().write(plain[2]))
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val item = testItem(server.url("/master.m3u8").toString())
            assertTrue(item.sourceUrl.isHlsDownloadUrl())
            var lastProgress = 0L to (null as Long?)
            val result = transferAndroidDownload(
                item = item,
                directory = folder.root,
                validator = null,
                onHeaders = { _, _ -> },
                onProgress = { bytes, total -> lastProgress = bytes to total },
            )
            val expected = plain.reduce { acc, bytes -> acc + bytes }
            assertContentEquals(expected, result.readBytes())
            assertEquals(expected.size.toLong() to expected.size.toLong(), lastProgress)
            assertFalse(hlsCheckpointFile(folder.root, item.fileName).exists())
        } finally {
            server.shutdown()
        }
    }

    private fun testItem(url: String) = downloadItem(url = url, id = "hls").copy(fileName = "Movie_hls.ts")

    @Test
    fun capsAutomaticVariantSelectionAt1080p5Mbps() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=854x480
            480p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1920x1080
            1080p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=16000000,RESOLUTION=3840x2160
            4k/index.m3u8
        """.trimIndent()
        val picked = selectHlsVariant(master, "https://cdn.test/path/master.m3u8".toHttpUrl())
        assertEquals("https://cdn.test/path/1080p/index.m3u8", picked.toString())
    }

    @Test
    fun fallsBackToSmallestVariantWhenAllExceedAutoCap() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=8000000,RESOLUTION=2560x1440
            1440p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=18000000,RESOLUTION=3840x2160
            4k/index.m3u8
        """.trimIndent()
        val picked = selectHlsVariant(master, "https://cdn.test/path/master.m3u8".toHttpUrl())
        assertEquals("https://cdn.test/path/1440p/index.m3u8", picked.toString())
    }

    @Test
    fun recognizesDisguisedHlsUrlsAndBodyPrefix() = runBlocking {
        assertTrue("https://cdn.test/play/abc/master.txt".isHlsDownloadUrl())
        assertTrue("https://cdn.test/play/abc/playlist.txt?sig=1".isHlsDownloadUrl())
        assertTrue("https://vixsrc.to/playlist/123?token=abc&expires=999&h=1".isHlsDownloadUrl())
        assertFalse("https://cdn.test/movie.mp4".isHlsDownloadUrl())

        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/stream" -> MockResponse()
                    .setHeader("Content-Type", "text/plain")
                    .setBody("#EXTM3U\n#EXTINF:4,\nseg0.ts\n#EXTINF:4,\nseg1.ts\n#EXT-X-ENDLIST\n")
                "/seg0.ts" -> MockResponse().setBody("AAA")
                "/seg1.ts" -> MockResponse().setBody("BBB")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val item = downloadItem(url = server.url("/stream").toString(), id = "disguised")
                .copy(fileName = "disguised.mp4")
            val result = transferAndroidDownload(
                item = item,
                directory = folder.root,
                validator = null,
                onHeaders = { _, _ -> },
                onProgress = { _, _ -> },
            )
            assertEquals("AAABBB", result.readText())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun slicesByteRangeWhenServerIgnoresRangeHeader() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/list.m3u8" -> MockResponse().setBody(
                    "#EXTM3U\n#EXTINF:4,\n#EXT-X-BYTERANGE:3@2\nall.bin\n#EXT-X-ENDLIST\n",
                )
                "/all.bin" -> MockResponse().setBody("0123456789")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val item = testItem(server.url("/list.m3u8").toString())
            val result = transferAndroidDownload(
                item = item,
                directory = folder.root,
                validator = null,
                onHeaders = { _, _ -> },
                onProgress = { _, _ -> },
            )
            assertEquals("234", result.readText())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun mediaDataOffsetValidatesMp4BoxSize() {
        val fakeJunkWithText = byteArrayOf(0x01, 0x02, 0x03, 0x04) +
            byteArrayOf(0x7F, 0x7F, 0x7F, 0x7F) +
            "ftypisom".encodeToByteArray()
        assertEquals(0, mediaDataOffset(fakeJunkWithText))

        val validMp4AfterJunk = byteArrayOf(0x01, 0x02, 0x03, 0x04) +
            byteArrayOf(0x00, 0x00, 0x00, 0x18) +
            "ftypisom".encodeToByteArray()
        assertEquals(4, mediaDataOffset(validMp4AfterJunk))
    }

    @Test
    fun selectsExternalAudioRenditionWhenVariantOmitsAudioGroupOrDefault() {
        val base = "https://cdn.test/hls/master.m3u8".toHttpUrl()
        val missingGroupMaster = parseHlsMasterPlaylist(
            """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Japanese",LANGUAGE="jpn",AUTOSELECT=YES,DEFAULT=NO,URI="audio/jpn.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720
            video/720p.m3u8
            """.trimIndent(),
            base,
        )
        val pickedMissingGroup = selectHlsAudioRendition(missingGroupMaster, missingGroupMaster.variants.single(), "en")
        assertEquals("https://cdn.test/hls/audio/jpn.m3u8", pickedMissingGroup?.url?.toString())

        val autoSelectEnglishMaster = parseHlsMasterPlaylist(
            """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Spanish",LANGUAGE="es",AUTOSELECT=NO,DEFAULT=NO,URI="audio/es.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",AUTOSELECT=YES,DEFAULT=NO,URI="audio/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,AUDIO="aud"
            video/720p.m3u8
            """.trimIndent(),
            base,
        )
        val pickedEnglish = selectHlsAudioRendition(autoSelectEnglishMaster, autoSelectEnglishMaster.variants.single(), "en")
        assertEquals("https://cdn.test/hls/audio/en.m3u8", pickedEnglish?.url?.toString())
    }

    @Test
    fun keepsMuxedVariantAudioWhenMatchingGroupHasMuxedDefault() {
        val base = "https://cdn.test/hls/master.m3u8".toHttpUrl()
        val master = parseHlsMasterPlaylist(
            """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Default",DEFAULT=YES
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Commentary",LANGUAGE="en",DEFAULT=NO,URI="audio/commentary.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,AUDIO="aud"
            video/720p.m3u8
            """.trimIndent(),
            base,
        )
        assertEquals(null, selectHlsAudioRendition(master, master.variants.single(), "en"))
    }

    @Test
    fun selectsFallbackExternalAudioWhenGroupIdMismatches() {
        val base = "https://cdn.test/hls/master.m3u8".toHttpUrl()
        val master = parseHlsMasterPlaylist(
            """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio-main",NAME="Japanese",LANGUAGE="jpn",DEFAULT=YES,URI="audio/jpn.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,AUDIO="audio-0"
            video/720p.m3u8
            """.trimIndent(),
            base,
        )
        val picked = selectHlsAudioRendition(master, master.variants.single(), "en")
        assertEquals("https://cdn.test/hls/audio/jpn.m3u8", picked?.url?.toString())
    }

    @Test
    fun trackDiscoveryContinuesPastVideoOnlyFirstSegmentUpToLimit() {
        val wanted = setOf("video", "audio")
        assertFalse(shouldStopTrackDiscovery(setOf("video"), wanted, probedSegments = 1))
        assertFalse(shouldStopTrackDiscovery(setOf("video"), wanted, probedSegments = MAX_TRACK_PROBE_SEGMENTS - 1))
        assertTrue(shouldStopTrackDiscovery(setOf("video"), wanted, probedSegments = MAX_TRACK_PROBE_SEGMENTS))
        assertTrue(shouldStopTrackDiscovery(setOf("video", "audio"), wanted, probedSegments = 1))
    }

    @Test
    fun adtsHelpersDetectFrameAndBuildAudioSpecificConfig() {
        // 10-byte ADTS AAC-LC (profile=1 -> objectType=2), 48kHz (idx=3), stereo (ch=2), protection_absent=1 (7-byte header)
        val frame = byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(),
            ((1 shl 6) or (3 shl 2) or 0).toByte(),
            ((2 shl 6) or 0).toByte(),
            0x01,
            0x40.toByte(),
            0xFC.toByte(),
            0x21,
            0x10,
            0x04,
        )
        assertEquals(7, adtsHeaderSize(frame, frame.size))
        assertContentEquals(byteArrayOf(0x11, 0x90.toByte()), adtsToAudioSpecificConfig(frame, frame.size))
        assertEquals(0, adtsHeaderSize(frame, size = 9))
    }

    @Test
    fun matchesDownloadedTargetHandlesAnimeAndProtectsMultiSeasonSeries() {
        val animeItem = downloadItem(url = "https://cdn.test/ep1.m3u8", id = "a1").copy(
            parentMetaId = "anilist:151807",
            videoId = "anilist:151807:1:1",
            seasonNumber = 1,
            episodeNumber = 1,
        )
        assertTrue(
            matchesDownloadedTarget(
                item = animeItem,
                parentMetaId = "anilist:151807",
                seasonNumber = null,
                episodeNumber = 1,
                videoId = "anilist:151807:1",
            ),
        )
        assertFalse(
            matchesDownloadedTarget(
                item = animeItem,
                parentMetaId = "anilist:151807",
                seasonNumber = 1,
                episodeNumber = 2,
                videoId = "anilist:151807:2",
            ),
        )

        val seriesS1E1 = downloadItem(url = "https://cdn.test/s1e1.mp4", id = "s1e1").copy(
            parentMetaId = "tt1234567",
            videoId = "tt1234567:1:1",
            seasonNumber = 1,
            episodeNumber = 1,
        )
        assertFalse(
            matchesDownloadedTarget(
                item = seriesS1E1,
                parentMetaId = "tt1234567",
                seasonNumber = 2,
                episodeNumber = 1,
                videoId = "tt1234567:2:1",
            ),
        )
    }

    @Test
    fun localPlaybackUrlAndVodCacheGuards() {
        assertTrue(isLocalPlaybackUrl("file:///storage/emulated/0/Download/Vortex/ep.mp4"))
        assertTrue(isLocalPlaybackUrl("content://com.example.provider/video.mp4"))
        assertTrue(isLocalPlaybackUrl("/data/user/0/app/files/ep.mp4"))
        assertFalse(isLocalPlaybackUrl("https://cdn.test/ep.mp4"))
        assertFalse(isLocalPlaybackUrl("vortexanime://animekai/151807/1/sub"))

        assertFalse(
            useVodCacheForSource(
                vodCacheEnabled = true,
                youtubeChunked = false,
                adaptive = false,
                loopback = false,
                localFile = true,
            ),
        )
        assertTrue(
            useVodCacheForSource(
                vodCacheEnabled = true,
                youtubeChunked = false,
                adaptive = false,
                loopback = false,
                localFile = false,
            ),
        )
    }
}
