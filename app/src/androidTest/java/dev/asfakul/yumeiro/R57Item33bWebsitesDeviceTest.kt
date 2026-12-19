/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.PinnedExtensions
import dev.asfakul.yumeiro.online.YumixDefaults
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.websites.SiteProbe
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
 * r57 item 33b (owner): "added websites behave exactly like extensions". Live sites (Dec 2026): emwbd.site,
 * hamyra.xyz, mlfbd.best, movibd.top.
 *  a) the four sites are added; the Extensions page shows them in their own "Websites" section; Yumix
 *     "Show videos from" has a "Websites" group listing each site; picking one site turns the feed into that site's
 *     titles, and the pick is saved (a fresh start reads the same pick);
 *  b) removing a pinned / picked site leaves no pin or pick behind; its history entry stays, Continue watching drops
 *     it, and opening the title shows the calm "Source not available" page (no crash);
 *  c..f) each site: titles listed, search answers, a title opens, and a title plays to its first frame (or the run
 *     names why not: DRM / sign-in only / site down, with the session message in the log). emwbd and movibd sit
 *     behind a browser check: the second home load reuses the first one's cookie (no new check, no popup).
 *
 * Fail-before: on the r57 base a) fails (no "Websites" section on the Extensions page, the Yumix group is
 * "Website") and b) fails (the removed site stays pinned and picked). A site this machine can't reach skips.
 * Log tag MTDeviceTest, lines "item33b …"; results R57I33B_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R57Item33bWebsitesDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("MTDeviceTest", "item33b $s")
    private val sites = listOf("emwbd.site", "hamyra.xyz", "mlfbd.best", "movibd.top")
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
        runCatching { YumixDefaults.setPicked(ctx, null) }
    }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasLabel(s: String) = rule.onAllNodes(hasText(s, substring = true), true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r57_i33b_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun tap(tag: String) { wait("tag $tag") { has(tag) }; FirstRun.tapVisible(rule, tag); settle(500) }

    private fun up(url: String): Boolean = runCatching {
        okhttp3.OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(25)).build()
            .newCall(okhttp3.Request.Builder().url(url).header("User-Agent", com.lagradost.cloudstream3.USER_AGENT).build())
            .execute().use { it.code in 200..499 }
    }.getOrDefault(false)

    private fun add(address: String): SiteProbe.Profile? {
        if (!up("https://$address/")) { log("skip $address: unreachable from this machine"); return null }
        WebsiteSources.sites.value.firstOrNull { it.base.contains(address) }?.let { return it }
        val at = SystemClock.elapsedRealtime()
        val r = runBlocking { WebsiteSources.add(ctx, address) }
        log("add $address in ${SystemClock.elapsedRealtime() - at}ms: ${r.getOrNull()?.let { "${it.shown} ${it.base} media=${it.media} groups=${it.groups.size} search=${it.search} rendered=${it.rendered}" }} ${r.exceptionOrNull()?.message}")
        val p = r.getOrNull()
        assertTrue("$address wasn't added: ${r.exceptionOrNull()?.message}", p != null)
        added += p!!.base
        return p
    }

    private fun videoSource(host: String): MainAPI {
        var api: MainAPI? = null
        rule.waitUntil(30_000) { api = ExtensionManager.providers().firstOrNull { it.sourcePlugin.orEmpty().startsWith("yumeiro-bridge:website:") && it.mainUrl.contains(host) }; api != null }
        return api!!
    }

    private fun openExtensions() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_home") }
        settle()
        rule.onNodeWithTag("settings_home", true).performScrollToNode(hasTestTag("settings_cat_extensions"))
        settle(400)
        tap("settings_cat_extensions")
        wait("Extensions page") { has("extensions_screen") && has("ext_shelf_tabs") }
        settle()
    }

    private fun openShowVideosFrom() {
        // Sub-pages (the Extensions page of step 1) hide the tab bar: go Back to the tabs first (run 50218865901).
        repeat(6) { if (FirstRun.hasNav(rule, "nav_tab_yumix")) return@repeat; FirstRun.shell("input keyevent 4"); settle() }
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        wait("Yumix with its filter", 180_000) { has("online_filter") || has("online_filter_active") }
        if (has("online_filter_active")) tap("online_filter_active") else tap("online_filter")
        wait("the Show videos from sheet") { has("online_filter_sheet") }
        settle()
    }

    @Test fun a_websitesSectionAndYumixGroup() {
        val profiles = sites.mapNotNull { add(it) }
        assumeTrue("none of the four sites is reachable", profiles.isNotEmpty())
        val video = profiles.filter { it.media == SiteProbe.Media.VIDEO }
        // 1) Extensions page: own "Websites" section with every added site.
        openExtensions()
        wait("Websites section on the Extensions page") { has("extensions_websites") }
        profiles.filter { it.media == SiteProbe.Media.VIDEO }.forEach { p ->
            rule.onNodeWithTag("extensions_list", true).performScrollToNode(hasText(p.shown, substring = true))
            wait("${p.shown} row in Websites") { rule.onAllNodes(hasText(p.shown, substring = true) and hasAnyAncestor(hasTestTag("ext_row")), true).fetchSemanticsNodes().isNotEmpty() }
        }
        FirstRun.shot("r57_i33b_a_extensions_websites")
        log("a extensions section: ${profiles.map { it.shown }}")
        // 2) Yumix "Show videos from": a "Websites" group, one row per video site.
        assumeTrue("no video site among the four (all manga/novel?)", video.isNotEmpty())
        val names = video.mapNotNull { WebsiteSources.apiName(it.base) }
        // Modern layout (provider headings); Classic shows the same groups as chips.
        dev.asfakul.yumeiro.online.OnlineSettings.setShowVideosClassic(ctx, false)
        openShowVideosFrom()
        val head = "online_filter_provider_Websites"
        rule.onNodeWithTag("online_filter_list", true).performScrollToNode(hasTestTag(head))
        wait("Websites group in Show videos from") { has(head) }
        tap(head)
        names.forEach { n ->
            rule.onNodeWithTag("online_filter_list", true).performScrollToNode(hasTestTag("online_filter_$n"))
            wait("$n in the Websites group") { has("online_filter_$n") }
        }
        FirstRun.shot("r57_i33b_a_show_videos_from")
        log("a yumix group: $names")
        // 3) Picking one site turns the feed into that site's titles; the pick is saved for the next start.
        val pick = names.first()
        val api = videoSource(hostOf(video.first().base))
        val titles = runCatching { runBlocking { OnlineRepository.home(api) } }.getOrDefault(emptyList()).flatMap { it.items }.map { it.name }.filter { it.length >= 3 }
        tap("online_filter_$pick")
        // r59: a single-site pick opens that site's own page (HuePage, "hue_page"); the old "online_filter_active" strip is gone (GROUP G1/G2).
        wait("feed shows $pick", 30_000) { (has("hue_page") || has("online_filter_active")) && hasLabel(pick) }
        if (titles.isNotEmpty()) wait("a $pick title in the feed", 120_000) { titles.take(20).any { hasLabel(it.take(18)) } }
        FirstRun.shot("r57_i33b_a_feed_one_site")
        assertTrue("pick not saved: ${YumixDefaults.picked.value}", YumixDefaults.picked.value == pick)
        YumixDefaults.resetForTest(); YumixDefaults.init(ctx)
        assertTrue("pick lost after a fresh start: ${YumixDefaults.picked.value}", YumixDefaults.picked.value == pick)
        log("R57I33B_RESULT_A PASS sites=${profiles.size} video=${names.size} pick=$pick titles=${titles.size}")
    }

    @Test fun b_removedSiteLeavesNoPinPickAndOpensCalmly() {
        val p = add("emwbd.site") ?: add("mlfbd.best")
        assumeTrue("no test site reachable", p != null)
        val api = videoSource(hostOf(p!!.base))
        val name = api.name
        PinnedExtensions.init(ctx)
        if (!PinnedExtensions.isPinned(name)) PinnedExtensions.toggle(ctx, name)
        YumixDefaults.setPicked(ctx, name)
        val item = runBlocking { OnlineRepository.home(api, force = true) }.flatMap { it.items }.firstOrNull()
        assumeTrue("${p.base} gave no titles (site side)", item != null)
        val detail = runBlocking { OnlineRepository.load(api, item!!.url, force = true) }
        dev.asfakul.yumeiro.online.OnlineHistory.record(ctx, detail, "", detail.episodes.values.flatten().firstOrNull(), 60_000, 1_200_000)
        WebsiteSources.remove(ctx, p.base)
        added -= p.base
        wait("site gone from providers") { ExtensionManager.providers().none { it.name == name } }
        assertTrue("$name is still pinned", !PinnedExtensions.isPinned(name))
        assertTrue("$name is still the Yumix pick", YumixDefaults.picked.value != name)
        val kept = dev.asfakul.yumeiro.online.OnlineHistory.entries.value.any { it.api == name && it.url == detail.url }
        log("b history kept=$kept")
        rule.runOnUiThread {
            rule.activity.setContent {
                dev.asfakul.yumeiro.ui.theme.MTPlayerTheme {
                    dev.asfakul.yumeiro.ui.screens.online.OnlineDetailScreen(name, detail.url, onBack = {}, onOpenTitle = {}, onOpenExtensions = {})
                }
            }
        }
        wait("calm Source not available page", 30_000) { has("online_detail_missing") }
        FirstRun.shot("r57_i33b_b_removed_site_title")
        log("R57I33B_RESULT_B PASS")
    }

    @Test fun c_emwbd() = siteWorks("emwbd.site", check = true)
    @Test fun d_hamyra() = siteWorks("hamyra.xyz")
    @Test fun e_mlfbd() = siteWorks("mlfbd.best")
    @Test fun f_movibd() = siteWorks("movibd.top", check = true)

    private fun cookieOf(base: String) = runCatching { android.webkit.CookieManager.getInstance().getCookie(base) }.getOrNull().orEmpty()

    private fun siteWorks(address: String, check: Boolean = false) {
        val p = add(address)
        assumeTrue("$address unreachable", p != null)
        val x = address.substringBefore('.')
        if (p!!.media != SiteProbe.Media.VIDEO) { log("$x media=${p.media}: not a video site, listed only"); return }
        val api = videoSource(hostOf(p.base))
        var at = SystemClock.elapsedRealtime()
        val rows = runBlocking { OnlineRepository.home(api, force = true) }
        val first = SystemClock.elapsedRealtime() - at
        val items = rows.flatMap { it.items }.distinctBy { it.url }
        log("$x LIST rows=${rows.size} items=${items.size} in ${first}ms first=${items.take(3).map { it.name }}")
        assertTrue("$address listed no titles", items.isNotEmpty())
        if (check) {
            val c1 = cookieOf(p.base)
            at = SystemClock.elapsedRealtime()
            val again = runBlocking { OnlineRepository.home(api, force = true) }.flatMap { it.items }
            val second = SystemClock.elapsedRealtime() - at
            val c2 = cookieOf(p.base)
            val host = hostOf(p.base)
            val pass = dev.asfakul.yumeiro.online.web.BrowserCheck.clearanceFor(host) != null
            val center = dev.asfakul.yumeiro.online.web.VerificationCenter.site(host)?.state
            // CHALLENGE = a check was met and passed (cookie stored, reused); BLOCKED = a hard wall for this runner's IP.
            val verdict = when { pass -> "CHALLENGE-PASSED"; center == dev.asfakul.yumeiro.online.web.VerificationCenter.State.CLEAR -> "CLEAR"; center == null -> "NO-CHECK"; else -> "BLOCKED:$center" }
            log("$x CHECK $verdict first=${first}ms second=${second}ms items2=${again.size} cf_clearance=${"cf_clearance" in c1}/${"cf_clearance" in c2} popup=${has("browser_check")}")
            if (pass) assertTrue("$address: the stored pass wasn't reused on the second load (cookie changed)", "cf_clearance" in c2)
            assertTrue("$address: second load lost its titles", again.isNotEmpty())
            assertTrue("$address: a browser-check popup showed without interaction", !has("browser_check"))
        }
        val word = items.map { it.name }.flatMap { it.split(' ', '-', ':', '(', ')') }.firstOrNull { it.length >= 4 && it.all(Char::isLetter) }
        if (word != null && p.search != null) {
            val hits = runCatching { runBlocking { api.search(word) } }
            log("$x SEARCH '$word' -> ${hits.getOrNull()?.size} ${hits.exceptionOrNull()?.message}")
            assertTrue("$address search '$word' found nothing: ${hits.exceptionOrNull()?.message}", hits.getOrNull().orEmpty().isNotEmpty())
        } else log("$x SEARCH none (word=$word search=${p.search})")
        val tried = ArrayList<String>()
        var opened = false
        var played = false
        for (item in items.take(6)) {
            val detail = runCatching { runBlocking { OnlineRepository.load(api, item.url, force = true) } }
                .onFailure { tried += "${item.name}: load ${it.message?.take(80)}" }.getOrNull() ?: continue
            opened = true
            PlaybackDiagnostics.reset("")
            val t0 = SystemClock.elapsedRealtime()
            rule.runOnUiThread { OnlineSession.play(ctx, detail) }
            played = waitFirstFrame()
            val st = OnlineSession.state.value
            tried += "${item.name}: eps=${detail.episodes.values.flatten().size} firstFrame=$played in ${SystemClock.elapsedRealtime() - t0}ms phase=${st?.phase} links=${st?.links?.size} msg=${st?.message?.take(100)}"
            log("$x PLAY try: ${tried.last()}")
            rule.runOnUiThread { runCatching { OnlineSession.end() } }
            if (played || tried.size >= 3) break
        }
        assertTrue("$address: no title opened:\n" + tried.joinToString("\n"), opened)
        // r58: a site whose player sits behind Cloudflare's per-play Turnstile check (hamyra.xyz) can't be played
        // off screen from a datacenter runner; it is reported as such (MANUAL M58-33b), never counted as a pass.
        if (!played && dev.asfakul.yumeiro.online.web.HeadlessCapture.askedForHumanCheck(hostOf(p.base))) {
            log("R57I33B_RESULT_${x.uppercase()} MANUAL human check (Turnstile) on $address: " + tried.joinToString(" | "))
            assumeTrue("$address asks for a per-play human check (MANUAL M58-33b)", false)
        }
        assertTrue("$address: no title reached its first frame:\n" + tried.joinToString("\n"), played)
        log("R57I33B_RESULT_${x.uppercase()} PASS")
    }

    private fun hostOf(base: String) = dev.asfakul.yumeiro.sources.websites.SiteText.host(base) ?: base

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
