/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.sources.websites.SiteLinks
import dev.asfakul.yumeiro.sources.websites.SitePlay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * 22-Dec item 2 (website address as an extension), on a device: an ad-heavy title page. Its first frame is a
 * video-ad frame (VAST path), its second the real player. Both frames hold a `<video>`.
 *  - the page's player links never include the ad frame;
 *  - SitePlay plays only the real video, and never asks the ad server for anything.
 * The site is on 127.0.0.1 and the frames on "localhost", so they count as other hosts, as on a real site.
 */
@RunWith(AndroidJUnit4::class)
class R66WebsiteAdsDeviceTest {
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }
    private val asked = Collections.synchronizedList(ArrayList<String>())
    private val server = MockWebServer()

    private fun log(s: String) = Log.i("R66_WEBADS", s)

    private fun page(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "text/html; charset=utf-8")
        .body("<html><head><title>Mock Movies</title></head><body>$body</body></html>").build()

    private fun start(): String {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                asked += path
                val other = "http://localhost:${server.port}"
                return when (path) {
                    "/movie/big-film/" -> page(
                        """<h1>Big Film</h1>
                        <iframe src="$other/ads/vast/frame.html" title="Sponsored"></iframe>
                        <iframe src="$other/embed/big-film" title="Player"></iframe>""",
                    )
                    "/ads/vast/frame.html" -> page("""<video src="$other/ads/vast/clip.mp4"></video>""")
                    "/embed/big-film" -> page("""<video src="$other/media/big-film.mp4"></video>""")
                    else -> MockResponse.Builder().code(404).body("no").build()
                }
            }
        }
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
        return "http://127.0.0.1:${server.port}/movie/big-film/"
    }

    @After fun tearDown() {
        runCatching { server.close() }
        dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = false
    }

    @Test fun adFramesAreNeverPlayedOnAnAdHeavyPage() {
        val title = start()
        val html = """<iframe src="http://localhost:${server.port}/ads/vast/frame.html" title="Sponsored"></iframe>
            <iframe src="http://localhost:${server.port}/embed/big-film" title="Player"></iframe>"""
        val links = SiteLinks.of(html, title)
        log("links=${links.map { it.url.substringAfter(":${server.port}") }}")
        assertTrue("the ad frame is taken for a player: $links", links.none { it.url.contains("/ads/") })
        assertEquals("the real player frame is missing: $links", 1, links.size)

        val played = Collections.synchronizedList(ArrayList<String>())
        val pageLinks = runBlocking { SiteLinks.of(dev.asfakul.yumeiro.sources.websites.SiteHttp.fetch(title, null), title) }
        val ok = runBlocking {
            withTimeout(60_000) { SitePlay("Mock Movies", title).run(pageLinks, {}) { played += it.url } }
        }
        log("played=$played asked=$asked")
        assertTrue("nothing played", ok && played.isNotEmpty())
        assertTrue("an ad clip was handed to the player: $played", played.none { it.contains("/ads/") })
        assertTrue("the real video was not found: $played", played.any { it.endsWith("/media/big-film.mp4") })
        assertTrue("the ad server was asked: $asked", asked.none { it.startsWith("/ads/") })
        log("RESULT_WEBADS PASS")
    }
}
