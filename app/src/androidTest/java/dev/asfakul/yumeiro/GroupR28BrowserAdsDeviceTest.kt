/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import android.webkit.WebView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.web.BrowserFilters
import dev.asfakul.yumeiro.online.web.SavedSites
import dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen
import dev.asfakul.yumeiro.ui.screens.sites.WebsiteTab
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * R28 item 45 (cinefreak.net: every tap opened ads or sent the page to an ad and back, new-tab links did nothing,
 * a long press did nothing), on a real WebView with a local server as two sites (localhost = the site,
 * 127.0.0.1 = the ad network):
 *  hijack      the ad network's script puts a page-wide tap listener that calls window.open and moves the page to
 *              its own site; a real tap on the page must not reach either ad address, and the page stays.
 *  new_tab     a tap on the site's own target=_blank link opens it in a new Yumeiro tab (the page stays behind).
 *  link_menu   a long press on a link opens the menu (Open in new tab / background / Copy / Share / Download), and
 *              Open in background adds a tab that stays behind.
 *  history     the Websites page has a history button instead of the "Recently visited" list; it opens the list.
 * Log tag YuR28Ads; `GR28_ADS <check> PASS|FAIL` per check and `GR28_ADS_RESULT`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28BrowserAdsDeviceTest {
    // Fixtures are served from MockWebServer on 127.0.0.1, which plugin / script requests otherwise refuse.
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private val paths = Collections.synchronizedList(mutableListOf<String>())
    private fun log(s: String) = Log.i("YuR28Ads", s)
    private fun has(tag: String) = compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = compose.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(ms: Long, what: () -> Boolean) = runCatching { compose.waitUntil(ms) { runCatching(what).getOrDefault(false) }; true }.getOrDefault(false)
    private val local get() = server.url("/").toString().trimEnd('/')
    private val other get() = local.replace("localhost", "127.0.0.1")
    private fun asked(p: String) = synchronized(paths) { paths.any { it == p } }
    private val failed = ArrayList<String>()
    private fun check(name: String, ok: Boolean, detail: String = "") {
        log("GR28_ADS $name ${if (ok) "PASS" else "FAIL"} $detail")
        if (!ok) { failed += name; FirstRun.shot("gr28ads_fail_$name") }
    }

    private fun html(title: String, head: String, body: String) = "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>$title</title>$head</head>" +
        "<body style=\"margin:0;background:#111;color:#eee;font:16px sans-serif\">$body</body></html>"
    private val big = "display:block;height:22vh;background:#244;color:#fff;font-size:22px;padding:12px;margin:8px"

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                paths += "${request.url.host}$path"
                fun page(b: String) = MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(b).build()
                return when (path) {
                    // The site: its own links, and the ad network's script in the head (like cinefreak.net).
                    "/cine" -> page(html("Yu Cine", "<script src=\"$other/ads.js\"></script>",
                        "<div id=\"plain\" style=\"$big\">Some text to tap</div>" +
                            "<a id=\"blank\" href=\"$local/newtab\" target=\"_blank\" style=\"$big\">Open the post in a new tab</a>" +
                            "<a id=\"link\" href=\"$local/linked\" style=\"$big\">A link to long press</a>"))
                    "/ads.js" -> MockResponse.Builder().addHeader("Content-Type", "application/javascript").body(
                        "document.addEventListener('click',function(e){var a=e.target&&e.target.closest&&e.target.closest('a');if(a)return;" +
                            "window.open('$other/popunder');location.href='$other/adland';},false);").build()
                    "/newtab" -> page(html("Yu New Tab", "", "<h1>New tab</h1>"))
                    "/linked" -> page(html("Yu Linked", "", "<h1>Linked</h1>"))
                    "/popunder", "/adland" -> page(html("Yu Ad", "", "<h1>AD</h1>"))
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        inst.runOnMainSync {
            WebsiteTab.closeAll(); SavedSites.init(ctx)
            SavedSites.sites.value.forEach { SavedSites.remove(ctx, it.url) }
            BrowserFilters.setFilterAds(ctx, true)
        }
    }

    @After fun tearDown() {
        inst.runOnMainSync { WebsiteTab.closeAll(); SavedSites.sites.value.forEach { SavedSites.remove(ctx, it.url) }; BrowserFilters.setFilterAds(ctx, true) }
        runCatching { server.close() }
    }

    private fun show() {
        compose.setContent { CompositionLocalProvider(LocalTvMode provides Edition.isTv) { MTPlayerTheme { WebSitesScreen(onBack = {}, only = SavedSites.Kind.WEBSITE) } } }
        compose.waitForIdle()
    }

    private fun js(web: WebView, code: String): String {
        val latch = CountDownLatch(1)
        var out = ""
        inst.runOnMainSync { web.evaluateJavascript(code) { out = it ?: ""; latch.countDown() } }
        latch.await(10, TimeUnit.SECONDS)
        return out.trim('"')
    }

    private fun web(): WebView { val w = WebsiteTab.tab.value?.keep?.webViewForTest; assertNotNull("no kept WebView", w); return w!! }
    private fun title() = runCatching { js(web(), "document.title") }.getOrDefault("")

    /** Screen point at the centre of the page element [id]. */
    private fun point(w: WebView, id: String): Pair<Int, Int> {
        val r = js(w, "(function(){var r=document.getElementById('$id').getBoundingClientRect();return (r.left+r.width/2)+','+(r.top+Math.min(r.height/2,80));})()")
        val parts = r.split(',').mapNotNull { it.toFloatOrNull() }
        assertTrue("no element '$id' on ${runCatching { js(w, "location.href") }.getOrDefault("?")} (got '$r')", parts.size == 2)
        val (cx, cy) = parts
        val loc = IntArray(2)
        var scale = 1f
        inst.runOnMainSync { w.getLocationOnScreen(loc); scale = w.resources.displayMetrics.density }
        return (loc[0] + cx * scale).toInt() to (loc[1] + cy * scale).toInt()
    }
    private fun tapElement(w: WebView, id: String) { val (x, y) = point(w, id); FirstRun.shell("input tap $x $y"); Thread.sleep(600) }
    private fun longPress(w: WebView, id: String) { val (x, y) = point(w, id); FirstRun.shell("input swipe $x $y $x $y 1200"); Thread.sleep(600) }

    @Test fun tapsNewTabsLongPressAndHistory() {
        inst.runOnMainSync { SavedSites.add(ctx, "$local/cine", "YuCine") }
        show()
        // The history button is in the header's Tools sheet (r31c item 12; the old page showed a "Recently visited" list).
        check("history_button", waitFor(10_000) { has("site_tools") })
        assertTrue("no YuCine row", waitFor(15_000) { hasText("YuCine") })
        compose.onAllNodesWithText("YuCine", substring = false, useUnmergedTree = true).onFirst().performClick()
        assertTrue("the website page did not open", waitFor(10_000) { has("browser_bar") })
        assertTrue("YuCine never loaded; requests=$paths", waitFor(20_000) { title() == "Yu Cine" })
        assertTrue("the ad network's script never loaded: $paths", waitFor(10_000) { asked("127.0.0.1/ads.js") })
        Thread.sleep(1_000)
        FirstRun.shot("gr28ads_page")

        // hijack: a plain tap on the page runs the ad network's listener.
        val w = web()
        tapElement(w, "plain")
        Thread.sleep(2_500)
        val popped = asked("127.0.0.1/popunder")
        val moved = asked("127.0.0.1/adland")
        check("hijack_held", !popped && !moved && title() == "Yu Cine", "popunder=$popped adland=$moved title=${title()} requests=$paths")
        // A failed hold leaves the ad page in front: back to the site so the other checks still run (and report).
        if (title() != "Yu Cine") { inst.runOnMainSync { w.loadUrl("$local/cine") }; waitFor(20_000) { title() == "Yu Cine" }; Thread.sleep(800) }

        // new_tab: the site's own target=_blank link opens a new Yumeiro tab; the page stays behind it.
        val before = WebsiteTab.tabs.value.size
        tapElement(w, "blank")
        val opened = waitFor(15_000) { WebsiteTab.tabs.value.size > before && asked("localhost/newtab") }
        check("new_tab", opened && WebsiteTab.tabs.value.any { it.keep.address.endsWith("/cine") || it.keep.pageUrl.endsWith("/cine") },
            "tabs=${WebsiteTab.tabs.value.map { it.keep.address }} requests=$paths")
        FirstRun.shot("gr28ads_newtab")

        // link_menu: back on the first tab, a long press on a link opens the menu.
        WebsiteTab.tabs.value.firstOrNull { it.keep.address.endsWith("/cine") }?.let { t -> inst.runOnMainSync { WebsiteTab.switchTo(t.id) } }
        compose.waitForIdle()
        waitFor(20_000) { title() == "Yu Cine" }
        Thread.sleep(800)
        longPress(web(), "link")
        val menu = waitFor(8_000) { has("link_menu") }
        check("link_menu", menu && has("link_menu_new_tab") && has("link_menu_copy") && has("link_menu_share") && has("link_menu_download"))
        FirstRun.shot("gr28ads_menu")
        if (menu && has("link_menu_background")) {
            val n = WebsiteTab.tabs.value.size
            compose.onAllNodesWithTag("link_menu_background", true).onFirst().performClick()
            val bg = waitFor(8_000) { WebsiteTab.tabs.value.size > n }
            check("open_background", bg && WebsiteTab.tab.value?.keep?.address?.endsWith("/cine") == true,
                "tabs=${WebsiteTab.tabs.value.map { it.keep.address }} front=${WebsiteTab.tab.value?.keep?.address}")
        } else check("open_background", false, "no Open in background in the menu")
        check("link_not_followed", !asked("localhost/linked") || WebsiteTab.tab.value?.keep?.address?.endsWith("/cine") == true)

        // history: close the page; the button opens the list with the site in it.
        // Same composition (a second setContent is not allowed): with no tab open the list comes back.
        inst.runOnMainSync { WebsiteTab.closeAll() }
        compose.waitForIdle()
        if (waitFor(10_000) { has("site_tools") }) {
            compose.onAllNodesWithTag("site_tools", true).onFirst().performClick()
            check("tools_sheet", waitFor(8_000) { has("site_history") })
            compose.onAllNodesWithTag("site_history", true).onFirst().performClick()
            check("history_sheet", waitFor(8_000) { has("site_history_sheet") })
        } else check("history_sheet", false, "no history button")
        FirstRun.shot("gr28ads_history")
        log("GR28_ADS_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("failed: $failed", failed.isEmpty())
    }
}
