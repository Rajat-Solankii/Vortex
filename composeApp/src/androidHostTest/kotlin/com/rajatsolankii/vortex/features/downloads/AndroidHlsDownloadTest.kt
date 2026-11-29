package com.rajatsolankii.vortex.features.downloads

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
}
