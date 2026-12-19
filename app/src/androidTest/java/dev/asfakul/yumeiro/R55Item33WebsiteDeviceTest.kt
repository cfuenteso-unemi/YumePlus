/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.sources.websites.WebsiteSources
import kotlinx.coroutines.runBlocking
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
 * r55 item 33 (owner): "Add Website" works for more than one kind of site, on real sites (Dec 2026):
 *  a) a movie site (emwbd.site) plays in Yumeiro's player, and the first title doesn't sit in RESOLVING (r54 B1);
 *  b) a drama site (kissasian.cam) opens a series as its episodes and an episode plays;
 *  c) a manga site (mangapill.com) becomes a manga source: titles, chapters, pages and the page pictures;
 *  d) a novel site (novelfull.com) becomes a novel source: titles, chapters and a chapter's text;
 *  e) a site pinned to Yumeiro Space shows as a tile there and opens the site's titles.
 *
 * Fail-before: on 19b4c9b0 (r54 slice) c), d) and e) fail (a manga or novel site is added as a movie site or
 * refused, nothing is published to the readers, there is no pin). Only names from that commit are used directly
 * (new ones by name), so the same file runs before and after. A site the machine can't reach skips its test.
 * Log tag MTDeviceTest, lines "item33r55 …"; results R55I33_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R55Item33WebsiteDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("MTDeviceTest", "item33r55 $s")
    private val added = ArrayList<String>()

    @Before fun grant() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        runCatching { ui.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        PlaybackDiagnostics.reset("")
        rule.waitForIdle()
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        ExtensionManager.start(ctx)
    }

    @After fun cleanUp() {
        rule.runOnUiThread { runCatching { OnlineSession.end() } }
        added.forEach { base -> runCatching { WebsiteSources.remove(ctx, base) } }
    }

    private fun up(url: String): Boolean = runCatching {
        okhttp3.OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(25)).build()
            .newCall(okhttp3.Request.Builder().url(url).header("User-Agent", com.lagradost.cloudstream3.USER_AGENT).build())
            .execute().use { it.code in 200..399 }
    }.getOrDefault(false)

    private fun add(address: String): dev.asfakul.yumeiro.sources.websites.SiteProbe.Profile {
        assumeTrue("$address is unreachable from this machine", up("https://$address/"))
        val r = runBlocking { WebsiteSources.add(ctx, address) }
        log("add $address: ${r.getOrNull()?.let { "${it.name} ${it.base} groups=${it.groups.size} search=${it.search}" }} ${r.exceptionOrNull()?.message}")
        val p = r.getOrNull()
        assertTrue("$address wasn't added: ${r.exceptionOrNull()?.message}", p != null)
        added += p!!.base
        return p
    }

    private fun media(p: Any): String = runCatching { p.javaClass.getMethod("getMedia").invoke(p).toString() }.getOrDefault("(none)")

    private fun videoSource(host: String): MainAPI {
        var api: MainAPI? = null
        rule.waitUntil(30_000) { api = ExtensionManager.providers().firstOrNull { it.sourcePlugin.orEmpty().startsWith("yumeiro-bridge:website:") && it.mainUrl.contains(host) }; api != null }
        return api!!
    }

    @Test fun a_movieSitePlays() {
        val p = add("emwbd.site")
        val site = videoSource("emwbd.site")
        val items = runBlocking { OnlineRepository.home(site, force = true) }.flatMap { it.items }
        assertTrue("no titles on emwbd.site's rows", items.size >= 4)
        val tried = ArrayList<String>()
        var played = false
        for (item in items.distinctBy { it.url }.take(4)) {
            val detail = runCatching { runBlocking { OnlineRepository.load(site, item.url, force = true) } }
                .onFailure { tried += "${item.name}: load ${it.message?.take(80)}" }.getOrNull() ?: continue
            PlaybackDiagnostics.reset("")
            val at = SystemClock.elapsedRealtime()
            rule.runOnUiThread { OnlineSession.play(ctx, detail) }
            played = waitFirstFrame()
            val st = OnlineSession.state.value
            tried += "${item.name}: firstFrame=$played in ${SystemClock.elapsedRealtime() - at}ms phase=${st?.phase} links=${st?.links?.size} msg=${st?.message?.take(80)}"
            log("a try: ${tried.last()}")
            rule.runOnUiThread { runCatching { OnlineSession.end() } }
            if (played) break
        }
        assertTrue("no emwbd.site title reached its first frame (media=${media(p)}):\n" + tried.joinToString("\n"), played)
        log("R55I33_RESULT_A PASS")
    }

    @Test fun b_dramaSiteSeriesEpisodesPlay() {
        add("kissasian.cam")
        val site = videoSource("kissasian.cam")
        val items = runBlocking { OnlineRepository.home(site, force = true) }.flatMap { it.items }.distinctBy { it.url }
        log("b rows: ${items.size} ${items.take(4).map { it.name }}")
        val tried = ArrayList<String>()
        var series = false
        var played = false
        // r57: movies (one part, no episodes) are passed over, so up to 16 titles are opened and up to 5 series tried.
        var tries = 0
        for (item in items.take(16)) {
            if (tries >= 5) break
            val detail = runCatching { runBlocking { OnlineRepository.load(site, item.url, force = true) } }
                .onFailure { tried += "${item.name}: load ${it.message?.take(80)}" }.getOrNull() ?: continue
            val eps = detail.episodes.values.flatten()
            tried += "${item.name}: episodes=${eps.size} first=${eps.firstOrNull()?.name?.take(40)}"
            log("b load: ${tried.last()}")
            if (eps.size < 2) continue
            series = true
            tries++
            PlaybackDiagnostics.reset("")
            val at = SystemClock.elapsedRealtime()
            rule.runOnUiThread { OnlineSession.play(ctx, detail, episodeIndex = 0) }
            played = waitFirstFrame()
            val st = OnlineSession.state.value
            tried += "${item.name} ep 1: firstFrame=$played in ${SystemClock.elapsedRealtime() - at}ms phase=${st?.phase} links=${st?.links?.size} msg=${st?.message?.take(80)}"
            log("b try: ${tried.last()}")
            rule.runOnUiThread { runCatching { OnlineSession.end() } }
            if (played) break
        }
        assertTrue("no kissasian.cam title opened as a series:\n" + tried.joinToString("\n"), series)
        assertTrue("no kissasian.cam episode reached its first frame:\n" + tried.joinToString("\n"), played)
        log("R55I33_RESULT_B PASS")
    }

    @Test fun c_mangaSiteReads() {
        val p = add("mangapill.com")
        log("c media=${media(p)}")
        var src: dev.asfakul.yumeiro.sources.manga.MangaProvider? = null
        val got = runCatching { rule.waitUntil(20_000) { src = SourceHub.mangaProviders().firstOrNull { it.baseUrl.orEmpty().contains("mangapill.com") }; src != null }; true }.getOrDefault(false)
        assertTrue("mangapill.com isn't a manga source (media=${media(p)}): ${SourceHub.mangaProviders().map { it.name }}", got)
        val m = src!!
        val list = runBlocking { m.popular(1) }
        log("c titles: ${list.items.size} ${list.items.take(3).map { it.title }} next=${list.hasNext}")
        assertTrue("no manga titles", list.items.size >= 4)
        val title = list.items.first()
        val chapters = runBlocking { m.chapters(title.url) }
        log("c chapters of ${title.title}: ${chapters.size} first=${chapters.firstOrNull()?.name}")
        assertTrue("no chapters for ${title.title}", chapters.isNotEmpty())
        val pages = runBlocking { m.pages(chapters.first().url) }
        log("c pages: ${pages.size} ${pages.firstOrNull()?.imageUrl}")
        assertTrue("no pages in ${chapters.first().name}", pages.size >= 2)
        val img = runBlocking { m.image(pages.first()) }
        val b = img.bytes
        val picture = b.size > 1000 && ((b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) || (b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()) ||
            (b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte()) || (b[4] == 'f'.code.toByte() && b[5] == 't'.code.toByte()))
        log("c image: ${b.size} bytes mime=${img.mime}")
        assertTrue("page 1 isn't a picture (${b.size} bytes, ${img.mime})", picture)
        log("R55I33_RESULT_C PASS")
    }

    @Test fun d_novelSiteReads() {
        val p = add("novelfull.com")
        log("d media=${media(p)}")
        var plugin: dev.asfakul.yumeiro.sources.novel.NovelPlugin? = null
        val got = runCatching {
            rule.waitUntil(20_000) { plugin = NovelSources.state.value.installed.firstOrNull { it.id.startsWith("website:") && it.id.contains("novelfull") }; plugin != null }; true
        }.getOrDefault(false)
        assertTrue("novelfull.com isn't a novel source: ${NovelSources.state.value.installed.map { it.id }}", got)
        val be = NovelSources.backend(ctx, plugin!!)
        assertTrue("no reader for ${plugin!!.id}", be != null)
        val list = runBlocking { be!!.popular(1, false) }
        log("d titles: ${list.size} ${list.take(3).map { it.name }}")
        assertTrue("no novel titles", list.size >= 4)
        val d = runBlocking { be!!.details(list.first().path) }
        log("d ${d.name}: chapters=${d.chapters.size} pages=${d.totalPages} summary=${d.summary?.take(60)}")
        assertTrue("no chapters in ${d.name}", d.chapters.size >= 10)
        val text = runBlocking { be!!.chapterHtml(d.chapters.first().path) }
        log("d chapter text: ${text.length} chars: ${text.take(80)}")
        assertTrue("chapter text too short (${text.length})", text.length >= 500)
        log("R55I33_RESULT_D PASS")
    }

    @Test fun e_pinnedSiteInSpace() {
        val p = add("emwbd.site")
        videoSource("emwbd.site")
        // WebsiteSources.setPinned, by name, so this file builds on the commit before the pin.
        val pin = runCatching {
            WebsiteSources::class.java.getMethod("setPinned", android.content.Context::class.java, String::class.java, Boolean::class.javaPrimitiveType)
        }.getOrNull()
        assertTrue("there is no way to pin a website to Yumeiro Space", pin != null)
        pin!!.invoke(WebsiteSources, ctx, p.base, true)
        FirstRun.toTabs(rule); rule.waitForIdle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); rule.waitForIdle()
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("yumix_logo", true).fetchSemanticsNodes().isNotEmpty() }
        FirstRun.clickTag(rule, "yumix_logo")
        val tile = "space_site_www.emwbd.site".takeIf { p.base.contains("www.") } ?: "space_site_emwbd.site"
        val shown = runCatching { rule.waitUntil(15_000) { rule.onAllNodesWithTag(tile, true).fetchSemanticsNodes().isNotEmpty() }; true }.getOrDefault(false)
        FirstRun.shot("r55_i33_space_pinned")
        assertTrue("pinned site tile $tile isn't in Yumeiro Space · ${FirstRun.onScreen(rule)}", shown)
        rule.onNodeWithTag(tile, true).performScrollTo().performClick()
        val opened = runCatching { rule.waitUntil(20_000) { rule.onAllNodesWithTag("online_row_screen", true).fetchSemanticsNodes().isNotEmpty() }; true }.getOrDefault(false)
        runCatching { rule.waitUntil(30_000) { rule.onAllNodesWithTag("online_row_grid", true).fetchSemanticsNodes().isNotEmpty() } }
        SystemClock.sleep(1500); rule.waitForIdle()
        FirstRun.shot("r55_i33_space_site_opened")
        assertTrue("the Space tile didn't open the site's titles · ${FirstRun.onScreen(rule)}", opened)
        log("R55I33_RESULT_E PASS")
    }

    private fun waitFirstFrame(): Boolean {
        val stamp = java.util.concurrent.atomic.AtomicBoolean(false)
        val watcher = Thread {
            while (!Thread.currentThread().isInterrupted) {
                if (PlaybackDiagnostics.state.value.firstFrame) { stamp.set(true); break }
                try { Thread.sleep(5) } catch (_: InterruptedException) { break }
            }
        }.apply { isDaemon = true; start() }
        val deadline = SystemClock.elapsedRealtime() + 120_000
        while (SystemClock.elapsedRealtime() < deadline && !stamp.get()) {
            if (OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED) break
            rule.waitForIdle()
            SystemClock.sleep(100)
        }
        watcher.interrupt()
        return stamp.get()
    }
}
