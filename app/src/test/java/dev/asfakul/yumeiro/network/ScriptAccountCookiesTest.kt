/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.sources.ecosystem.ScriptHost
import dev.asfakul.yumeiro.sources.js.JsBridge
import dev.asfakul.yumeiro.sources.js.JsPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.UnknownHostException

/**
 * r55 SEC: the YouTube sign-in keeps the user's Google session in the WebView cookie store. A script source
 * (SkyStream / Vega / Mangayomi JS) could read it with `getCookies("https://www.youtube.com/")` and its requests to
 * Google / YouTube carried it. Neither may happen; every other site works as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScriptAccountCookiesTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val oldCookies = ScriptHost.cookieReader

    @After fun tearDown() { ScriptHost.cookieReader = oldCookies }

    @Test fun accountHosts() {
        for (h in listOf("youtube.com", "www.youtube.com", "music.youtube.com", "M.YouTube.com.", "google.com", "accounts.google.com",
            "mail.google.com", "myaccount.google.com", "www.google.co.uk", "google.com.bd", "google.de"))
            assertTrue(h, AccountCookies.isAccountHost(h))
        for (h in listOf("example.com", "notyoutube.com", "youtube.com.evil.example", "google.com.evil.example", "googlevideo.com",
            "notgoogle.com", "1.1.1.1", "", null))
            assertFalse("$h", AccountCookies.isAccountHost(h))
        assertTrue(AccountCookies.isAccountUrl("https://user@www.youtube.com/feed"))
        assertFalse(AccountCookies.isAccountUrl("https://www.youtube.com.evil.example/"))
    }

    @Test fun getCookiesNeverHandsOutTheGoogleSession() {
        val asked = mutableListOf<String>()
        ScriptHost.cookieReader = { url -> asked += url; "SAPISID=secret; __Secure-3PSID=secret" }
        val host = ScriptHost(JsBridge(context, OkHttpClient(), JsPreferences(context, "acct")), ScriptHost.KvStore(context, "acct"), "acct",
            System.currentTimeMillis() + 60_000)
        for (u in listOf("https://www.youtube.com/", "https://accounts.google.com/", "https://music.youtube.com/", "https://www.google.co.uk/"))
            assertEquals(u, "{}", host.handle("web_cookies", "[\"$u\"]"))
        assertEquals("the WebView store was read for an account host", emptyList<String>(), asked)
        // Other public sites still get their cookies (the Vega site check needs them).
        val o = Json.parseToJsonElement(host.handle("web_cookies", "[\"https://1.1.1.1/\"]") as String).jsonObject
        assertEquals(setOf("SAPISID", "__Secure-3PSID"), o.keys)
    }

    @Test fun scriptRequestsCarryNoGoogleSession() {
        val loaded = mutableListOf<String>()
        val saved = mutableListOf<String>()
        val jar = object : CookieJar {
            override fun loadForRequest(url: HttpUrl): List<Cookie> { loaded += url.host; return emptyList() }
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) { saved += url.host }
        }
        // No real network: the cookie jar is asked before any connection, then DNS fails.
        val offline = OkHttpClient.Builder().cookieJar(jar).dns(object : Dns {
            override fun lookup(hostname: String) = throw UnknownHostException(hostname)
        }).build()
        val bridge = JsBridge(context, offline, JsPreferences(context, "acct-jar"))
        for (u in listOf("https://www.youtube.com/feed/history", "https://mail.google.com/mail/", "https://example.com/"))
            bridge.handle("http_get", "[null,{},\"$u\",{}]")
        assertEquals(listOf("example.com"), loaded)
        assertTrue(saved.isEmpty())
    }
}
