/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.sources.js.JsBridge
import dev.asfakul.yumeiro.sources.js.JsPreferences
import dev.asfakul.yumeiro.sources.novel.NovelEngine
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.Proxy

/**
 * r56 SEC3: [AccountCookies.ScriptJar] (r55) keeps the WebView store's Google session out of script requests, but
 * cookies also arrive as a `Cookie` header: the shared client's [SessionCookies] store (Google sets cookies on the
 * app's own YouTube Music answers) and app-level interceptors (a site's sign-in / browser-check cookies). A script
 * source (JsBridge) or a novel plugin (NovelEngine) must not send any of them to Google / YouTube, nor see or store
 * the cookies those hosts set. MockWebServer is the HTTP proxy, so it records the exact headers that would leave.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScriptHeaderCookiesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var proxy: MockWebServer
    private lateinit var store: SessionCookies

    @Before fun setUp() {
        proxy = MockWebServer(); proxy.start()
        store = SessionCookies()
        // What the app's own YouTube Music answers leave in the shared store, and a site's own cookie.
        store.save("http://www.youtube.com/".toHttpUrl(), listOf("__Secure-3PSIDCC=google-session; Domain=.youtube.com; Path=/"))
        store.save("http://example.com/".toHttpUrl(), listOf("site=keep; Path=/"))
    }

    @After fun tearDown() { proxy.close() }

    /** Like the shared client: an app-level interceptor adds sign-in cookies, the session store adds its own. */
    private fun appClient(): OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(proxy.hostName, proxy.port)))
        .addInterceptor { c -> c.proceed(c.request().newBuilder().header("Cookie", "SAPISID=signed-in").build()) }
        .addNetworkInterceptor(store)
        .build()

    private fun answer() = MockResponse.Builder().addHeader("Set-Cookie", "SID=new-google-session; Path=/").body("ok").build()

    @Test fun scriptRequestsSendNoHeaderCookiesToGoogle() {
        val bridge = JsBridge(context, appClient(), JsPreferences(context, "acct-hdr"))
        proxy.enqueue(answer()); proxy.enqueue(answer())
        val yt = Json.parseToJsonElement(bridge.handle("http_get", "[null,{},\"http://www.youtube.com/feed/history\",{}]") as String).jsonObject
        bridge.handle("http_get", "[null,{},\"http://example.com/\",{}]")
        val toYoutube = proxy.takeRequest()
        val toSite = proxy.takeRequest()
        assertEquals("www.youtube.com", toYoutube.url.host)
        assertNull("a script request carried cookies to YouTube", toYoutube.headers["Cookie"])
        assertFalse("the script saw YouTube's Set-Cookie", yt["headers"].toString().contains("new-google-session"))
        assertTrue("the shared store kept a cookie YouTube set on a script request",
            store.cookiesFor("http://www.youtube.com/".toHttpUrl()).none { it.name == "SID" })
        // Other sites are unchanged: their sign-in and session cookies still go.
        val site = toSite.headers["Cookie"].orEmpty()
        assertTrue(site, site.contains("SAPISID=signed-in") && site.contains("site=keep"))
        assertEquals("200", yt["statusCode"]!!.jsonPrimitive.content)
    }

    @Test fun novelPluginRequestsSendNoHeaderCookiesToGoogle() {
        val engine = NovelEngine(context, NovelPlugin("acct-hdr", "Header cookies", "https://example.com", "en", "1", "", ""), "", appClient())
        proxy.enqueue(answer()); proxy.enqueue(answer())
        val out = engine.fetchForTest("http://mail.google.com/mail/", "{}")
        engine.fetchForTest("http://example.com/", "{}")
        assertNull("a plugin request carried cookies to Google", proxy.takeRequest().headers["Cookie"])
        assertFalse("the plugin saw Google's Set-Cookie", out.contains("new-google-session"))
        assertTrue(proxy.takeRequest().headers["Cookie"].orEmpty().contains("SAPISID=signed-in"))
    }
}
