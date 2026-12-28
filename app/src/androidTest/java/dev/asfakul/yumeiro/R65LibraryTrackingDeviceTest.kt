/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.tracking.TrackerLists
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
import java.util.Collections

/**
 * 22-Dec item 13: tapping Library shows the tracking lists at once (Video tab, first row), with the lists as chips and
 * See all for the full Tracking page; Tools → Tracking stays. AniList is a local MockWebServer answering its real
 * MediaListCollection shape. Signed out, the row is not there. Log tag YuR65LibTrk; "R65_LIBTRK PASS".
 */
@RunWith(AndroidJUnit4::class)
class R65LibraryTrackingDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val keys = listOf("anilist_token", "anilist_user", "mal_token", "mal_expires", "mal_refresh", "simkl_token", "trakt_token", "kitsu_token", "kitsu_uid", "refract_key")
    private val saved = HashMap<String, String?>()

    private fun log(s: String) = Log.i("YuR65LibTrk", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasLabel(t: String) = rule.onAllNodes(hasText(t, substring = true), true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r65_libtrk_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · asked=$asked · ${FirstRun.onScreen(rule)}", done)
    }

    private val list: String by lazy {
        fun e(i: Int, status: String, progress: Int, total: Int) =
            """{"status":"$status","progress":$progress,"media":{"id":${300 + i},"episodes":$total,"chapters":null,"seasonYear":2024,"title":{"userPreferred":"YuL Anime $status $i"},"coverImage":{"large":null}}}"""
        """{"data":{"MediaListCollection":{"lists":[{"entries":[${e(1, "CURRENT", 3, 12)},${e(2, "PLANNING", 0, 12)}]}]}}}"""
    }

    @Before fun setUp() {
        keys.forEach { saved[it] = OnlineSettings.secret(it); OnlineSettings.setSecret(ctx, it, null) }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath != "/anilist") return MockResponse.Builder().code(404).body("{}").build()
                asked += "anilist:" + (request.headers["Authorization"].orEmpty() == "Bearer r65-libtrk")
                return MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(list).build()
            }
        }
        server.start()
        TrackerLists.hosts = TrackerLists.Hosts(anilist = "http://${server.hostName}:${server.port}/anilist")
        TrackerLists.forget()
    }

    @After fun tearDown() {
        keys.forEach { OnlineSettings.setSecret(ctx, it, saved[it]) }
        TrackerLists.hosts = TrackerLists.Hosts(); TrackerLists.forget()
        runCatching { server.close() }
    }

    private fun openLibrary() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_library"); settle()
        wait("the Library") { has("library_tools_action") }
    }

    @Test fun a_libraryShowsTheTrackingListsAtOnce() {
        OnlineSettings.setSecret(ctx, "anilist_token", "r65-libtrk")
        OnlineSettings.setSecret(ctx, "anilist_user", "yur65")
        openLibrary()
        wait("the tracking row on the Library") { has("lib_tracking") && hasLabel("YuL Anime CURRENT 1") }
        assertTrue("a planned title under Watching", !hasLabel("YuL Anime PLANNING 2"))
        assertTrue("read with the account token", asked.contains("anilist:true"))
        FirstRun.shot("r65_libtrk_row")
        log("row: watching shown, asked=$asked")
        FirstRun.clickTag(rule, "lib_tracking_status_planning"); settle()
        wait("the Planning list in the row") { hasLabel("YuL Anime PLANNING 2") && !hasLabel("YuL Anime CURRENT 1") }
        FirstRun.clickTag(rule, "lib_tracking_all"); settle()
        wait("See all opens the Tracking page") { has("tracked_lists_screen") }
        log("R65_LIBTRK PASS")
    }

    /** Owner 2026-12-23: signed out, the row says no tracker is connected and Connect opens the Trackers page. */
    @Test fun b_signedOutSaysSoAndConnects() {
        openLibrary()
        wait("the no-tracker row") { has("lib_tracking_none") && hasLabel("No tracker connected") }
        assertTrue("no lists without a tracker", !has("lib_tracking"))
        FirstRun.shot("r65_libtrk_none")
        FirstRun.clickTag(rule, "lib_tracking_connect"); settle()
        wait("Connect opens the Trackers page") { has("tracking_screen") }
        log("R65_LIBTRK PASS signed out")
    }
}
