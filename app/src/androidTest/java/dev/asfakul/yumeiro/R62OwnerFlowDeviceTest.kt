/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.app.Dialog
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.PlayingNow
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.drama.YumeiroDrama
import dev.asfakul.yumeiro.sources.websites.SiteProbe
import dev.asfakul.yumeiro.sources.websites.WebsiteSources
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRequest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r62 P0 "Yumeiro closes by itself" (Galaxy A35 native crash during drama auto-next at PSS 1012 MB, a WebView
 * compositor frame pending on the main thread; Pixel 6a silent deaths). The owner's flow on a device:
 *  - a website page stays open in the app (an attached WebView under the player, like a kept website tab) and an
 *    extension's concealed (alpha 0) window holds another one, both animating;
 *  - then a real onshort.net drama plays with auto-next for [DRAMA_MINUTES] minutes / a website source plays.
 * Every 30 s: PSS (Java / native / graphics) and the WebViews that are attached AND shown in any window of the
 * process while the player covers the app. Pass: 0 shown WebViews at every sample under the player, PSS growth below
 * [MAX_GROWTH_MB], the process alive to the end. The counting walks the windows itself (no app class), so the same
 * file fails on the pre-fix commit 2f78e3b5. Log tag YuSoak; files/stress/r62-*.txt.
 */
@RunWith(AndroidJUnit4::class)
class R62OwnerFlowDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val log = StringBuilder()
    private val pages = ArrayList<WebView>()
    private var dialog: Dialog? = null
    private val added = ArrayList<String>()

    @Before fun setUp() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        runCatching { ui.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        settle()
        PlaybackDiagnostics.reset("")
        rule.waitForIdle()
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        ExtensionManager.start(ctx)
    }

    @After fun tearDown() {
        rule.runOnUiThread {
            runCatching { OnlineSession.end() }
            runCatching { dialog?.dismiss() }
            pages.forEach { w -> runCatching { (w.parent as? ViewGroup)?.removeView(w); w.destroy() } }
        }
        added.forEach { runCatching { WebsiteSources.remove(ctx, it) } }
    }

    /** Waits (at most 150 s) for a freshly booted emulator to calm down (r61 runs died of boot-time ANRs). */
    private fun settle() {
        val until = System.currentTimeMillis() + 150_000L
        var load = Double.MAX_VALUE
        while (System.currentTimeMillis() < until) {
            load = runCatching { File("/proc/loadavg").readText().substringBefore(' ').toDouble() }.getOrDefault(-1.0)
            if (load in 0.0..6.0) break
            Thread.sleep(5_000)
        }
        Log.i("YuSoak", "settled load=$load")
    }

    /** An animated page, so a WebView that is shown keeps producing compositor frames. */
    private val busyPage = "<html><body style='margin:0'><canvas id=c width=600 height=600></canvas><script>" +
        "var x=document.getElementById('c').getContext('2d'),t=0;function f(){t++;x.fillStyle='hsl('+(t%360)+',80%,50%)';" +
        "x.fillRect(0,0,600,600);requestAnimationFrame(f)}f()</script></body></html>"

    /** A kept website page under the player (in the activity's content, below the Compose tree) and a concealed window. */
    private fun openPages() {
        rule.runOnUiThread {
            val a = rule.activity
            val content = a.findViewById<FrameLayout>(android.R.id.content)
            val tab = WebView(a).apply { settings.javaScriptEnabled = true; loadDataWithBaseURL("https://example.com/", busyPage, "text/html", "utf-8", null) }
            content.addView(tab, 0, FrameLayout.LayoutParams(600, 600))
            pages += tab
            val ext = WebView(a).apply { settings.javaScriptEnabled = true; loadDataWithBaseURL("https://example.org/", busyPage, "text/html", "utf-8", null) }
            pages += ext
            dialog = Dialog(a).apply {
                setContentView(ext, ViewGroup.LayoutParams(600, 600))
                window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                window?.attributes = window?.attributes?.apply { alpha = 0f }
                show()
            }
        }
        rule.waitForIdle()
        SystemClock.sleep(3_000)
    }

    @Suppress("UNCHECKED_CAST")
    private fun roots(): List<View> = runCatching {
        if (Build.VERSION.SDK_INT >= 29) android.view.inspector.WindowInspector.getGlobalWindowViews()
        else {
            val cls = Class.forName("android.view.WindowManagerGlobal")
            val g = cls.getMethod("getInstance").invoke(null)
            ArrayList(cls.getDeclaredField("mViews").apply { isAccessible = true }.get(g) as List<View>)
        }
    }.getOrElse { listOf(rule.activity.window.decorView) }

    private fun webViews(v: View, out: MutableList<WebView>) {
        if (v is WebView) { out += v; return }
        if (v is ViewGroup) for (i in 0 until v.childCount) v.getChildAt(i)?.let { webViews(it, out) }
    }

    /** One sample: returns (pss MB, shown WebViews while covered). */
    private fun sample(label: String): Pair<Int, Int> {
        var attached = 0
        var shown = 0
        var covered = false
        rule.runOnUiThread {
            covered = PlayingNow.covered
            val all = ArrayList<WebView>()
            roots().forEach { webViews(it, all) }
            attached = all.count { it.isAttachedToWindow }
            // Shown = attached, visible up the tree, in a window that is not hidden: it draws compositor frames.
            shown = all.count { it.isAttachedToWindow && it.isShown }
        }
        val m = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val s = m.memoryStats
        fun st(k: String) = (s[k] ?: "0").toInt() / 1024
        val line = "$label pss=${m.totalPss / 1024}MB java=${st("summary.java-heap")}MB native=${st("summary.native-heap")}MB " +
            "graphics=${st("summary.graphics")}MB webViewsAttached=$attached webViewsShown=$shown covered=$covered " +
            "firstFrame=${PlaybackDiagnostics.state.value.firstFrame} uri=${PlaybackDiagnostics.state.value.uri.takeLast(40)} " +
            "threads=${Thread.getAllStackTraces().size}"
        Log.i("YuSoak", line)
        log.append(line).append('\n')
        return m.totalPss / 1024 to if (covered) shown else 0
    }

    /** Plays for [minutes], sampling every 30 s; [keepPlaying] restarts playback when an episode list ends. */
    private fun soak(name: String, minutes: Int, keepPlaying: () -> Unit = {}) {
        var start = 0
        var last = 0
        var worstShown = 0
        var coveredSamples = 0
        var episodes = 0
        var lastUri = ""
        for (i in 1..minutes * 2) {
            val until = SystemClock.elapsedRealtime() + 30_000
            while (SystemClock.elapsedRealtime() < until) { rule.waitForIdle(); SystemClock.sleep(500) }
            val (pss, shown) = sample("$name t=${i * 0.5}m")
            if (PlayingNow.covered) coveredSamples++
            val uri = PlaybackDiagnostics.state.value.uri
            if (uri != lastUri && uri.isNotEmpty()) { episodes++; lastUri = uri }
            if (i == 2) start = pss
            last = pss
            worstShown = maxOf(worstShown, shown)
            if (!PlayingNow.active.value) keepPlaying()
        }
        File(ctx.filesDir, "stress").apply { mkdirs() }.resolve("r62-$name.txt").writeText(log.toString())
        Log.i("YuSoak", "$name RESULT growth=${last - start}MB worstShownWebViews=$worstShown coveredSamples=$coveredSamples episodes=$episodes")
        assertTrue("the player never covered the app:\n$log", coveredSamples > 0)
        assertTrue("$worstShown WebView(s) were shown (drawing) while the player covered the app:\n$log", worstShown == 0)
        assertTrue("PSS grew ${last - start} MB in $minutes minutes:\n$log", last - start < MAX_GROWTH_MB)
    }

    private fun waitFirstFrame(ms: Long = 120_000): Boolean {
        val deadline = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < deadline) {
            if (PlaybackDiagnostics.state.value.firstFrame) return true
            if (OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED) return false
            rule.waitForIdle()
            SystemClock.sleep(100)
        }
        return PlaybackDiagnostics.state.value.firstFrame
    }

    /** TV 34 / quick smoke and the fail-before check: a network video under a kept page and a concealed window. */
    @Test fun smokeNoWebViewDrawsUnderThePlayer() {
        openPages()
        rule.runOnUiThread {
            IncomingMedia.open(ctx, StreamRequest(url = "https://storage.googleapis.com/exoplayer-test-media-1/mp4/frame-counter-one-hour.mp4", title = "Soak"))
        }
        assertTrue("first frame: ${PlaybackDiagnostics.state.value}", waitFirstFrame(75_000))
        soak("smoke", SMOKE_MINUTES)
    }

    private fun siteUp(url: String): Boolean = runCatching {
        okhttp3.OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(20)).build()
            .newCall(okhttp3.Request.Builder().url(url).header("User-Agent", com.lagradost.cloudstream3.USER_AGENT).build())
            .execute().use { it.code < 500 }
    }.getOrDefault(false)

    /** The A35 flow: a real onshort.net drama, auto-next for [DRAMA_MINUTES] minutes, with the pages open. */
    @Test fun dramaAutoNextUnderAKeptPage() {
        assumeTrue("onshort.net is unreachable from this machine", siteUp("https://onshort.net/"))
        assertTrue("built-in drama source is switched off", YumeiroDrama.enabled.value)
        var api: MainAPI? = null
        rule.waitUntil(60_000) { api = ExtensionManager.provider(YumeiroDrama.NAME); api != null }
        val rows = runBlocking { OnlineRepository.home(api!!, force = true) }
        val order = (0 until (rows.maxOfOrNull { it.items.size } ?: 0)).flatMap { i -> rows.mapNotNull { it.items.getOrNull(i) } }.distinctBy { it.url }
        assumeTrue("onshort.net listed no dramas (site busy?): ${rows.map { it.title }}", order.isNotEmpty())
        openPages()
        val tried = ArrayList<String>()
        var playing: Any? = null
        fun playNext(): Boolean {
            for (item in order.filter { it.url !in tried }.take(4)) {
                tried += item.url
                val detail = runCatching { runBlocking { OnlineRepository.load(api!!, item.url) } }.getOrNull() ?: continue
                PlaybackDiagnostics.reset("")
                rule.runOnUiThread { OnlineSession.play(ctx, detail) }
                if (waitFirstFrame()) { playing = detail; Log.i("YuSoak", "drama plays ${detail.name} eps=${detail.episodes.values.flatten().size}"); return true }
            }
            return false
        }
        assumeTrue("no drama reached its first frame (site busy): $tried", playNext())
        soak("drama", DRAMA_MINUTES) { Log.i("YuSoak", "drama: playback ended (after ${playing?.toString()?.take(40)}), next title"); playNext() }
    }

    /** Website-source playback (a WebView captures the stream) with the pages open. */
    @Test fun websiteSourcePlaysUnderAKeptPage() {
        val sites = listOf("mlfbd.best", "movibd.top", "emwbd.site", "hamyra.xyz")
        var played = false
        val notes = ArrayList<String>()
        openPages()
        for (address in sites) {
            if (!siteUp("https://$address/")) { notes += "$address unreachable"; continue }
            val p = WebsiteSources.sites.value.firstOrNull { it.base.contains(address) }
                ?: runBlocking { WebsiteSources.add(ctx, address) }.getOrNull()?.also { added += it.base }
            if (p == null || p.media != SiteProbe.Media.VIDEO) { notes += "$address not a video site (${p?.media})"; continue }
            var api: MainAPI? = null
            runCatching { rule.waitUntil(30_000) { api = ExtensionManager.providers().firstOrNull { it.sourcePlugin.orEmpty().startsWith("yumeiro-bridge:website:") && it.mainUrl.contains(address.substringBefore('.')) }; api != null } }
            val a = api ?: run { notes += "$address: no source"; null } ?: continue
            val items = runCatching { runBlocking { OnlineRepository.home(a, force = true) } }.getOrDefault(emptyList()).flatMap { it.items }.distinctBy { it.url }
            for (item in items.take(3)) {
                val detail = runCatching { runBlocking { OnlineRepository.load(a, item.url, force = true) } }.getOrNull() ?: continue
                PlaybackDiagnostics.reset("")
                rule.runOnUiThread { OnlineSession.play(ctx, detail) }
                played = waitFirstFrame()
                notes += "$address ${item.name}: firstFrame=$played msg=${OnlineSession.state.value?.message?.take(60)}"
                if (played) break
                rule.runOnUiThread { runCatching { OnlineSession.end() } }
            }
            if (played) break
        }
        Log.i("YuSoak", "website tries: $notes")
        assumeTrue("no website source played on this machine: $notes", played)
        soak("website", SITE_MINUTES)
    }

    private companion object {
        const val DRAMA_MINUTES = 22
        const val SITE_MINUTES = 6
        const val SMOKE_MINUTES = 3
        const val MAX_GROWTH_MB = 150
    }
}
