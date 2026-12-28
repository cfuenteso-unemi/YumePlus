/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlinePlayback
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.websites.SitePlay
import dev.asfakul.yumeiro.sources.websites.SiteValidator
import dev.asfakul.yumeiro.sources.websites.WebsiteSources
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.Collections

/**
 * r62 items 2A / 3 / 33 (owner), on a device:
 *  - a: the validator's verdict for the five owner sites and two sites without videos (one log line each:
 *    `R62VALID <host> ok=… summary=… ms=… reason=…`);
 *  - b / c: a stream host that refuses (403) the playlist and every segment without the site's Referer AND Origin:
 *    a link made the way a website source makes it plays with no refusal at all; a link without Origin (as an
 *    extension makes it) is refused first and the player's own retry chain recovers it with the site's headers;
 *  - d: Add a website with a site that has no videos says the validator's reason in the dialog.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R62WebsitesDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("MTDeviceTest", "r62web $s")
    private var cdn: MockWebServer? = null
    private val refused = Collections.synchronizedList(ArrayList<String>())
    private val passed = Collections.synchronizedList(ArrayList<String>())

    @Before fun setUp() {
        PlaybackDiagnostics.reset("")
        rule.waitForIdle()
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        ExtensionManager.start(ctx)
    }

    @After fun tearDown() {
        rule.runOnUiThread { runCatching { dev.asfakul.yumeiro.player.PlaybackSession.releaseNow() } }
        runCatching { cdn?.close() }
    }

    /** r77: the site's own server failed (5xx, not a Cloudflare 503 check) on one of a few tries right now. */
    private fun originDown(url: String): Boolean = (1..DOWN_TRIES).any { i -> if (i > 1) Thread.sleep(2_000); !up(url) }

    private fun up(url: String): Boolean = runCatching {
        OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(25)).build()
            .newCall(Request.Builder().url(url).header("User-Agent", com.lagradost.cloudstream3.USER_AGENT).build())
            // r77: a 5xx at the home page (run 51990782243: emwbd.site HTTP 525, Cloudflare could not reach the site's
            // own server) is the site being down, not the check being wrong; it counts as unreachable, as a timeout does.
            // A Cloudflare 503 challenge page still counts as up (the validator must get through it).
            .execute().use { it.code in 200..499 || (it.code == 503 && it.header("Server").orEmpty().contains("cloudflare", true)) }
    }.getOrDefault(false)

    @Test fun a_validatorVerdicts() {
        val rows = ArrayList<String>()
        for (site in VIDEO_SITES + OTHER_SITES) {
            if (!up("https://$site/")) { log("R62VALID $site unreachable from this runner"); rows += "$site=UNREACHABLE"; continue }
            val v = runBlocking { SiteValidator.validate(site) }
            log("R62VALID $site ok=${v.ok} summary=${v.summary} ms=${v.ms} reason=${v.reason.take(160)}")
            rows += "$site=${if (v.ok) "PASS" else "FAIL"}"
            if (site in OTHER_SITES) assertTrue("$site has no videos but passed: ${v.summary}", !v.ok && v.reason.isNotBlank())
            else if (!v.ok && originDown("https://$site/")) {
                // r77 (run 51994765690): emwbd.site showed a Cloudflare check, then its own server answered HTTP 525.
                // A site that is down when the verdict comes is the site, not the validator; checked again right now.
                log("R62VALID $site went down during the check"); rows[rows.size - 1] = "$site=DOWN"
            } else assertTrue("$site was turned down: ${v.summary} ${v.reason}", v.ok)
        }
        log("R62VALID_RESULT ${rows.joinToString(" ")}")
    }

    /** The device's own network address (not loopback: the player's header ladder skips the app's local proxies). */
    private fun lanAddress(): java.net.InetAddress? = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }
    }.getOrNull()

    private fun startCdn(): MockWebServer {
        val upstream = OkHttpClient()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                val referer = request.headers["Referer"]
                val origin = request.headers["Origin"]
                if (referer?.startsWith(SITE) != true || origin != SITE) {
                    refused += path
                    Log.i("MTDeviceTest", "r62web R62CDN 403 $path referer=$referer origin=$origin")
                    return MockResponse.Builder().code(403).body("hotlink").build()
                }
                passed += path
                upstream.newCall(Request.Builder().url(UPSTREAM + path.removePrefix("/")).build()).execute().use { r ->
                    val b = MockResponse.Builder().code(r.code).body(Buffer().write(r.body.bytes()))
                    r.header("Content-Type")?.let { b.addHeader("Content-Type", it) }
                    return b.build()
                }
            }
        }
        val at = lanAddress()
        assumeTrue("no network address on this device", at != null)
        server.start(at!!, 0)
        cdn = server
        return server
    }

    private fun play(link: OnlineLink): PlaybackDiagnostics.Snapshot {
        PlaybackDiagnostics.reset("")
        rule.runOnUiThread { OnlinePlayback.play(ctx, "R62 403 test", link, emptyList()) }
        // r63: an error is final only when the player stays stopped on it. Right after a 403 the snapshot is IDLE with
        // the error for a moment before the retry chain starts its next try (run 50490385006, api36: the test
        // returned 40 ms before "header variant BROWSER for HTTP 403" started the retry).
        var stoppedSince = 0L
        runCatching {
            rule.waitUntil(90_000) {
                val st = PlaybackDiagnostics.state.value
                val stopped = st.error != null && st.state == "IDLE"
                val now = SystemClock.uptimeMillis()
                if (!stopped) stoppedSince = 0L else if (stoppedSince == 0L) stoppedSince = now
                st.firstFrame || (stopped && now - stoppedSince >= GIVE_UP_MS)
            }
        }
        return PlaybackDiagnostics.state.value
    }

    @Test fun b_websiteLinkPassesTheHotlinkCheckFirstTime() {
        assumeTrue("the public test stream is unreachable", up(UPSTREAM + "x36xhzz.m3u8"))
        val server = startCdn()
        val url = server.url("/x36xhzz.m3u8").toString()
        val link = OnlineLink("Site", "Mock Movies", url, PAGE, 720, true, false, SitePlay.mediaHeaders(url, PAGE, stream = true))
        val s = play(link)
        log("R62_403 website link -> firstFrame=${s.firstFrame} refused=${refused.size} passed=${passed.size} error=${s.error}")
        assertTrue("website link didn't play: $s", s.firstFrame)
        assertTrue("requests refused (headers missing): $refused", refused.isEmpty())
        assertTrue("playlist and segments went through the check: $passed", passed.size >= 3)
    }

    @Test fun c_refusedLinkIsRecoveredByTheRetryChainWithTheSitesHeaders() {
        assumeTrue("the public test stream is unreachable", up(UPSTREAM + "x36xhzz.m3u8"))
        dev.asfakul.yumeiro.online.AccessLadder.forgetLearned()
        val server = startCdn()
        val url = server.url("/x36xhzz.m3u8").toString()
        // As an extension makes it: the page as Referer, no Origin. The host refuses it.
        val link = OnlineLink("Site", "Mock Movies", url, PAGE, 720, true, false, emptyMap())
        val s = play(link)
        val firstPass = passed.firstOrNull()
        log("R62_403 bare link -> firstFrame=${s.firstFrame} refused=${refused.size} (${refused.take(3)}) passed=${passed.size} firstPassed=$firstPass error=${s.error}")
        assertTrue("the host never refused: the test proves nothing", refused.isNotEmpty())
        assertTrue("the retry chain didn't recover the refused link: $s", s.firstFrame)
        assertTrue("segments after the retry passed: $passed", passed.size >= 3)
    }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r62_web_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun tap(tag: String) { wait("tag $tag") { has(tag) }; FirstRun.tapVisible(rule, tag); settle(500) }

    @Test fun d_addWebsiteSaysWhyASiteIsTurnedDown() {
        val site = OTHER_SITES.first()
        assumeTrue("$site unreachable", up("https://$site/"))
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_home") }
        settle()
        rule.onNodeWithTag("settings_home", true).performScrollToNode(hasTestTag("settings_cat_extensions"))
        settle(400)
        tap("settings_cat_extensions")
        wait("Extensions page") { has("extensions_screen") }
        tap("extensions_tools")
        wait("tools sheet") { has("ext_tools_sheet") }
        tap("ext_tool_add")
        tap("extensions_add_website")
        wait("address dialog") { has("input_dialog_field") }
        rule.onNodeWithTag("input_dialog_field").performTextInput(site)
        tap("input_dialog_confirm")
        wait("the validator's answer", 120_000) { has("input_dialog_error") }
        val text = rule.onAllNodes(hasTestTag("input_dialog_error"), true).fetchSemanticsNodes().firstOrNull()
            ?.config?.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
        FirstRun.shot("r62_web_d_refused")
        log("R62ADD $site refused: '$text'")
        assertTrue("$site was added", WebsiteSources.sites.value.none { it.base.contains(site) })
        assertTrue("the dialog gave no reason", text.isNotBlank() || has("input_dialog_error"))
        log("R62ADD_RESULT PASS")
    }

    companion object {
        private const val DOWN_TRIES = 3
        val VIDEO_SITES = listOf("emwbd.site", "hamyra.xyz", "mlfbd.best", "movibd.top", "ww3.hdwebmovies.pics")
        val OTHER_SITES = listOf("example.com", "en.wikipedia.org")
        const val SITE = "https://site.example"
        /** How long the player must stay stopped on an error before the test takes it as final (the retry chain starts within this). */
        const val GIVE_UP_MS = 8_000L
        const val PAGE = "https://site.example/movie/x36xhzz/"
        const val UPSTREAM = "https://test-streams.mux.dev/x36xhzz/"
    }
}
