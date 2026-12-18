/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r60 (owner), the watch page under a playing online stream:
 *  a. A "More like this" card used to close the stream; it now leaves it playing in the mini player and opens the
 *     card's title page.
 *  b. My List on the action bar: a tap adds the title, the segment then reads its status (for example Watch later).
 * The video is a local MockWebServer clip. Log tag YuR60Watch: R60WATCH_RESULT_<case> PASS.
 */
@RunWith(AndroidJUnit4::class)
class R60WatchPageDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun log(s: String) = Log.i("YuR60Watch", s)
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private val tag = System.nanoTime().toString().takeLast(6)

    private val eps = (1..3).map { OnlineEpisode("yur60-e$it", "Lantern $it", 1, it, null, null, 24) }
    private val rec = OnlineItem("Yu Lantern Two", "https://yu.test/r60-rec-$tag", "YuR60", null, emptyMap(), "Anime")
    private val detail get() = OnlineDetail(
        api = "YuR60", url = "https://yu.test/r60-show-$tag", name = "Yu Lantern Road", kind = OnlineKind.ANIME, type = "Anime",
        posterUrl = null, backgroundUrl = null, posterHeaders = emptyMap(), plot = "A lantern keeper walks the night road.",
        year = 2026, tags = listOf("Drama"), durationMin = 24, score = 8.1, contentRating = null, playData = null,
        episodes = mapOf("" to eps), seasonNames = emptyMap(), recommendations = listOf(rec),
    )

    @Before fun setUp() {
        val clip = inst.context.assets.open("yumeiro_skip_2950.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath != "/v.mp4") return MockResponse.Builder().code(404).build()
                val range = request.headers["Range"]
                val start = range?.removePrefix("bytes=")?.substringBefore('-')?.toLongOrNull() ?: 0L
                if (start >= clip.size) return MockResponse.Builder().code(416).addHeader("Content-Range", "bytes */${clip.size}").build()
                val end = (range?.substringAfter('-', "")?.toLongOrNull() ?: (clip.size - 1L)).coerceAtMost(clip.size - 1L)
                return MockResponse.Builder().code(if (range != null) 206 else 200)
                    .addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
                    .apply { if (range != null) addHeader("Content-Range", "bytes $start-$end/${clip.size}") }
                    .body(Buffer().write(clip, start.toInt(), (end - start + 1).toInt())).build()
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        rule.runOnUiThread { PlaybackSession.releaseNow(); OnlineSession.setStateForTest(null) }
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { OnlineBookmarks.remove(ctx, detail.api, detail.url) }
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow(); OnlineSession.setStateForTest(null) } }
        runCatching { server.close() }
    }

    private fun has(t: String) = runCatching { rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(ms: Long, ok: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private fun reach(key: String) = runCatching { rule.onAllNodesWithTag("online_watch_panel", true)[0].performScrollToKey(key); rule.waitForIdle(); true }.getOrDefault(false)

    private fun play() {
        val d = detail
        rule.runOnUiThread {
            OnlineSession.setStateForTest(OnlineSession.State(api = d.api, detail = d, version = "", episodes = eps, index = 0,
                phase = OnlineSession.Phase.PLAYING, linksDone = true,
                links = listOf(OnlineLink("Yu link", d.api, "$base/v.mp4", null, 720, false, false, emptyMap()))))
            IncomingMedia.open(ctx, StreamRequest(url = "$base/v.mp4", title = d.name, format = StreamFormat.PROGRESSIVE), id = "online:r60-$tag")
        }
        assertTrue("first frame · ${PlaybackDiagnostics.state.value}", waitFor(60_000) { PlaybackDiagnostics.state.value.firstFrame })
        assertTrue("the watch page is under the player · ${FirstRun.onScreen(rule).take(600)}", waitFor(20_000) { has("online_watch_panel") })
    }

    @Test fun a_moreLikeThisKeepsTheStreamInTheMiniPlayer() {
        play()
        assertTrue("More like this is on the page", reach("recs"))
        FirstRun.shot("r60_watch_a_before")
        rule.onAllNodesWithTag("online_poster", true)[0].performClick()
        val mini = waitFor(15_000) { has("video_floating_player") }
        rule.waitForIdle()
        FirstRun.shot("r60_watch_a_after")
        log("R60WATCH_A mini=$mini session=${OnlineSession.state.value?.detail?.name} screen=${FirstRun.onScreen(rule).take(300)}")
        assertTrue("the stream went to the mini player (it used to close) · ${FirstRun.onScreen(rule).take(600)}", mini)
        assertTrue("the stream is still loaded", PlaybackSession.playerForTest != null && OnlineSession.state.value != null)
        log("R60WATCH_RESULT_A PASS")
    }

    @Test fun b_myListOnTheWatchBar() {
        runCatching { OnlineBookmarks.remove(ctx, detail.api, detail.url) }
        play()
        assertTrue("My List is on the action bar", waitFor(10_000) { has("online_watch_mylist") })
        fun state() = rule.onAllNodesWithTag("online_watch_mylist", true).fetchSemanticsNodes().firstOrNull()?.config
            ?.getOrElse(SemanticsProperties.StateDescription) { "" } ?: "?"
        assertTrue("not in My List before · '${state()}'", state().isEmpty() && !OnlineBookmarks.isSaved(detail.api, detail.url))
        rule.onAllNodesWithTag("online_watch_mylist", true)[0].performClick()
        assertTrue("the title is in My List", waitFor(5_000) { OnlineBookmarks.isSaved(detail.api, detail.url) })
        // The category question only shows when the user made categories (none on a fresh install).
        assertTrue("the segment shows the status · '${state()}'", waitFor(5_000) { state().let { it.isNotEmpty() && it != "?" } })
        FirstRun.shot("r60_watch_b_saved")
        log("R60WATCH_B state='${state()}'")
        // A second tap opens the status menu; Remove takes it off My List.
        rule.onAllNodesWithTag("online_watch_mylist", true)[0].performClick()
        assertTrue("the status menu opens", waitFor(5_000) { has("online_watch_mylist_status") && has("online_watch_mylist_remove") })
        FirstRun.shot("r60_watch_b_menu")
        rule.onAllNodesWithTag("online_watch_mylist_remove", true)[0].performClick()
        assertTrue("Remove takes it off My List", waitFor(5_000) { !OnlineBookmarks.isSaved(detail.api, detail.url) && state().isEmpty() })
        log("R60WATCH_RESULT_B PASS")
    }
}
