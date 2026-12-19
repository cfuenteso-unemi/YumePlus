/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import android.app.Application
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.UriUtil
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.AccessLadder
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlinePlayback
import dev.asfakul.yumeiro.sources.websites.SitePlay
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections

/**
 * r62 item 3: a website's stream host that hot-link checks like a real CDN: the HLS playlist, its AES key and every
 * segment are refused (403) unless the site's Referer and Origin come with them. The requests go through the
 * player's own data source chain ([StreamMediaFactory.mediaChain]), from a link made the way a website source makes
 * it ([SitePlay.mediaHeaders] -> [OnlinePlayback.request]).
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebsiteStreamHeadersTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var cdn: MockWebServer
    private val seen = Collections.synchronizedList(ArrayList<RecordedRequest>())
    private val refused = Collections.synchronizedList(ArrayList<String>())

    @Before fun setUp() {
        cdn = MockWebServer()
        cdn.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request
                val path = request.url.encodedPath
                val ok = request.headers["Referer"]?.startsWith(SITE) == true && request.headers["Origin"] == SITE
                if (!ok) { refused += path; return MockResponse.Builder().code(403).body("hotlink").build() }
                return when {
                    path.endsWith(".m3u8") -> MockResponse.Builder().addHeader("Content-Type", "application/vnd.apple.mpegurl").body(PLAYLIST).build()
                    path.endsWith(".key") -> MockResponse.Builder().body(okio.Buffer().write(ByteArray(16) { it.toByte() })).build()
                    else -> MockResponse.Builder().addHeader("Content-Type", "video/mp2t").body(okio.Buffer().write(ByteArray(188) { 0x47 })).build()
                }
            }
        }
        cdn.start()
    }

    @After fun tearDown() { cdn.close() }

    private fun linkOf(url: String, headers: Map<String, String>) = OnlineLink(
        name = "Site", source = "Mock Movies", url = url, referer = PAGE, quality = 720, isHls = true, isDash = false, headers = headers,
    )

    /** Opens [url] through the player's chain while [key] is the playing video; the body, or the HTTP code it failed with. */
    private fun open(key: String, url: String): Pair<Int, ByteArray> {
        val ds = StreamMediaFactory.mediaChain(context) { key }.factory.createDataSource()
        return try {
            ds.open(DataSpec(Uri.parse(url)))
            200 to DataSourceUtil.readToEnd(ds)
        } catch (e: java.io.IOException) {
            val http = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull() ?: throw e
            http.responseCode to ByteArray(0)
        } finally { ds.close() }
    }

    /** The playlist, then its key and segments, as the HLS loader asks for them. */
    private fun playAll(request: StreamRequest): Int {
        StreamRepository.register(request)
        val (code, body) = open(request.url, request.url)
        if (code != 200) return code
        val list = HlsPlaylistParser().parse(Uri.parse(request.url), body.inputStream()) as HlsMediaPlaylist
        val urls = list.segments.flatMap { s -> listOfNotNull(s.fullSegmentEncryptionKeyUri, s.url) }
            .map { UriUtil.resolve(list.baseUri, it) }.distinct()
        assertTrue("the playlist names a key and segments: $urls", urls.any { it.endsWith(".key") } && urls.count { it.endsWith(".ts") } == 2)
        return urls.map { open(request.url, it).first }.firstOrNull { it != 200 } ?: 200
    }

    @Test fun a_websiteLinkSendsRefererOriginAgentAndCookieOnPlaylistKeyAndSegments() {
        val url = cdn.url("/hls/master.m3u8").toString()
        val headers = SitePlay.mediaHeaders(url, PAGE, stream = true, agent = UA)
        assertEquals("a stream on another host gets the page's Origin", SITE, headers["Origin"])
        val request = OnlinePlayback.request("Dune", linkOf(url, headers), emptyList()).copy(cookie = "cf_clearance=abc")
        assertEquals(200, playAll(request))
        assertTrue("nothing refused: $refused", refused.isEmpty())
        assertEquals("playlist + key + 2 segments", 4, seen.size)
        seen.forEach { r ->
            assertEquals(r.url.encodedPath, PAGE, r.headers["Referer"])
            assertEquals(r.url.encodedPath, SITE, r.headers["Origin"])
            assertEquals(r.url.encodedPath, UA, r.headers["User-Agent"])
            assertTrue(r.url.encodedPath, r.headers["Cookie"].orEmpty().contains("cf_clearance=abc"))
        }
    }

    @Test fun b_refusedWithoutOriginThenTheLadderRetriesWithTheSitesHeadersAndRecovers() {
        val url = cdn.url("/hls/master.m3u8").toString()
        // A link as an extension (or an older Yumeiro) made it: the page as Referer, no Origin.
        val original = OnlinePlayback.request("Dune", linkOf(url, emptyMap()), emptyList())
        assertEquals("refused first", 403, playAll(original))
        // The player's first header step (RecoveryRouter -> AccessLadder): like a browser, with the page's Origin.
        val retry = AccessLadder.variant(original, AccessLadder.Step.BROWSER, SITE)
        assertNotNull(retry)
        assertEquals(SITE, retry!!.origin)
        assertEquals("the site's Referer is kept", PAGE, retry.referer)
        refused.clear(); seen.clear()
        assertEquals("recovered on the retry", 200, playAll(retry))
        assertTrue("every request of the retry passed: $refused", refused.isEmpty())
        assertEquals(4, seen.size)
        assertTrue(seen.all { it.headers["Origin"] == SITE && it.headers["Referer"] == PAGE })
    }

    @Test fun c_theLadderNeverStripsTheSitesOwnReferer() {
        val r = StreamRequest(url = "https://cdn.host.example/v/master.m3u8", referer = PAGE)
        assertNull("no 'without referer' step when the Referer is the site's", AccessLadder.variant(r, AccessLadder.Step.NO_REFERER, SITE))
        assertNull(AccessLadder.variant(r.copy(referer = null, headers = mapOf("Origin" to SITE)), AccessLadder.Step.NO_REFERER, SITE))
        val embed = r.copy(referer = "https://embed.other.example/e/1")
        assertNotNull("an embed's Referer can still be dropped", AccessLadder.variant(embed, AccessLadder.Step.NO_REFERER, SITE))
        // The steps that remain keep a Referer on every request.
        AccessLadder.Step.entries.mapNotNull { AccessLadder.variant(r, it, SITE) }.forEach { v -> assertTrue(v.toString(), !v.referer.isNullOrBlank()) }
    }

    @Test fun d_sameHostStreamsGetNoOriginAndFilesGetNone() {
        assertNull(SitePlay.mediaHeaders("https://site.example/wp-content/v.m3u8", PAGE, stream = true, agent = UA)["Origin"])
        assertNull(SitePlay.mediaHeaders("https://cdn.example/v.mp4", PAGE, stream = false, agent = UA)["Origin"])
        assertEquals(UA, SitePlay.mediaHeaders("https://cdn.example/v.mp4", PAGE, stream = false, agent = UA)["User-Agent"])
        assertEquals("http://127.0.0.1:8080", SitePlay.originOf("http://127.0.0.1:8080/x"))
    }

    companion object {
        const val SITE = "https://site.example"
        const val PAGE = "https://site.example/movie/dune-2026/"
        const val UA = "Mozilla/5.0 (Linux; Android 16) YumeiroTest"
        val PLAYLIST = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:4
            #EXT-X-MEDIA-SEQUENCE:0
            #EXT-X-KEY:METHOD=AES-128,URI="/hls/k1.key",IV=0x00000000000000000000000000000001
            #EXTINF:4.0,
            /hls/seg0.ts
            #EXTINF:4.0,
            /hls/seg1.ts
            #EXT-X-ENDLIST
        """.trimIndent()
    }
}
