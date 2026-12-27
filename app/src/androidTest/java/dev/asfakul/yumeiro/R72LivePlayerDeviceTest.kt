/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.ExternalPlayers
import dev.asfakul.yumeiro.player.LivePlayer
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r72 item 46 (StreamLah #43): "Play Live TV in". A channel opened from a Live TV list follows it; a link opened
 * any other way keeps the Default player.
 *  a. Live = Ask each time, Default = Yumeiro: the channel asks, the plain link does not;
 *  b. Live = Yumeiro player, Default = Ask: the channel plays without asking, the plain link asks;
 *  c. Live = an installed player (a test stub that only matches this test's server): the channel is handed to that app;
 *  d. Settings → Video quality & playback lists Same as videos, Yumeiro player, Ask every time (installed players
 *     follow; the stub lives in the test package, which the list hides like Yumeiro itself).
 * Log tag R72LIVE: R72LIVE_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R72LivePlayerDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val stub get() = ComponentName(inst.context.packageName, StubLiveActivity::class.java.name)
    private lateinit var server: MockWebServer
    private var wasDefault = VideoPrefs.DefaultPlayer.YUMEIRO
    private var wasLive = LivePlayer.SAME
    private var wasExt = ""
    /** What the stub player was handed (it reports by broadcast from its own process). */
    @Volatile private var handed: String? = null
    private val got = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context?, i: android.content.Intent?) { handed = i?.getStringExtra("uri") ?: "" }
    }

    private fun log(s: String) = Log.i("R72LIVE", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r72live_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    // r73: switching the stub on with `pm enable` did nothing on api36 (run 51542694378: empty output, state stayed
    // default-disabled), so the app could never resolve it. The stub is now always on but only matches
    // http://localhost/r72live/… (this test's own server), so no other test or real link can see it.
    private fun stubReady() {
        log("R72LIVE stub state=${inst.context.packageManager.getComponentEnabledSetting(stub)}")
        wait("the app can resolve the stub player", 15_000) { stubResolvable() }
    }

    private fun stubResolvable(): Boolean {
        val probe = android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(android.net.Uri.parse(server.url("/r72live/probe.mp4").toString()), "video/*")
            .setPackage(inst.context.packageName)
        return ctx.packageManager.queryIntentActivities(probe, 0).isNotEmpty()
    }

    @Before fun setUp() {
        FirstRun.grant()
        wasDefault = VideoPrefs.defaultPlayer.value; wasLive = VideoPrefs.livePlayer.value; wasExt = VideoPrefs.externalApp.value
        val bytes = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder().code(200).setHeader("Content-Type", "video/mp4").body(Buffer().write(bytes)).build()
        }
        server.start()
        androidx.core.content.ContextCompat.registerReceiver(ctx, got, android.content.IntentFilter(StubLiveActivity.ACTION_GOT), androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        VideoPrefs.setDefaultPlayer(ctx, wasDefault); VideoPrefs.setLivePlayer(ctx, wasLive); VideoPrefs.setExternalApp(ctx, wasExt)
        runCatching { server.close() }
        runCatching { ctx.unregisterReceiver(got) }
    }

    private var n = 0
    /** Opens the test clip as a Live TV channel ([live]) or as a pasted link. True when the "which player" question shows. */
    private fun open(live: Boolean): Boolean {
        n++
        PlaybackDiagnostics.reset("")
        val req = StreamRequest(url = server.url("/r72live/$n.mp4").toString(), title = if (live) "R72 Channel $n" else "R72 Link $n", format = StreamFormat.PROGRESSIVE)
        rule.runOnUiThread { IncomingMedia.open(ctx, req, recent = if (live) IncomingMedia.Recent.LIVE else IncomingMedia.Recent.NONE) }
        wait("player for ${if (live) "channel" else "link"} $n", 30_000) {
            has("ask_player_yumeiro") || PlaybackDiagnostics.state.value.firstFrame || handed != null
        }
        Thread.sleep(1_500); rule.waitForIdle()
        return has("ask_player_yumeiro")
    }

    private fun close() {
        if (has("ask_player_yumeiro")) runCatching { rule.onAllNodesWithTag("ask_player_yumeiro", true)[0].performClick() }
        shutPlayer()
    }

    /** Closes the player as the app does and waits for it to go (blind Back presses raced the close animation and,
     *  once the player was gone, the next Back left the app: run 51527632087). */
    private fun shutPlayer() {
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        runCatching { rule.runOnUiThread { androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer() } }
        val gone = runCatching { rule.waitUntil(10_000) { !has("video_player_root") && !has("video_floating_player") }; true }.getOrDefault(false)
        if (!gone) { FirstRun.shell("input keyevent 4"); runCatching { rule.waitUntil(5_000) { !has("video_player_root") && !has("video_floating_player") } } }
        rule.waitForIdle()
        FirstRun.toTabs(rule)
    }

    @Test fun liveTvFollowsItsOwnPlayerChoice() {
        wait("tabs") { FirstRun.hasNav(rule, "nav_tab_yumix") }

        // a. Live: Ask, Default: Yumeiro.
        VideoPrefs.setDefaultPlayer(ctx, VideoPrefs.DefaultPlayer.YUMEIRO)
        VideoPrefs.setLivePlayer(ctx, LivePlayer.ASK)
        val chAsks = open(live = true); close()
        val linkAsks = open(live = false); close()
        log("R72LIVE_CASE a channelAsks=$chAsks linkAsks=$linkAsks")
        assertTrue("a Live TV channel asks which player", chAsks)
        assertFalse("a plain link keeps the Default player (Yumeiro)", linkAsks)
        log("R72LIVE_RESULT a PASS")

        // b. Live: Yumeiro, Default: Ask.
        VideoPrefs.setDefaultPlayer(ctx, VideoPrefs.DefaultPlayer.ASK)
        VideoPrefs.setLivePlayer(ctx, LivePlayer.YUMEIRO)
        val chAsks2 = open(live = true)
        val playing = PlaybackDiagnostics.state.value.firstFrame
        close()
        val linkAsks2 = open(live = false); close()
        log("R72LIVE_CASE b channelAsks=$chAsks2 playing=$playing linkAsks=$linkAsks2")
        assertFalse("Live = Yumeiro: the channel plays without asking", chAsks2)
        assertTrue("…and plays in Yumeiro", playing)
        assertTrue("a plain link still asks (Default = Ask)", linkAsks2)
        log("R72LIVE_RESULT b PASS")

        // c. Live: an installed player.
        stubReady()
        log("R72LIVE_CASE c players=${ExternalPlayers.players(ctx).map { it.pkg }}")
        VideoPrefs.setDefaultPlayer(ctx, VideoPrefs.DefaultPlayer.YUMEIRO)
        VideoPrefs.setLivePlayer(ctx, LivePlayer.app(inst.context.packageName))
        handed = null
        open(live = true)
        wait("the channel is handed to the chosen app", 15_000) { handed != null }
        log("R72LIVE_CASE c handed=$handed")
        assertTrue("the channel's own link reached the app", handed!!.contains("/r72live/"))
        close()
        handed = null
        open(live = false)
        Thread.sleep(2_000)
        assertTrue("a plain link is not handed over (Default = Yumeiro)", handed == null)
        close()
        log("R72LIVE_RESULT c PASS")

        // d. The setting lists every option.
        VideoPrefs.setLivePlayer(ctx, LivePlayer.SAME)
        FirstRun.openSettingsCategory(rule, "video_quality")
        wait("Video quality page", 15_000) { has("settings_page_video_quality") }
        FirstRun.scrollTo(rule, "qa_live_player")
        FirstRun.clickTag(rule, "qa_live_player")
        wait("options", 10_000) { has("qa_live_player_same_as_videos") }
        listOf("qa_live_player_yumeiro_player", "qa_live_player_ask_every_time").forEach {
            wait("option $it", 5_000) { has(it) }
        }
        rule.onAllNodesWithTag("qa_live_player_yumeiro_player", true)[0].performClick()
        rule.waitForIdle()
        assertTrue("picked", VideoPrefs.livePlayer.value == LivePlayer.YUMEIRO)
        assertTrue("saved", ctx.getSharedPreferences("yu_video_prefs", 0).getString("live_player", null) == LivePlayer.YUMEIRO)
        log("R72LIVE_RESULT d PASS")
        log("RESULT PASS")
    }
}
