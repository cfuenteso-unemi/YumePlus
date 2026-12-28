/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import android.webkit.CookieManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.lagradost.cloudstream3.ErrorLoadingException
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineRuntime
import dev.asfakul.yumeiro.online.web.BrowserCheck
import dev.asfakul.yumeiro.online.web.SiteLogins
import dev.asfakul.yumeiro.online.web.VerificationCenter
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r73 item 50 (StreamLah #34, "Open the site in the app"): any source can open its site in Yumeiro's browser so the
 * user can pass whatever the site asks (Cloudflare, a members gate…); the source then loads with that visit.
 *
 *  - [a_errorPageOffersOpenSiteForAnyFailure]: a local site answers 401 with its own "Continue to site" page (no
 *    Cloudflare marks, so Yumeiro diagnoses "answered with error 401", not a browser check). Its "didn't load"
 *    notice must offer "Open site in the app"; the page's button is tapped on screen, Done, and the source loads.
 *    Before: the notice had only Retry (Open site was offered only for a diagnosed browser check).
 *  - [b_extensionMenuOpensTheSite]: a real CloudStream extension's ⋮ menu (Settings › Extensions) has
 *    "Open site in the app", and it opens Yumeiro's browser on that extension's site. Before: no such entry.
 *
 * Log tag R73OS: R73OS_CASE / R73OS_RESULT.
 */
@RunWith(AndroidJUnit4::class)
class R73OpenSiteDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private lateinit var host: String
    private fun log(s: String) = Log.i(TAG, s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { runCatching(cond).getOrDefault(false) }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r73os_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }

    private class GateSite(base: String, override var name: String) : MainAPI() {
        override var mainUrl = base
        override val hasMainPage = true
        override val supportedTypes = setOf(TvType.Movie)
        override val mainPage = mainPageOf("$base/latest" to "Latest")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
            val r = app.get(request.data)
            if (r.code != 200) throw ErrorLoadingException("HTTP ${r.code}")
            val items = TITLE.findAll(r.text).map { m -> newMovieSearchResponse(m.groupValues[2], mainUrl + m.groupValues[1], TvType.Movie) }.toList()
            return newHomePageResponse(request.name, items)
        }
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("Yu Gate Film", url, TvType.Movie, url)
    }

    @Before fun setUp() {
        FirstRun.grant()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val passed = request.headers["Cookie"].orEmpty().contains("$COOKIE=1")
                return if (!passed) MockResponse.Builder().code(401).addHeader("Content-Type", "text/html; charset=UTF-8").body(GATE_PAGE).build()
                else MockResponse.Builder().code(200).addHeader("Content-Type", "text/html; charset=UTF-8").body(CONTENT_PAGE).build()
            }
        }
        server.start()
        host = server.hostName
        base = "http://$host:${server.port}"
        OnlineRuntime.init(ctx); BrowserCheck.init(ctx); VerificationCenter.init(ctx)
        VerificationCenter.forget(host); BrowserCheck.forget(host); SiteLogins.remove(ctx, host)
        clearCookies(); OnlineRepository.clearCaches()
    }

    @After fun tearDown() {
        runCatching { BrowserCheck.cancel() }
        SourceHub.remove(BRIDGE)
        runCatching { VerificationCenter.forget(host); SiteLogins.remove(ctx, host) }
        clearCookies()
        runCatching { server.close() }
    }

    private fun clearCookies() {
        val done = java.util.concurrent.CountDownLatch(1)
        inst.runOnMainSync { CookieManager.getInstance().removeAllCookies { done.countDown() } }
        done.await(5, java.util.concurrent.TimeUnit.SECONDS)
    }

    private fun summary() = dev.asfakul.yumeiro.ui.screens.online.yumixDebugSummary()
    private fun state(name: String): String = Regex(Regex.escape(name) + "=([A-Za-z]+(\\([^)]*\\))?)").find(summary())?.groupValues?.get(1) ?: "absent"

    @Test fun a_errorPageOffersOpenSiteForAnyFailure() {
        val api = GateSite(base, "YuR73 Gate")
        dev.asfakul.yumeiro.online.YumixDefaults.resetForTest()
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        wait("precondition: ${api.name} fails on its gate page", 120_000) { state(api.name).startsWith("Failed") }
        FirstRun.tapVisible(rule, "online_filter")
        val rowTag = "online_filter_${api.name}"
        var row = runCatching { rule.waitUntil(5_000) { has(rowTag) }; true }.getOrDefault(false)
        if (!row && has("online_filter-search-open")) {
            rule.onAllNodesWithTag("online_filter-search-open", true)[0].performClick(); rule.waitForIdle()
            rule.onAllNodesWithTag("online_filter_search", true)[0].performTextInput(api.name); rule.waitForIdle()
            row = runCatching { rule.waitUntil(10_000) { has(rowTag) }; true }.getOrDefault(false)
        }
        assertTrue("the filter sheet does not list ${api.name} · ${FirstRun.onScreen(rule)}", row)
        rule.onAllNodesWithTag(rowTag, true)[0].performClick(); rule.waitForIdle()
        wait("the source's page shows its \"didn't load\" notice", 60_000) { has("online_provider_error") }
        val diagnosed = rule.onAllNodesWithText("401", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        log("R73OS_CASE a notice shown diagnosed401=$diagnosed fix=${has("online_provider_fix")}")
        FirstRun.shot("r73os_a_notice")
        wait("the notice offers Open site in the app", 10_000) {
            has("online_provider_fix") && rule.onAllNodesWithText("Open site in the app", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithTag("online_provider_fix", true)[0].performClick()
        wait("Yumeiro's browser opens on the site", 30_000) { has("browser_check_done") && BrowserCheck.pending.value?.host == host }
        val device = UiDevice.getInstance(inst)
        val end = SystemClock.uptimeMillis() + 30_000
        var taps = 0
        while (SystemClock.uptimeMillis() < end && CookieManager.getInstance().getCookie("$base/")?.contains("$COOKIE=1") != true) {
            val b = device.findObject(By.text(BUTTON)) ?: device.findObject(By.desc(BUTTON))
            if (b != null && taps < 3) { b.click(); taps++; log("R73OS_CASE a tapped the site's button") }
            SystemClock.sleep(700)
        }
        assertTrue("the site's own button never let the user in (taps=$taps)", CookieManager.getInstance().getCookie("$base/")?.contains("$COOKIE=1") == true)
        FirstRun.shot("r73os_a_passed")
        rule.onAllNodesWithTag("browser_check_done", true)[0].performClick(); rule.waitForIdle()
        wait("${api.name} loads after the visit (was ${state(api.name)})", 60_000) { state(api.name).startsWith("Ready") && !state(api.name).contains(" 0 items") }
        log("R73OS_CASE a after visit: ${state(api.name)}")
        log("R73OS_RESULT a PASS")
    }

    @Test fun b_extensionMenuOpensTheSite() {
        FirstRun.toTabs(rule)
        val ext = runBlocking {
            withTimeout(240_000) {
                ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
                ExtensionManager.state.value.installed.firstOrNull { it.internalName == WANT && it.sourceUrl.contains("eclipsia") } ?: run {
                    val remote = ExtensionSources.all(ctx, force = true).items.first { it.internalName == WANT && it.url.contains("eclipsia") }
                    ExtensionManager.install(ctx, remote, ExtensionReview.Mode.AUTO)
                    ExtensionManager.state.value.installed.first { it.internalName == WANT && it.sourceUrl.contains("eclipsia") }
                }
            }
        }
        if (!ext.enabled) runBlocking { ExtensionManager.setEnabled(ctx, ext.key, true) }
        fun names() = ExtensionManager.state.value.info(ext.key).providers
        wait("${ext.name} loads its sources", 120_000) { names().isNotEmpty() && ExtensionManager.providers().any { it.name in names() } }
        val api = ExtensionManager.providers().first { it.name in names() }
        val site = api.mainUrl.trimEnd('/') + "/"
        log("R73OS_CASE b ${ext.name} api=${api.name} site=$site")
        FirstRun.openSettingsCategory(rule, "extensions")
        wait("Extensions page", 20_000) { has("extensions_screen") }
        FirstRun.scrollTo(rule, "extension_more_${ext.internalName}")
        rule.onAllNodesWithTag("extension_more_${ext.internalName}", true)[0].performClick(); rule.waitForIdle()
        val item = "extension_open_site_${api.name}"
        wait("the ⋮ menu lists Open site in the app", 10_000) { has(item) }
        FirstRun.shot("r73os_b_menu")
        rule.onAllNodesWithTag(item, true)[0].performClick(); rule.waitForIdle()
        val want = java.net.URI(site).host
        wait("Yumeiro's browser opens on ${api.name}'s site", 30_000) { has("browser_check_done") && BrowserCheck.pending.value?.host == want }
        log("R73OS_CASE b opened ${BrowserCheck.pending.value?.url}")
        FirstRun.shot("r73os_b_browser")
        rule.runOnUiThread { BrowserCheck.cancel() }
        log("R73OS_RESULT b PASS")
    }

    private companion object {
        const val TAG = "R73OS"
        const val BRIDGE = "yu-r73-opensite"
        const val COOKIE = "yu_r73_gate"
        const val BUTTON = "Continue to site"
        const val WANT = "NetMirror"
        val TITLE = Regex("""class="yu-title" href="([^"]+)">([^<]+)<""")
        val GATE_PAGE = """<!DOCTYPE html><html><head><title>Members gate</title><meta name="viewport" content="width=device-width"></head>
            |<body><h1>Please confirm to continue</h1>
            |<button id="yu-go" style="font-size:28px;padding:24px" onclick="document.cookie='$COOKIE=1; path=/; max-age=3600';location.reload()">$BUTTON</button>
            |</body></html>""".trimMargin()
        val CONTENT_PAGE = """<!DOCTYPE html><html><head><title>Yu Gate</title></head><body>
            |<a class="yu-title" href="/film/1">Yu Gate Film</a><a class="yu-title" href="/film/2">Yu Gate Two</a>
            |</body></html>""".trimMargin()
    }
}
