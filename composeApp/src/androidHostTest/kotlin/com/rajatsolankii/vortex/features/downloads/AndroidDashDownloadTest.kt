package com.rajatsolankii.vortex.features.downloads

import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AndroidDashDownloadTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun supportsDashSourcesOnAndroidAndRejectsUnsupportedSchemes() {
        assertTrue(isSupportedDownloadSource("https://cdn.test/video/manifest.mpd", supportsHls = true, supportsDash = true))
        assertTrue(isSupportedDownloadSource("https://cdn.test/video/manifest.mpd?sig=1", supportsHls = true, supportsDash = true))
        assertTrue(isSupportedDownloadSource("https://cdn.test/stream", streamType = "dash", supportsHls = true, supportsDash = true))
        assertFalse(isSupportedDownloadSource("https://cdn.test/video/manifest.mpd", supportsHls = true, supportsDash = false))
        assertFalse(isSupportedDownloadSource("https://cdn.test/stream", streamType = "dash", supportsHls = true, supportsDash = false))
        assertFalse(isSupportedDownloadSource("https://cdn.test/file.torrent", supportsHls = true, supportsDash = true))
        assertFalse(isSupportedDownloadSource("magnet:?xt=urn:btih:abc", supportsHls = true, supportsDash = true))
        assertFalse(isSupportedDownloadSource("vortexanime://anipm/123/1/sub", supportsHls = true, supportsDash = true))

        assertTrue("https://cdn.test/a/b.mpd".isDashDownloadUrl())
        assertTrue("https://cdn.test/a/b.mpd?token=xyz".isDashDownloadUrl())
        assertEquals("mp4", "https://cdn.test/a/b.mpd?token=xyz".fileExtensionFromUrl())
        assertEquals("mp4", "https://cdn.test/stream".fileExtensionFromUrl(streamType = "dash"))
    }

    @Test
    fun parsesSegmentTemplateWithTimelineAndTemplateFormatting() {
        val mpd = """
            <?xml version="1.0" encoding="UTF-8"?>
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="PT12S">
              <Period>
                <AdaptationSet contentType="video" mimeType="video/mp4">
                  <SegmentTemplate timescale="1000" startNumber="1" initialization="init-${'$'}RepresentationID${'$'}.m4s" media="chunk-${'$'}RepresentationID${'$'}-${'$'}Number%03d${'$'}-${'$'}Time${'$'}-${'$'}${'$'}.m4s">
                    <SegmentTimeline>
                      <S t="0" d="4000" r="1"/>
                      <S d="4000"/>
                    </SegmentTimeline>
                  </SegmentTemplate>
                  <Representation id="1080p" bandwidth="4000000" width="1920" height="1080" codecs="avc1.640028"/>
                  <Representation id="4k" bandwidth="15000000" width="3840" height="2160" codecs="avc1.640033"/>
                </AdaptationSet>
                <AdaptationSet contentType="audio" mimeType="audio/mp4" lang="en">
                  <SegmentTemplate timescale="48000" startNumber="0" initialization="aud-init.m4s" media="aud-${'$'}Number${'$'}.m4s">
                    <SegmentTimeline>
                      <S t="0" d="192000" r="-1"/>
                    </SegmentTimeline>
                  </SegmentTemplate>
                  <Representation id="a1" bandwidth="128000" codecs="mp4a.40.2"/>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val manifest = parseDashManifest(mpd, "https://cdn.test/dash/stream.mpd".toHttpUrl())
        assertFalse(manifest.isDynamic)
        val video = assertNotNull(selectPreferredDashVideoTrack(manifest.videoTracks))
        assertEquals("1080p", video.id)
        assertEquals("https://cdn.test/dash/init-1080p.m4s", video.initSegment?.url.toString())
        assertEquals(
            listOf(
                "https://cdn.test/dash/chunk-1080p-001-0-$.m4s",
                "https://cdn.test/dash/chunk-1080p-002-4000-$.m4s",
                "https://cdn.test/dash/chunk-1080p-003-8000-$.m4s",
            ),
            video.segments.map { it.url.toString() },
        )
        val audio = assertNotNull(selectPreferredDashAudioTrack(manifest.audioTracks, deviceLanguage = "en"))
        assertEquals(3, audio.segments.size)
        assertEquals("https://cdn.test/dash/aud-0.m4s", audio.segments.first().url.toString())
    }

    @Test
    fun parsesFixedDurationTemplateAndSegmentListAndPrefersAvcAndAac() {
        val mpd = """
            <MPD type="static" mediaPresentationDuration="PT10S">
              <Period>
                <AdaptationSet mimeType="video/webm">
                  <SegmentTemplate timescale="1" duration="5" startNumber="1" media="vp9_${'$'}Number${'$'}.webm"/>
                  <Representation id="vp9" bandwidth="4000000" width="1920" height="1080" codecs="vp09.00.41.08"/>
                </AdaptationSet>
                <AdaptationSet mimeType="video/mp4">
                  <SegmentTemplate timescale="1" duration="5" startNumber="1" initialization="v_init.mp4" media="v_${'$'}Number${'$'}.m4s"/>
                  <Representation id="avc" bandwidth="3000000" width="1920" height="1080" codecs="avc1.640028"/>
                </AdaptationSet>
                <AdaptationSet mimeType="audio/mp4" lang="ja">
                  <Representation id="ja_aac" bandwidth="128000" codecs="mp4a.40.2">
                    <SegmentList duration="5" timescale="1">
                      <Initialization sourceURL="a.mp4" range="0-99"/>
                      <SegmentURL media="a.mp4" mediaRange="100-199"/>
                      <SegmentURL media="a.mp4" mediaRange="200-299"/>
                    </SegmentList>
                  </Representation>
                </AdaptationSet>
                <AdaptationSet mimeType="audio/mp4" lang="en">
                  <Representation id="en_aac" bandwidth="128000" codecs="mp4a.40.2">
                    <BaseURL>en.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val manifest = parseDashManifest(mpd, "https://cdn.test/content/manifest.mpd".toHttpUrl())
        val video = assertNotNull(selectPreferredDashVideoTrack(manifest.videoTracks))
        assertEquals("avc", video.id)
        assertEquals(2, video.segments.size)

        val jaTrack = manifest.audioTracks.first { it.id == "ja_aac" }
        assertEquals(0L..99L, jaTrack.initSegment?.byteRange)
        assertEquals(100L..199L, jaTrack.segments[0].byteRange)
        assertEquals(200L..299L, jaTrack.segments[1].byteRange)

        val pickedAudio = assertNotNull(selectPreferredDashAudioTrack(manifest.audioTracks, deviceLanguage = "en"))
        assertEquals("en_aac", pickedAudio.id)
        assertTrue(pickedAudio.singleFile)
    }

    @Test
    fun detectsDisguisedDashManifestAndDownloadsSegments() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/manifest" -> MockResponse()
                    .setHeader("Content-Type", "text/plain")
                    .setBody(
                        """
                        <?xml version="1.0"?>
                        <MPD type="static" mediaPresentationDuration="PT4S">
                          <Period>
                            <AdaptationSet contentType="video" mimeType="video/mp4">
                              <SegmentTemplate timescale="1" duration="2" startNumber="1" initialization="init.bin" media="seg${'$'}Number${'$'}.bin"/>
                              <Representation id="v1" bandwidth="1000000" width="640" height="360" codecs="avc1.42e01e"/>
                            </AdaptationSet>
                          </Period>
                        </MPD>
                        """.trimIndent(),
                    )
                "/init.bin" -> MockResponse().setBody("INIT-")
                "/seg1.bin" -> MockResponse().setBody("ONE-")
                "/seg2.bin" -> MockResponse().setBody("TWO")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val item = downloadItem(url = server.url("/manifest").toString(), id = "dash-disguised")
                .copy(fileName = "dash_disguised.mp4")
            val result = transferAndroidDownload(
                item = item,
                directory = folder.root,
                validator = null,
                onHeaders = { _, _ -> },
                onProgress = { _, _ -> },
            )
            assertEquals("INIT-ONE-TWO", result.readText())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun downloadsSingleFileSegmentBaseDirectlyWithoutRemux() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/movie.mpd" -> MockResponse()
                    .setHeader("Content-Type", "application/dash+xml")
                    .setBody(
                        """
                        <MPD type="static" mediaPresentationDuration="PT10S">
                          <Period>
                            <AdaptationSet contentType="video" mimeType="video/mp4">
                              <Representation id="v1" bandwidth="2000000" width="1280" height="720" codecs="avc1.64001f">
                                <BaseURL>single.mp4</BaseURL>
                              </Representation>
                            </AdaptationSet>
                          </Period>
                        </MPD>
                        """.trimIndent(),
                    )
                "/single.mp4" -> MockResponse().setBody("FULL-MP4-BYTES")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val item = downloadItem(url = server.url("/movie.mpd").toString(), id = "dash-single")
                .copy(fileName = "dash_single.mp4")
            val result = transferAndroidDownload(
                item = item,
                directory = folder.root,
                validator = null,
                onHeaders = { _, _ -> },
                onProgress = { _, _ -> },
            )
            assertEquals("FULL-MP4-BYTES", result.readText())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rejectsDrmAndDynamicManifestsWithoutRetrying() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/drm.mpd" -> MockResponse().setBody(
                    """
                    <MPD type="static" mediaPresentationDuration="PT10S">
                      <Period>
                        <AdaptationSet contentType="video" mimeType="video/mp4">
                          <ContentProtection schemeIdUri="urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"/>
                          <Representation id="v1" bandwidth="2000000"><BaseURL>enc.mp4</BaseURL></Representation>
                        </AdaptationSet>
                      </Period>
                    </MPD>
                    """.trimIndent(),
                )
                "/live.mpd" -> MockResponse().setBody(
                    """
                    <MPD type="dynamic">
                      <Period>
                        <AdaptationSet contentType="video" mimeType="video/mp4">
                          <Representation id="v1" bandwidth="2000000"><BaseURL>live.mp4</BaseURL></Representation>
                        </AdaptationSet>
                      </Period>
                    </MPD>
                    """.trimIndent(),
                )
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val drmError = assertFailsWith<NonRetryableDownloadException> {
                transferAndroidDownload(
                    item = downloadItem(server.url("/drm.mpd").toString(), "drm").copy(fileName = "drm.mp4"),
                    directory = folder.root,
                    validator = null,
                    onHeaders = { _, _ -> },
                    onProgress = { _, _ -> },
                )
            }
            assertTrue(drmError.message.orEmpty().contains("DRM", ignoreCase = true))
            assertFalse(shouldRetryAndroidDownload(drmError, 0))

            val liveError = assertFailsWith<NonRetryableDownloadException> {
                transferAndroidDownload(
                    item = downloadItem(server.url("/live.mpd").toString(), "live").copy(fileName = "live.mp4"),
                    directory = folder.root,
                    validator = null,
                    onHeaders = { _, _ -> },
                    onProgress = { _, _ -> },
                )
            }
            assertTrue(liveError.message.orEmpty().contains("Live", ignoreCase = true))
            assertFalse(shouldRetryAndroidDownload(liveError, 0))
            assertTrue(shouldRetryAndroidDownload(IOException("transient"), 0))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun parsesIso8601DurationsAndExpandsDoubleDollar() {
        assertEquals(12_500_000L, parseIso8601DurationUs("PT12.5S"))
        assertEquals(3_661_000_000L, parseIso8601DurationUs("PT1H1M1S"))
        assertEquals(90_000_000_000L, parseIso8601DurationUs("P1DT1H"))
        assertEquals(
            "v_720p_0004_12000_2500000_$.m4s",
            expandDashTemplate("v_${'$'}RepresentationID${'$'}_${'$'}Number%04d${'$'}_${'$'}Time${'$'}_${'$'}Bandwidth${'$'}_${'$'}${'$'}.m4s", "720p", 2_500_000L, 4L, 12_000L),
        )
    }
}
