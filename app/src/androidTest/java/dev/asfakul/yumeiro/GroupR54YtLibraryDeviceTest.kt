/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.isRoot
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
 * r54 item 19 on a device: with a (fake) YouTube account saved, YouTube → Playlists lists the account's playlists
 * (Liked videos first), Liked videos opens and pages, and YouTube Music → Library shows the liked songs and the
 * playlists. The account's library requests go to a local server answering with recorded YouTube shapes
 * (assets/r54ytlib, real structure, public content); every one must carry the account. A real Google account
 * cannot sign in on CI: that step is in MANUAL_TESTS (item 19).
 */
@RunWith(AndroidJUnit4::class)
class GroupR54YtLibraryDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var server: MockWebServer
    private val seen = CopyOnWriteArrayList<String>()
    private val withoutAccount = CopyOnWriteArrayList<String>()

    private fun log(s: String) = Log.i("R54YTLIB", s)
    private fun asset(name: String) = InstrumentationRegistry.getInstrumentation().context.assets.open("r54ytlib/$name").bufferedReader().use { it.readText() }

    private fun answer(body: String, music: Boolean): String? {
        val pick = if (music) MUSIC else WEB
        return pick.entries.firstOrNull { (key, _) -> body.contains("\"$key\"") }?.value
    }

    /** The app's account HTTP client sends library requests here (a test hook; on code without it nothing is redirected). */
    private fun redirect(url: String?) {
        runCatching {
            val c = Class.forName("dev.asfakul.yumeiro.youtube.YtAccountHttp")
            c.getDeclaredField("redirectForTests").apply { isAccessible = true }.set(null, url)
        }.onFailure { log("no account redirect hook: $it") }
    }

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body?.utf8().orEmpty()
                val music = request.headers["X-YouTube-Client-Name"] == "67"
                val file = answer(body, music)
                seen += "${if (music) "music" else "web"}:${file ?: body.take(120)}"
                val auth = request.headers["Authorization"].orEmpty().startsWith("SAPISIDHASH ") &&
                    request.headers["Cookie"].orEmpty().contains("SAPISID=$FAKE")
                if (!auth) withoutAccount += file ?: body.take(80)
                if (file == null) return MockResponse.Builder().code(404).body("{}").build()
                return MockResponse.Builder().code(200).addHeader("Content-Type", "application/json; charset=UTF-8").body(asset(file)).build()
            }
        }
        server.start()
        redirect(server.url("/").toString())
        // Fake cookie values: shaped like a sign-in, worthless anywhere else. Mode stays "Only when YouTube blocks".
        assertTrue(YtAccount.save(ctx, "SAPISID=$FAKE; SID=fakeSidForTests"))
    }

    @After fun tearDown() {
        runCatching { YtAccount.signOut(ctx) }
        redirect(null)
        runCatching { server.close() }
    }

    private fun count(tag: String): Int = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun visible(tag: String): Int {
        val root = rule.onAllNodes(isRoot(), true).fetchSemanticsNodes().maxByOrNull { it.size.height } ?: return 0
        return runCatching {
            rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().count { n ->
                val b = n.boundsInRoot
                b.width > 1f && b.height > 1f && b.top >= -1f && b.bottom <= root.size.height + 1f
            }
        }.getOrDefault(0)
    }
    private fun waitFor(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { ok() }; true }.getOrDefault(false)
        if (!done) { FirstRun.shot("r54_ytlib_fail_${what.replace(' ', '_')}"); log("requests $seen") }
        assertTrue("$what · requests $seen · ${FirstRun.onScreen(rule).take(600)}", done)
    }
    private fun text(t: String): Int = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun scrollUntil(index: Int, tag: String) {
        repeat(20) {
            if (count(tag) > 0) return
            runCatching { rule.onAllNodesWithTag("youtube_account_playlist", true)[0].performScrollToIndex(index) }
            Thread.sleep(500); rule.waitForIdle()
        }
    }
    /** The screenshot is taken from the screen, a frame or more after the semantics tree it was checked on. */
    private fun shot(name: String) { rule.waitForIdle(); Thread.sleep(1_200); rule.waitForIdle(); FirstRun.shot(name) }
    private fun tap(tag: String) { rule.onAllNodesWithTag(tag, true)[0].performClick(); rule.waitForIdle() }

    @Test fun a_youTubePlaylistsShowTheAccountsLikedVideosAndPlaylists() {
        FirstRun.toTabs(rule)
        FirstRun.scrollTo(rule, "quick_card_youtube"); FirstRun.tapVisible(rule, "quick_card_youtube")
        waitFor("YouTube chips", 60_000) { visible("youtube_chips") > 0 }
        tap("youtube_chip_playlists")
        // On screen, not only composed: rows that arrive after the list laid out must not sit above the screen.
        waitFor("account playlists on screen") { visible("youtube_account_playlist_0") > 0 && count("youtube_account_playlist_3") > 0 }
        shot("r54_ytlib_1_youtube_playlists")
        assertTrue("Liked videos first, then the 3 playlists (station left out)", count("youtube_account_playlist_4") == 0)

        tap("youtube_account_playlist_0")
        waitFor("liked videos") { count("youtube_account_video_0") > 0 && text("BELLAKEO") > 0 }
        shot("r54_ytlib_2_liked_videos")
        // Items: the header, then one per video. Scrolling to the end loads the next page (the first page's token).
        scrollUntil(4, "youtube_account_video_3")
        waitFor("liked videos 4") { count("youtube_account_video_3") > 0 }
        scrollUntil(7, "youtube_account_video_6")
        waitFor("liked videos page 2") { count("youtube_account_video_6") > 0 }
        shot("r54_ytlib_3_liked_page2")
        assertTrue("every library request carried the account: $withoutAccount", withoutAccount.isEmpty())
        assertTrue("asked for the account's playlists, Liked videos and its next page: $seen",
            seen.containsAll(listOf("web:web_playlists.json", "web:web_liked.json", "web:web_liked_more.json")))
        log("R54YTLIB_RESULT_A PASS")
    }

    @Test fun b_youTubeMusicLibraryShowsLikedSongsAndPlaylists() {
        FirstRun.toTabs(rule)
        FirstRun.scrollTo(rule, "quick_card_ytmusic"); FirstRun.tapVisible(rule, "quick_card_ytmusic")
        waitFor("YouTube Music chips", 120_000) { visible("ytmusic_chips") > 0 }
        waitFor("Library chip for the signed-in account") { count("ytmusic_chip_library") > 0 }
        tap("ytmusic_chip_library")
        // Only rows and covers on screen are composed: a few of each prove the shelves; the requests prove the rest.
        waitFor("liked songs") { count("youtube_song") >= 3 && text("Man I Need") > 0 }
        waitFor("library playlists") { count("ytmusic_cover") >= 2 && text("Liked music") > 0 }
        shot("r54_ytlib_4_music_library")
        assertTrue("no sign-in placeholder", count("ytmusic_library_empty") == 0)
        assertTrue("every library request carried the account: $withoutAccount", withoutAccount.isEmpty())
        assertTrue("asked for liked music, the playlists and their next grid page: $seen",
            seen.containsAll(listOf("music:ym_liked_music.json", "music:ym_library.json", "music:ym_library_more.json")))
        log("R54YTLIB_RESULT_B PASS")
    }

    private companion object {
        const val FAKE = "fakeSapisidForTests"
        val WEB = linkedMapOf("FEplaylist_aggregation" to "web_playlists.json", "LL_NEXT_PAGE" to "web_liked_more.json", "VLLL" to "web_liked.json")
        val MUSIC = linkedMapOf("GRID_NEXT_TOKEN" to "ym_library_more.json", "FEmusic_liked_playlists" to "ym_library.json", "VLLM" to "ym_liked_music.json")
    }
}
