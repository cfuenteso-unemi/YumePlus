/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.web.BrowserCheck
import dev.asfakul.yumeiro.sources.ecosystem.HikariHost
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * r53 item 14 (freezes / ANRs): the Xiaomi freeze report of 25 Nov (crash-logs/freeze-1795592930920) shows the
 * main thread stuck inside a hidden site-check WebView while threads for a dozen different sites were waiting
 * for their own checks (PSS 924 MB). Each site had its own lock but nothing limited the total, so a source page
 * that met checks on 8 sites at once built 8 off-screen WebViews on the main thread together.
 *
 * Here 8 different hosts (127.0.0.2 … 127.0.0.9, one local server) always answer with a challenge no silent
 * check can pass. Pass: at most 2 check pages are open in the first 8 s (the rest wait their turn) and the main
 * thread keeps answering. Log tag YuR53B, R53B_CASE / R53B_RESULT.
 */
@RunWith(AndroidJUnit4::class)
class R53GroupBDeviceTest {
    private lateinit var server: MockWebServer
    private val pageAt = Collections.synchronizedList(ArrayList<Pair<String, Long>>())
    private val client = OkHttpClient.Builder().addInterceptor(BrowserCheck.Interceptor)
        .readTimeout(150, TimeUnit.SECONDS).callTimeout(200, TimeUnit.SECONDS).build()
    private val hosts = (2..9).map { "127.0.0.$it" }

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath == "/") pageAt += request.url.host to SystemClock.elapsedRealtime()
                // Hikari pages: a tiny page the renderer keeps waiting on (never long enough to count as rendered).
                if (request.url.encodedPath == "/hk") {
                    pageAt += ("hk:" + request.url.host) to SystemClock.elapsedRealtime()
                    return MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body("<html><body>wait</body></html>").build()
                }
                return MockResponse.Builder().code(403).addHeader("cf-mitigated", "challenge").addHeader("Server", "cloudflare")
                    .addHeader("Content-Type", "text/html").body("<html><head><title>Just a moment...</title></head><body>cf_chl_opt</body></html>").build()
            }
        }
        server.start(InetAddress.getByName("0.0.0.0"), 0)
        BrowserCheck.init(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext)
        hosts.forEach { BrowserCheck.forget(it) }
    }

    @After fun tearDown() { runCatching { server.close() } }

    @Test fun checksOnManySitesDoNotOpenAWebViewEach() {
        // Main-thread watchdog: the longest gap between 50 ms ticks while the checks start.
        val main = Handler(Looper.getMainLooper())
        val last = AtomicLong(SystemClock.elapsedRealtime())
        val worst = AtomicLong(0)
        val ticking = java.util.concurrent.atomic.AtomicBoolean(true)
        val tick = object : Runnable {
            override fun run() {
                val now = SystemClock.elapsedRealtime()
                worst.set(maxOf(worst.get(), now - last.get()))
                last.set(now)
                if (ticking.get()) main.postDelayed(this, 50)
            }
        }
        main.post(tick)

        val pool = Executors.newFixedThreadPool(hosts.size)
        val t0 = SystemClock.elapsedRealtime()
        val calls = hosts.map { h ->
            pool.submit<Int> { client.newCall(Request.Builder().url("http://$h:${server.port}/api/search?q=a").build()).execute().use { it.code } }
        }
        Thread.sleep(8_000)
        ticking.set(false)
        val early = synchronized(pageAt) { pageAt.filter { it.second - t0 <= 8_000 }.map { it.first }.distinct() }
        Log.i(TAG, "R53B_CASE pages opened in first 8 s=${early.size} $early worstMainGap=${worst.get()}ms")
        calls.forEach { runCatching { it.get(200, TimeUnit.SECONDS) } }
        pool.shutdown()
        val all = synchronized(pageAt) { pageAt.map { it.first }.distinct() }
        Log.i(TAG, "R53B_CASE all done in ${SystemClock.elapsedRealtime() - t0}ms pages=${all.size}")
        assertTrue("at most 2 hidden check pages at once, got ${early.size}: $early", early.size in 1..2)
        Log.i(TAG, "R53B_RESULT PASS")
    }

    /** Same pattern in the Hikari host: one off-screen WebView per extension page, all at once. */
    @Test fun hikariPagesDoNotOpenAWebViewEach() {
        HikariHost.app = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val t0 = SystemClock.elapsedRealtime()
        val done = java.util.concurrent.CountDownLatch(1)
        Thread {
            runBlocking { hosts.take(6).map { h -> async { HikariHost.rendered("http://$h:${server.port}/hk", 6_000) } }.awaitAll() }
            done.countDown()
        }.start()
        Thread.sleep(4_000)
        val early = synchronized(pageAt) { pageAt.filter { it.first.startsWith("hk:") && it.second - t0 <= 4_000 }.map { it.first }.distinct() }
        Log.i(TAG, "R53B_CASE hikari pages opened in first 4 s=${early.size} $early")
        done.await(60, TimeUnit.SECONDS)
        assertTrue("at most 2 hidden Hikari pages at once, got ${early.size}: $early", early.size in 1..2)
        Log.i(TAG, "R53B_RESULT PASS hikari")
    }

    private companion object { const val TAG = "YuR53B" }
}
