/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.websites.SiteProbe
import dev.asfakul.yumeiro.sources.websites.WebsiteSources
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r62 items 2B / 4 (owner): each of the five live website sources plays, and how long each step takes, so the
 * resolution speed can be compared before and after (AUDIT_WEBSITES.md). Per site, the same first title of its home
 * page every time:
 *  - add = reading the site and adding it; home = its front page rows; load = the title page;
 *  - firstLink / allLinks = the source's own loadLinks (time to its first playable link, and until it is done);
 *  - firstFrame = Play in the app's own session up to the first picture.
 * One log line per site: `R62SPEED <site> add=… home=… load=… firstLink=… allLinks=… links=… firstFrame=… verdict=…`.
 * A site that asks for a per-play human check (Cloudflare Turnstile) from this runner is reported MANUAL, never PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R62WebsiteSpeedDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("MTDeviceTest", "r62web $s")
    private val added = ArrayList<String>()

    @Before fun setUp() {
        PlaybackDiagnostics.reset("")
        rule.waitForIdle()
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        ExtensionManager.start(ctx)
    }

    @After fun cleanUp() {
        rule.runOnUiThread { runCatching { OnlineSession.end() } }
        added.forEach { base -> runCatching { WebsiteSources.remove(ctx, base) } }
    }

    @Test fun a_emwbd() = site("emwbd.site")
    @Test fun b_hamyra() = site("hamyra.xyz")
    @Test fun c_mlfbd() = site("mlfbd.best")
    @Test fun d_movibd() = site("movibd.top")
    @Test fun e_hdwebmovies() = site("ww3.hdwebmovies.pics")

    private fun up(url: String): Boolean = runCatching {
        okhttp3.OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(25)).build()
            .newCall(okhttp3.Request.Builder().url(url).header("User-Agent", com.lagradost.cloudstream3.USER_AGENT).build())
            .execute().use { it.code in 200..499 }
    }.getOrDefault(false)

    private fun videoSource(host: String): MainAPI {
        var api: MainAPI? = null
        rule.waitUntil(30_000) { api = ExtensionManager.providers().firstOrNull { it.sourcePlugin.orEmpty().startsWith("yumeiro-bridge:website:") && it.mainUrl.contains(host) }; api != null }
        return api!!
    }

    private fun hostOf(base: String) = dev.asfakul.yumeiro.sources.websites.SiteText.host(base) ?: base

    private fun site(address: String) {
        val x = address.removePrefix("ww3.").substringBefore('.')
        assumeTrue("$address unreachable from this runner", up("https://$address/"))
        WebsiteSources.sites.value.firstOrNull { it.base.contains(address) }?.let { runCatching { WebsiteSources.remove(ctx, it.base) } }
        var t = SystemClock.elapsedRealtime()
        val r = runBlocking { WebsiteSources.add(ctx, address) }
        val addMs = SystemClock.elapsedRealtime() - t
        val p = r.getOrNull()
        if (p == null) {
            log("R62SPEED $x add=${addMs}ms verdict=NOT_ADDED reason=${r.exceptionOrNull()?.message}")
            assertTrue("$address wasn't added: ${r.exceptionOrNull()?.message}", false)
        }
        added += p!!.base
        assumeTrue("$address is ${p.media}, not video", p.media == SiteProbe.Media.VIDEO)
        val api = videoSource(hostOf(p.base))
        t = SystemClock.elapsedRealtime()
        val items = runBlocking { OnlineRepository.home(api, force = true) }.flatMap { it.items }.distinctBy { it.url }
        val homeMs = SystemClock.elapsedRealtime() - t
        assertTrue("$address listed no titles", items.isNotEmpty())
        val tried = ArrayList<String>()
        var verdict = "NO_PLAY"
        for (item in items.take(3)) {
            t = SystemClock.elapsedRealtime()
            val detail = runCatching { runBlocking { OnlineRepository.load(api, item.url, force = true) } }.getOrNull()
            val loadMs = SystemClock.elapsedRealtime() - t
            if (detail == null) { tried += "${item.name}: load failed"; continue }
            val data = detail.playData ?: detail.episodes.values.flatten().firstOrNull()?.data
            if (data == null) { tried += "${item.name}: nothing to play"; continue }
            // The source's own links, timed.
            t = SystemClock.elapsedRealtime()
            var firstLink = -1L
            var count = 0
            var doneErr: String? = null
            runBlocking {
                withTimeoutOrNull(150_000) {
                    OnlineRepository.links(api, data).collect { ev ->
                        when (ev) {
                            is LinkEvent.Link -> { count++; if (firstLink < 0) firstLink = SystemClock.elapsedRealtime() - t }
                            is LinkEvent.Done -> doneErr = ev.error
                            else -> Unit
                        }
                    }
                }
            }
            val allMs = SystemClock.elapsedRealtime() - t
            // Play in the session up to the first picture.
            PlaybackDiagnostics.reset("")
            t = SystemClock.elapsedRealtime()
            rule.runOnUiThread { OnlineSession.play(ctx, detail) }
            val played = waitFirstFrame()
            val frameMs = SystemClock.elapsedRealtime() - t
            val st = OnlineSession.state.value
            rule.runOnUiThread { runCatching { OnlineSession.end() } }
            val human = dev.asfakul.yumeiro.online.web.HeadlessCapture.askedForHumanCheck(hostOf(p.base))
            verdict = when { played -> "PASS"; human -> "MANUAL_TURNSTILE"; else -> "NO_PLAY" }
            val line = "R62SPEED $x title='${item.name.take(40)}' add=${addMs}ms home=${homeMs}ms load=${loadMs}ms firstLink=${firstLink}ms " +
                "allLinks=${allMs}ms links=$count firstFrame=${if (played) "${frameMs}ms" else "none"} verdict=$verdict " +
                "msg=${(st?.message ?: doneErr)?.take(120)} err=${PlaybackDiagnostics.state.value.error?.take(120)}"
            log(line)
            tried += line
            if (played) break
        }
        if (verdict == "MANUAL_TURNSTILE") assumeTrue("$address asks for a per-play human check (MANUAL)", false)
        assertTrue("$address: no title reached its first frame:\n" + tried.joinToString("\n"), verdict == "PASS")
    }

    private fun waitFirstFrame(): Boolean {
        val deadline = SystemClock.elapsedRealtime() + 120_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (PlaybackDiagnostics.state.value.firstFrame) return true
            if (OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED) return false
            rule.waitForIdle()
            SystemClock.sleep(100)
        }
        return PlaybackDiagnostics.state.value.firstFrame
    }
}
