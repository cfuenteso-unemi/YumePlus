/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.web.BrowserCheck
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.Collections

/**
 * r57 SEC4-1: cookies the app adds as a header for one site (sign-in / browser-check pass, [BrowserCheck.withClearance])
 * followed a redirect to any other site, because OkHttp drops only `Authorization` on a host change. Fails on the old
 * code (the tracker got the sign-in cookie). MockWebServer is the HTTP proxy, so it records the exact headers per hop.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrossHostCookiesTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val proxy = MockWebServer()
    private val seen = Collections.synchronizedList(mutableListOf<RecordedRequest>())

    @Before fun setUp() {
        proxy.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request
                val line = request.requestLine
                return when {
                    "site.example/away" in line -> MockResponse.Builder().code(302).addHeader("Location", "http://tracker.example/t").build()
                    "site.example/www" in line -> MockResponse.Builder().code(302).addHeader("Location", "http://www.site.example/w").build()
                    else -> MockResponse.Builder().body("ok").build()
                }
            }
        }
        proxy.start()
    }

    @After fun tearDown() { runCatching { proxy.close() } }

    /** The shared client + an app interceptor that adds the site's WebView cookies, as BrowserCheck does. */
    private fun client(): OkHttpClient = NetworkClient.get(ctx).newBuilder()
        .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(proxy.hostName, proxy.port)))
        .addInterceptor { chain ->
            chain.proceed(BrowserCheck.withClearance(chain.request(), BrowserCheck.Clearance(mapOf("sid" to "user-login"), "PassAgent/1")))
        }
        .build()

    private fun cookieAt(host: String): String =
        seen.last { "//$host/" in it.requestLine }.headers["Cookie"].orEmpty()

    @Test fun signInCookieDoesNotFollowARedirectToAnotherSite() {
        val req = Request.Builder().url("http://site.example/away").header("Cookie", "ext=own").build()
        client().newCall(req).execute().use { assertEquals("ok", it.body.string()) }
        assertTrue("the site itself gets its cookie", cookieAt("site.example").contains("sid=user-login"))
        val tracker = cookieAt("tracker.example")
        assertFalse("the other site must not get the sign-in cookie: $tracker", tracker.contains("user-login"))
        assertTrue("the extension's own header is unchanged (as in OkHttp / CloudStream)", tracker.contains("ext=own"))
    }

    @Test fun redirectWithinTheSiteKeepsTheCookie() {
        client().newCall(Request.Builder().url("http://site.example/www").build()).execute().use { assertEquals("ok", it.body.string()) }
        assertTrue(cookieAt("www.site.example").contains("sid=user-login"))
    }
}
