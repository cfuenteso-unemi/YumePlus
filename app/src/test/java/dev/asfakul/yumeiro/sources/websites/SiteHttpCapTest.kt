/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r55 SEC: a website source page is read with a cap, also when the site sends it without a length (chunked). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SiteHttpCapTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer(); server.start() }
    @After fun tearDown() { server.close() }

    @Test fun chunkedPageOverTheCapIsRefused() {
        val big = Buffer().apply { repeat(7 * 1024) { writeUtf8("x".repeat(1024)) } }
        server.enqueue(MockResponse.Builder().chunkedBody(big, 64 * 1024).build())
        val r = runCatching { runBlocking { SiteHttp.page(server.url("/big").toString(), null) } }
        assertTrue("a 7 MB chunked page was read whole", r.exceptionOrNull()?.message == "Page too large")
    }

    @Test fun normalPageIsRead() {
        server.enqueue(MockResponse.Builder().chunkedBody("<html>Hello ü</html>", 5).addHeader("Content-Type", "text/html; charset=utf-8").build())
        val (text, at) = runBlocking { SiteHttp.page(server.url("/p").toString(), null) }
        assertEquals("<html>Hello ü</html>", text)
        assertTrue(at.endsWith("/p"))
    }
}
