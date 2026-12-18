/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.stream.StreamSubtitle
import dev.asfakul.yumeiro.stream.SubtitleTiming
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * r52 round 2 (owner 2026-12-13 15:11), on the real player with a real network stream (MockWebServer stands in
 * for the host):
 *  - Q14: the player shows the clock and the battery level when they are turned on in Settings › Player.
 *  - Q15: the read-ahead size chosen in Settings › Player is the buffer the next stream player really gets.
 *  - Q16: "Time by speech" moves a late subtitle onto the speech. The clip has speech-band sound at known
 *    times; its subtitle shows every line 2.5 s late, so the fix is a -2.5 s delay.
 *
 * The new settings are reached by name (reflection) so the same test runs before the feature exists and
 * fails there with "missing", which is the fail-before.
 */
@RunWith(AndroidJUnit4::class)
class Round2PlayerFeaturesDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("YuRound2", s)
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private val id = 7_052_016L

    /** The speech schedule baked into q16_speech_bursts.mp4 (tools: ffmpeg anoisesrc + bandpass + volume gate). */
    private val speech: List<LongRange> = (
        "1000-3110;3810-5940;6700-8189;9310-11150;13120-16140;16950-18800;20050-21930;23610-25700;27610-30750;" +
            "32450-33720;35680-37160;38480-41090;42600-43630;44540-46010;47310-48090;48580-49440;50670-51390;" +
            "52920-54450;55030-56800;57590-59380;61510-62900;64860-66110;67420-68990;70920-72530;74840-78030"
        ).split(';').map { val (a, b) = it.split('-'); a.toLong()..b.toLong() }
    private val lateMs = 2_500L

    private fun t(ms: Long) = "%02d:%02d:%02d,%03d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
    private val srt: String by lazy {
        speech.mapIndexed { i, r -> "${i + 1}\n${t(r.first + lateMs)} --> ${t(r.last + lateMs)}\nLine ${i + 1}\n" }.joinToString("\n")
    }

    @Before fun setUp() {
        val clips = mapOf(
            "/v.mp4" to inst.context.assets.open("yumeiro_skip_2950.mp4").use { it.readBytes() },
            "/speech.mp4" to inst.context.assets.open("q16_speech_bursts.mp4").use { it.readBytes() },
        )
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                if (p == "/sub/late.srt") return MockResponse.Builder().code(200).addHeader("Content-Type", "application/x-subrip").body(srt).build()
                val clip = clips[p] ?: return MockResponse.Builder().code(404).build()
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
        dev.asfakul.yumeiro.profiles.Profiles.init(ctx)
        PlayerSettings.init(ctx)
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        SubtitleTiming.offsetUs = 0
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { setting("setShowClock", false); setting("setShowBattery", false); setting("setReadAheadMb", 0) }
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        SubtitleTiming.offsetUs = 0
        runCatching { server.close() }
    }

    /** Calls PlayerSettings.<name>(Context, value); a missing setting fails the test with "missing". */
    private fun setting(name: String, v: Any) {
        val type = if (v is Boolean) java.lang.Boolean.TYPE else Integer.TYPE
        val m = runCatching { PlayerSettings::class.java.getMethod(name, Context::class.java, type) }.getOrNull()
        assertTrue("PlayerSettings.$name missing", m != null)
        m!!.invoke(PlayerSettings, ctx, v)
    }

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun text(tag: String): String = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.let { n ->
        n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.joinToString { it.text }
            ?: n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { null }?.joinToString()
    }.orEmpty()
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("round2_fail")
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun pause(ms: Long) { val until = System.currentTimeMillis() + ms; runCatching { rule.waitUntil(ms + 2_000) { System.currentTimeMillis() > until } } }
    private fun <T> onPlayer(read: (androidx.media3.exoplayer.ExoPlayer) -> T): T? {
        var out: T? = null
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { out = read(it) } }
        return out
    }
    private fun showControls(tag: String) {
        repeat(5) {
            if (has(tag)) return
            if (!has("video_more_btn")) runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            if (runCatching { rule.waitUntil(3_000) { has(tag) }; true }.getOrDefault(false)) return
        }
    }
    private fun tapControl(tag: String) {
        showControls(tag)
        wait("control $tag") { has(tag) }
        rule.onAllNodesWithTag(tag, true)[0].also { n -> runCatching { n.performScrollTo() } }.performClick()
        rule.waitForIdle()
    }

    private fun open(path: String, subs: List<StreamSubtitle> = emptyList()) {
        rule.runOnUiThread { IncomingMedia.open(ctx, StreamRequest(url = "$base$path", title = "Round 2 $path", subtitles = subs), id = id.toString()) }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        rule.runOnUiThread { PlaybackSession.playerForTest?.apply { repeatMode = Player.REPEAT_MODE_ONE; playWhenReady = true } }
    }

    /**
     * Leaves the player the way a person does: Back shrinks it to the floating player, whose close button ends it.
     * (r54: Espresso's back press left the floating player up on API 33 and closed the app on API 36.)
     */
    private fun closePlayer() {
        repeat(4) {
            if (!has("video_player_root") && !has("floating_close")) return@repeat
            if (has("floating_close")) runCatching { rule.onAllNodesWithTag("floating_close", true)[0].performClick() }
            else rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            runCatching { rule.waitUntil(5_000) { !has("video_player_root") || has("floating_close") } }
        }
        wait("player closed") { !has("video_player_root") && !has("floating_close") }
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        PlaybackDiagnostics.reset("")
    }

    @Test fun q14_clockAndBatteryShowInThePlayerWhenTurnedOn() {
        open("/v.mp4")
        showControls("video_more_btn")
        pause(1_000)
        assertTrue("off by default: no clock", !has("player_clock"))
        assertTrue("off by default: no battery", !has("player_battery"))
        closePlayer()
        setting("setShowClock", true)
        setting("setShowBattery", true)
        open("/v.mp4")
        showControls("player_clock")
        wait("clock shown") { has("player_clock") }
        wait("battery shown") { has("player_battery") }
        val clock = text("player_clock")
        val battery = text("player_battery")
        log("Q14 clock='$clock' battery='$battery'")
        FirstRun.shot("round2_q14_clock_battery")
        assertTrue("clock reads a time · '$clock'", Regex("\\d{1,2}[:.]\\d{2}").containsMatchIn(clock))
        assertTrue("battery reads a percentage · '$battery'", Regex("\\d{1,3}\\s?%").containsMatchIn(battery))
        assertTrue("video still plays", onPlayer { it.playbackState == Player.STATE_READY || it.playbackState == Player.STATE_BUFFERING } == true)
    }

    @Test fun q15_readAheadSettingSizesTheNextStreamBuffer() {
        val heap = (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).memoryClass
        val getter = runCatching { StreamMediaFactory::class.java.getMethod("getLastTargetBytes") }.getOrNull()
        assertTrue("StreamMediaFactory.lastTargetBytes missing", getter != null)
        fun last() = (getter!!.invoke(StreamMediaFactory) as Number).toLong()

        // Auto (0) keeps today's budget.
        setting("setReadAheadMb", 0)
        open("/v.mp4")
        assertEquals("Auto = the heap budget", StreamMediaFactory.streamBudgetBytes(heap).toLong(), last())
        closePlayer()

        // A chosen size is used up to half the heap (more would risk running out of memory).
        val choice = if (heap >= 256) 128 else 64
        setting("setReadAheadMb", choice)
        open("/v.mp4")
        val want = minOf(choice, heap / 2).coerceAtLeast(24) * 1024L * 1024L
        log("Q15 heap=${heap}MB choice=${choice}MB target=${last()} want=$want")
        assertEquals("read-ahead $choice MB on a $heap MB heap", want, last())
        pause(3_000)
        assertTrue("stream plays with the bigger buffer", onPlayer { it.playbackState == Player.STATE_READY } == true)
    }

    @Test fun q16_timeBySpeechPutsLateSubtitlesOnTheSpeech() {
        open("/speech.mp4", listOf(StreamSubtitle(url = "$base/sub/late.srt", label = "English", language = "en", mimeType = "application/x-subrip")))
        wait("subtitle track selected", 20_000) { onPlayer { p -> p.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected } } == true }
        tapControl("video_subtitle_btn")
        wait("subtitle dialog") { has("subtitle_delay_slider") || has("subtitle_track_item_0") || has("subtitle_time_by_speech") }
        wait("Time by speech button", 5_000) { has("subtitle_time_by_speech") }
        FirstRun.shot("round2_q16_dialog")
        rule.onAllNodesWithTag("subtitle_time_by_speech", true)[0].also { n -> runCatching { n.performScrollTo() } }.performClick()
        rule.waitForIdle()
        val started = System.currentTimeMillis()
        val ok = runCatching { rule.waitUntil(150_000) { SubtitleTiming.offsetUs != 0L }; true }.getOrDefault(false)
        val gotMs = SubtitleTiming.offsetUs / 1000
        log("Q16 offset=${gotMs}ms after ${System.currentTimeMillis() - started}ms (want ${-lateMs})")
        FirstRun.shot("round2_q16_timed")
        assertTrue("timed by speech within 150 s · offset=$gotMs", ok)
        assertTrue("offset ${gotMs}ms is within 200 ms of ${-lateMs}", abs(gotMs + lateMs) <= 200)
        pause(2_000)
        assertTrue("playback keeps going", onPlayer { it.playbackState == Player.STATE_READY || it.playbackState == Player.STATE_BUFFERING } == true)
    }
}
