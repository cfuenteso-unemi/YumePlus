/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import android.webkit.CookieManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.reddit.RedditPrefs
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.ui.screens.sites.RedditScreen
import dev.asfakul.yumeiro.ui.screens.sites.WebsiteTab
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.CopyOnWriteArrayList

/**
 * r75 Q3 (owner decision 26 Dec 2026): Reddit is reddit.com in Yumeiro's browser tab, nothing of its own. Phones and TV.
 * Reddit refuses CI addresses, so a local server stands in for reddit.com (the real site: MANUAL_TESTS.md, R75-REDDIT).
 *  a the page is one "Open Reddit" card + subreddit quick links: no search, no Hot/New/Top, no post list, no
 *    "Couldn't load Reddit"; the app's dock stays. The card opens the home feed ("/") in the browser tab.
 *  b a quick link opens /r/<name>/; a subreddit added in the sheet is saved and opens; the page's video plays in
 *    Yumeiro's player, the tab is kept and comes back; removing a quick link takes its row away.
 *  c Sign in opens /login/; the cookie the site sets is sent again on the next visit and is kept on disk (flush).
 * Old code has no "reddit_open" card: a fails there. Log tag YuR75Reddit; R75REDDIT_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R75RedditBrowserDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val tv = Edition.isTv
    private lateinit var server: MockWebServer
    /** "path|cookie" of every request the browser made. */
    private val asked = CopyOnWriteArrayList<String>()
    private val sub = "yumeirotest"

    private fun log(s: String) = Log.i("YuR75Reddit", s)
    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(ms: Long = 15_000, ok: () -> Boolean) = runCatching { compose.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private fun fail(what: String): String { FirstRun.shot("r75reddit_fail_" + what.filter { it.isLetterOrDigit() }.take(30)); return what }
    private fun click(tag: String) {
        compose.onAllNodesWithTag(tag, true).onFirst().let { n -> if (tv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick() }
        compose.waitForIdle()
    }
    /** A 1080p TV lays out less of the list: scroll to a row before using it. */
    private fun reach(tag: String): Boolean {
        runCatching { compose.onNodeWithTag("reddit_subs_list", true).performScrollToNode(hasTestTag(tag)) }
        compose.waitForIdle()
        return has(tag)
    }
    private fun url(path: String) = server.url(path).toString()
    private fun paths() = asked.map { it.substringBefore('|') }

    private val page = """
<!doctype html><html><head><title>r/yumeirotest</title></head>
<body style="background:#0b1416;color:#fff"><h1>reddit</h1>
<video id="v" title="Yu clip" src="/media/clip.mp4" muted preload="auto" width="320" height="180"></video>
</body></html>
""".trimIndent()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                asked += path + "|" + request.headers["Cookie"].orEmpty()
                val html = MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8")
                return when {
                    path == "/login/" -> html.addHeader("Set-Cookie", "yu_session=r75; Path=/; Max-Age=86400").body(page).build()
                    path == "/" || path.startsWith("/r/") -> html.body(page).build()
                    path.startsWith("/media/") -> MockResponse.Builder().addHeader("Content-Type", "video/mp4").body(Buffer().write(ByteArray(2048))).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        RedditWeb.base = url("/").trimEnd('/')
        inst.runOnMainSync { while (WebsiteTab.tab.value != null) WebsiteTab.close(); RedditPrefs.reset(ctx) }
        IncomingMedia.consume()
        compose.setContent { CompositionLocalProvider(LocalTvMode provides tv) { MTPlayerTheme { RedditScreen(onBack = {}) } } }
        assertTrue(fail("the Reddit page did not open"), waitFor { has("reddit_screen") })
    }

    @After fun tearDown() {
        runCatching { inst.runOnMainSync { while (WebsiteTab.tab.value != null) WebsiteTab.close() } }
        RedditWeb.base = RedditWeb.SITE
        runCatching { inst.runOnMainSync { RedditPrefs.reset(ctx) } }
        IncomingMedia.consume()
        runCatching { server.close() }
    }

    /** The browser tab shows [path] and the server served it. */
    private fun opened(path: String, what: String) {
        assertTrue(fail("$what: tab=${WebsiteTab.tab.value?.keep?.pageUrl}"),
            waitFor { WebsiteTab.tab.value?.let { it.visible && it.keep.pageUrl == url(path) } == true })
        assertTrue(fail("$what: server saw ${paths()}"), waitFor { path in paths() })
        assertTrue(fail("$what: browser not shown"), waitFor(10_000) { has("page_finder_close") })
    }
    private fun closeTab(what: String) {
        click("page_finder_close")
        assertTrue(fail("$what: back on the Reddit page"), waitFor(10_000) { WebsiteTab.tab.value == null && has("reddit_screen") && !has("page_finder_close") })
    }

    @Test fun a_oneOpenRedditCardAndQuickLinks() {
        log("R75REDDIT_A tv=$tv")
        for (t in listOf("reddit_open", "reddit_sign_in", "reddit_add")) assertTrue(fail("page: $t"), has(t))
        assertTrue(fail("default quick link"), reach("reddit_sub_anime"))
        for (t in listOf("reddit_search_toggle", "reddit_search", "reddit_sort_0", "reddit_nav_home", "reddit_list", "reddit_post", "reddit_feed_error"))
            assertFalse(fail("removed: $t"), has(t))
        assertFalse("the app's dock is not pushed aside", dev.asfakul.yumeiro.ui.navigation.InnerPage.open.value)
        assertTrue("no request before a tap: ${paths()}", asked.isEmpty())
        FirstRun.shot("r75reddit_a_page")
        click("reddit_open")
        opened("/", "Open Reddit")
        FirstRun.shot("r75reddit_a_site")
        closeTab("a")
        assertFalse(fail("still no error after the site"), has("reddit_feed_error"))
        log("R75REDDIT_RESULT_A PASS")
    }

    @Test fun b_quickLinksAddPlayAndRemove() {
        log("R75REDDIT_B tv=$tv")
        assertTrue(fail("row anime"), reach("reddit_sub_anime"))
        click("reddit_sub_anime")
        opened("/r/anime/", "quick link r/anime")
        closeTab("b1")
        click("reddit_add")
        assertTrue(fail("add sheet"), waitFor(8_000) { has("reddit_add_input") })
        compose.onAllNodesWithTag("reddit_add_input", true).onFirst().performTextInput("not a name!")
        click("reddit_add_ok")
        assertTrue(fail("bad name error"), waitFor(5_000) { has("reddit_add_error") })
        compose.onAllNodesWithTag("reddit_add_input", true).onFirst()
            .performSemanticsAction(SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("r/$sub")) }
        click("reddit_add_ok")
        opened("/r/$sub/", "added subreddit")
        assertTrue("saved: ${RedditPrefs.subs.value}", RedditPrefs.subs.value.any { it.equals(sub, true) })
        assertTrue(fail("the page's video is listed"), waitFor(25_000) { has("page_finder_stream") })
        click("page_finder_stream")
        assertTrue(fail("plays in Yumeiro: ${IncomingMedia.pending.value?.uri}"), waitFor { IncomingMedia.pending.value?.uri?.endsWith("/media/clip.mp4") == true })
        assertTrue(fail("tab kept while playing"), waitFor(10_000) { WebsiteTab.tab.value?.visible == false })
        IncomingMedia.consume()
        inst.runOnMainSync { WebsiteTab.onPlayerClosed() }
        assertTrue(fail("page back after the player"), waitFor(10_000) { WebsiteTab.tab.value?.visible == true && has("page_finder_close") })
        closeTab("b2")
        assertTrue(fail("row before remove"), reach("reddit_remove_$sub"))
        click("reddit_remove_$sub")
        assertTrue(fail("row removed"), waitFor(5_000) { !has("reddit_sub_$sub") })
        assertFalse("removed from saved", RedditPrefs.subs.value.any { it.equals(sub, true) })
        log("R75REDDIT_RESULT_B PASS")
    }

    @Test fun c_signInCookieIsKept() {
        log("R75REDDIT_C tv=$tv")
        inst.runOnMainSync { CookieManager.getInstance().removeAllCookies(null) }
        click("reddit_sign_in")
        opened("/login/", "Sign in")
        closeTab("c1")
        click("reddit_open")
        opened("/", "Open Reddit after sign-in")
        val sent = waitFor { asked.any { it.startsWith("/|") && "yu_session=r75" in it } }
        var stored: String? = null
        inst.runOnMainSync { CookieManager.getInstance().flush(); stored = CookieManager.getInstance().getCookie(url("/")) }
        log("c asked=$asked stored=$stored")
        assertTrue(fail("the sign-in cookie is sent again: $asked"), sent)
        assertTrue(fail("the cookie is kept: $stored"), stored.orEmpty().contains("yu_session=r75"))
        closeTab("c2")
        log("R75REDDIT_RESULT_C PASS")
    }
}
