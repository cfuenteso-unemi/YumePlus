/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.youtube.YtAccount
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
import java.util.concurrent.CopyOnWriteArrayList

/**
 * r55 item 19 on a device: a Google account whose YouTube is a brand channel. The (local) youtube.com answers the
 * account page with that channel in its config and gives the channel's playlists only to requests that name it
 * (`X-Goog-PageId`), as YouTube does; without it the answer is the personal channel's empty library. The channel has
 * more playlists than one page: the second page must be read too. Real sign-in with a brand account: MANUAL_TESTS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR55YtBrandDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var server: MockWebServer
    private val seen = CopyOnWriteArrayList<String>()

    private fun log(s: String) = Log.i("R55YTBRAND", s)
    private fun asset(name: String) = InstrumentationRegistry.getInstrumentation().context.assets.open("r54ytlib/$name").bufferedReader().use { it.readText() }

    private fun redirect(url: String?) {
        runCatching {
            val c = Class.forName("dev.asfakul.yumeiro.youtube.YtAccountHttp")
            c.getDeclaredField("redirectForTests").apply { isAccessible = true }.set(null, url)
        }.onFailure { log("no account redirect hook: $it") }
    }

    private fun json(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "application/json; charset=UTF-8").body(body).build()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                val page = request.headers["X-Goog-PageId"]
                if (request.method == "GET" && path == "/account") {
                    seen += "account-page"
                    return MockResponse.Builder().code(200).addHeader("Content-Type", "text/html; charset=utf-8")
                        .body("<html><script>ytcfg.set({\"LOGGED_IN\":true,\"DATASYNC_ID\":\"$BRAND||$USER\",\"DELEGATED_SESSION_ID\":\"$BRAND\"});</script></html>").build()
                }
                val body = request.body?.utf8().orEmpty()
                val music = request.headers["X-YouTube-Client-Name"] == "67"
                seen += "${if (music) "music" else "web"}:${body.substringAfter("\"browseId\":\"", "").substringBefore('"')}${body.substringAfter("\"continuation\":\"", "").substringBefore('"')} page=$page"
                // The personal channel has nothing; the brand channel's library needs its page id.
                if (page != BRAND) return json("{\"contents\":{}}")
                return when {
                    body.contains("\"PL_NEXT_PAGE\"") -> json(asset("web_playlists_more.json"))
                    body.contains("\"FEplaylist_aggregation\"") -> json(asset("web_playlists_paged.json"))
                    body.contains("\"VLLL\"") -> json(asset("web_liked.json"))
                    else -> MockResponse.Builder().code(404).body("{}").build()
                }
            }
        }
        server.start()
        redirect(server.url("/").toString())
        assertTrue(YtAccount.save(ctx, "SAPISID=fakeSapisidForTests; SID=fakeSidForTests"))
    }

    @After fun tearDown() {
        runCatching { YtAccount.signOut(ctx) }
        redirect(null)
        runCatching { server.close() }
    }

    private fun count(tag: String): Int = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun text(t: String): Int = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun waitFor(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { ok() }; true }.getOrDefault(false)
        if (!done) { FirstRun.shot("r55_ytbrand_fail_${what.replace(' ', '_')}"); log("requests $seen") }
        assertTrue("$what · requests $seen · ${FirstRun.onScreen(rule).take(600)}", done)
    }
    private fun shot(name: String) { rule.waitForIdle(); Thread.sleep(1_200); rule.waitForIdle(); FirstRun.shot(name) }
    private fun tap(tag: String) { rule.onAllNodesWithTag(tag, true)[0].performClick(); rule.waitForIdle() }

    @Test fun brandChannelPlaylistsAllPagesAndLikedVideos() {
        FirstRun.toTabs(rule)
        FirstRun.scrollTo(rule, "quick_card_youtube"); FirstRun.tapVisible(rule, "quick_card_youtube")
        waitFor("YouTube chips", 60_000) { count("youtube_chips") > 0 }
        tap("youtube_chip_playlists")
        waitFor("brand channel playlists") { count("youtube_account_playlist_0") > 0 && count("youtube_account_playlist_1") > 0 }
        shot("r55_ytbrand_1_playlists")
        // Liked videos + 3 from the first page + 2 from the second (station left out).
        runCatching { rule.onAllNodesWithTag("youtube_playlists", true)[0].performScrollToIndex(5) }
        waitFor("second page of playlists") { count("youtube_account_playlist_5") > 0 && text("R55 Night drive") > 0 }
        shot("r55_ytbrand_2_playlists_page2")
        assertTrue("no seventh row: $seen", count("youtube_account_playlist_6") == 0)
        runCatching { rule.onAllNodesWithTag("youtube_playlists", true)[0].performScrollToIndex(0) }
        rule.waitForIdle()
        tap("youtube_account_playlist_0")
        waitFor("brand channel liked videos") { count("youtube_account_video_0") > 0 && text("BELLAKEO") > 0 }
        shot("r55_ytbrand_3_liked")
        val library = seen.filter { it.startsWith("web:") }
        assertTrue("the account page was read once: $seen", seen.count { it == "account-page" } == 1)
        assertTrue("every library request named the brand channel: $library", library.isNotEmpty() && library.all { it.endsWith("page=$BRAND") })
        assertTrue("both playlist pages and Liked videos asked: $library",
            listOf("web:FEplaylist_aggregation", "web:PL_NEXT_PAGE", "web:VLLL").all { k -> library.any { it.startsWith("$k ") } })
        log("R55YTBRAND_RESULT PASS")
    }

    private companion object {
        const val BRAND = "112233445566778899"
        const val USER = "998877665544332211"
    }
}
