/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineRuntime
import dev.asfakul.yumeiro.online.web.BrowserCheck
import dev.asfakul.yumeiro.online.web.VerificationCenter
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.atomic.AtomicInteger

/**
 * r54 item 29 (owner: "XD MOVIE works in CloudStream, AnymeX, Xengetsu and Skystream, not in Yumeiro").
 *
 * XD Movies passes Cloudflare in its own hidden WebView and then sends the pass cookie (cf_clearance) together with the
 * user agent that earned it. A Cloudflare pass is only valid with that agent. This local site behaves the same: it
 * answers 200 only to the extension's own pass + agent, and a Cloudflare check (403, cf-mitigated: challenge) to
 * anything else — including Yumeiro's own pass. The requests go through the real extension client.
 *
 * Before: Yumeiro replaced the extension's cookie and agent with its own pass for the site (→ check page every time),
 * and on a check opened its own WebView for ~20 s before the extension could react. After: an extension's own pass
 * goes out unchanged and a check comes back to it at once, as in CloudStream. Log tag YuR54Pass.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R54OwnPassDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private lateinit var host: String
    private val passed = AtomicInteger()
    private val checks = AtomicInteger()
    private val browser = AtomicInteger()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.headers["Sec-Fetch-Mode"].equals("navigate", true) || request.headers["X-Requested-With"] != null) {
                    browser.incrementAndGet()
                }
                val cookie = request.headers["Cookie"].orEmpty()
                val agent = request.headers["User-Agent"].orEmpty()
                if ("cf_clearance=$OWN_PASS" in cookie && agent == OWN_AGENT) {
                    passed.incrementAndGet()
                    return MockResponse.Builder().code(200).addHeader("Content-Type", "text/html; charset=UTF-8").body(CONTENT).build()
                }
                checks.incrementAndGet()
                return MockResponse.Builder().code(403).addHeader("Server", "cloudflare").addHeader("cf-mitigated", "challenge")
                    .addHeader("cf-ray", "8f00000000000054-DAC").addHeader("Content-Type", "text/html; charset=UTF-8")
                    .body(CHECK_PAGE).build()
            }
        }
        server.start()
        host = server.hostName
        base = "http://$host:${server.port}"
        OnlineRuntime.init(ctx)
        BrowserCheck.init(ctx)
        VerificationCenter.init(ctx)
        VerificationCenter.forget(host)
        BrowserCheck.forget(host)
    }

    @After fun tearDown() {
        runCatching { VerificationCenter.forget(host) }
        runCatching { BrowserCheck.forget(host) }
        runCatching { server.close() }
    }

    private fun get(path: String, cookie: String): Pair<Int, String> {
        val request = Request.Builder().url("$base$path").header("User-Agent", OWN_AGENT).header("Cookie", cookie).build()
        return OnlineRuntime.extensionClient(ctx).newCall(request).execute().use { it.code to it.body.string() }
    }

    /** A stale own pass: the check goes straight back to the extension (it solves it its own way). */
    @Test fun a_checkOnOwnPassComesBackAtOnce() {
        val started = System.currentTimeMillis()
        val (code, _) = get("/movies", "cf_clearance=stale; xd_pref=1")
        val took = System.currentTimeMillis() - started
        Log.i(TAG, "R54_PASS_STALE code=$code tookMs=$took checks=${checks.get()} browser=${browser.get()}")
        assertEquals("the extension did not get the check page back", 403, code)
        assertTrue("Yumeiro held the extension's request for ${took}ms (own WebView pass) before returning the check", took < 8_000)
    }

    /** Yumeiro holds its own pass for the site: the extension's pass and agent must still go out unchanged. */
    @Test fun b_ownPassAndAgentGoOutUnchanged() {
        BrowserCheck.rememberForTest(host, BrowserCheck.Clearance(mapOf("cf_clearance" to "yumeiro-pass"), "YumeiroAgent/1.0"))
        val (code, body) = get("/movies", "cf_clearance=$OWN_PASS; xd_pref=1")
        Log.i(TAG, "R54_PASS_OWN code=$code passed=${passed.get()} checks=${checks.get()} browser=${browser.get()}")
        assertEquals("Yumeiro replaced the extension's pass/agent (checks=${checks.get()})", 200, code)
        assertTrue("XD Pass Film" in body)
        val again = get("/search?s=love", "cf_clearance=$OWN_PASS").first
        assertEquals(200, again)
        assertEquals("a request met the check", 0, checks.get())
    }

    private companion object {
        const val TAG = "YuR54Pass"
        const val OWN_PASS = "xd-own-pass-54"
        const val OWN_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        const val CONTENT = "<html><head><title>XD</title></head><body><a href=\"/f/1\">XD Pass Film</a></body></html>"
        const val CHECK_PAGE = "<!DOCTYPE html><html><head><title>Just a moment...</title></head><body>" +
            "<div id=\"challenge-running\">Checking your browser</div>" +
            "<script src=\"/cdn-cgi/challenge-platform/h/g/orchestrate/chl_page/v1\"></script></body></html>"
    }
}
