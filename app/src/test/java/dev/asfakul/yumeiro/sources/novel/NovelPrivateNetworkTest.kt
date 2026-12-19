/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r55 SEC (SRC-2 sweep): an LNReader novel plugin asks [NovelEngine] for any URL and gets the answer back, so it
 * must never reach the user's own network (router page, NAS, a loopback server). MockWebServer listens on loopback:
 * every request it receives is one that got through.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NovelPrivateNetworkTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer(); server.start() }
    @After fun tearDown() { server.close() }

    private fun engine() = NovelEngine(context, NovelPlugin("lan-test", "LAN test", "https://example.com", "en", "1", "", ""), "", OkHttpClient())

    @Test fun loopbackIsRefused() {
        server.enqueue(MockResponse.Builder().body("router admin page").build())
        val out = JSONObject(engine().fetchForTest(server.url("/admin").toString(), "{}"))
        assertEquals("request reached the local server", 0, server.requestCount)
        assertEquals(0, out.optInt("status"))
        assertEquals("", out.optString("body"))
    }

    @Test fun localhostNameIsRefused() {
        server.enqueue(MockResponse.Builder().body("torrserver").build())
        JSONObject(engine().fetchForTest("http://localhost:${server.port}/echo", "{\"method\":\"POST\",\"body\":\"x\"}"))
        assertEquals("request reached the local server", 0, server.requestCount)
    }
}
