/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * r53 Group A (playback correctness) on a real emulator, through the real stream player:
 *  a) item 5: Play now on the up-next card moves exactly one episode, even when the next episode's links take a
 *     few seconds (the countdown used to restart and skip one more).
 *  b) item 12: the countdown at the end moves exactly one episode (9 → 10, never 11).
 *  c) item 13: while the next episode resolves inside the player, its artwork is shown (online_switch_art).
 *  d) item 11: a seek drag held longer than the controls' auto-hide still ends, and the seek bar follows the video
 *     afterwards (it froze: "00:03 while the video is at 18:24"). Phone only (touch drag).
 *  e) item 6: an extension whose episode data changes on every load (a token) still resumes at the saved spot.
 * Fake CloudStream source + local HTTP server (60 s clip). Markers R53A_RESULT <case> PASS. Log tag YuR53A.
 */
@RunWith(AndroidJUnit4::class)
class R53GroupADeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR53A", s)

    private lateinit var clip: ByteArray
    private lateinit var banner: ByteArray
    private lateinit var server: ServerSocket
    @Volatile private var running = true
    private var hubWasOn = true
    private var fullWas = false

    private class Show(base: String, val linkDelayMs: Long) : MainAPI() {
        override var name = "YuR53 Show"
        override var mainUrl = base
        override val supportedTypes = setOf(TvType.Anime)
        @Volatile var loads = 0
        override suspend fun load(url: String): LoadResponse {
            val token = ++loads
            return newAnimeLoadResponse("R53 player", url, TvType.Anime) {
                backgroundPosterUrl = "$mainUrl/banner.png"
                // e) the data carries a token that changes on every load, like many real extensions.
                addEpisodes(DubStatus.Subbed, (1..4).map { e -> newEpisode("$mainUrl/v/ep$e?token=$token", { episode = e; season = 1; name = "Episode $e"; posterUrl = "$mainUrl/banner.png" }, false) })
            }
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            if ("/ep1" !in data) kotlinx.coroutines.delay(linkDelayMs)
            callback(newExtractorLink("Main", "Main", data.substringBefore('?') + "/clip.mp4") { quality = Qualities.P720.value })
            return true
        }
    }

    @Before fun setUp() {
        clip = inst.context.assets.open("seek_plain60.mp4").use { it.readBytes() }
        banner = ByteArrayOutputStream().also { o ->
            Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366CC.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, o)
        }.toByteArray()
        server = ServerSocket(0)
        thread(isDaemon = true, name = "r53-a-server") {
            while (running) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { serve(s) }
            }
        }
        // Android's one-time "Viewing full screen" prompt covers the player and holds the countdown (run 49870015064).
        runCatching { inst.uiAutomation.executeShellCommand("settings put secure immersive_mode_confirmations confirmed").close() }
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        OtherSources.init(ctx); OtherSources.setMode(ctx, OtherSources.Mode.OFF)
        hubWasOn = dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value
        if (hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false)
        fullWas = PlayerSettings.startFullscreen.value
        PlayerSettings.setStartFullscreen(ctx, true)
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        running = false
        runCatching { rule.runOnUiThread { OnlineSession.end(); PlaybackSession.releaseNow() } }
        SourceHub.remove(BRIDGE)
        PlayerSettings.setStartFullscreen(ctx, fullWas)
        if (dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value != hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, hubWasOn)
        OtherSources.setMode(ctx, OtherSources.defaultMode(DeviceClass.lowEnd))
        runCatching { server.close() }
    }

    private fun serve(s: Socket) = runCatching {
        s.use {
            val reader = s.getInputStream().bufferedReader()
            val lines = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
            val first = lines.firstOrNull() ?: return@use
            if (!first.startsWith("GET")) return@use
            val out = s.getOutputStream()
            if ("/banner.png" in first) {
                out.write("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${banner.size}\r\nConnection: close\r\n\r\n".toByteArray())
                out.write(banner); out.flush(); return@use
            }
            val range = lines.firstOrNull { it.startsWith("Range:", true) }?.substringAfter("=")?.substringBefore("-")?.trim()?.toLongOrNull()
            val from = (range ?: 0L).toInt().coerceIn(0, clip.size)
            val status = if (range != null) "206 Partial Content" else "200 OK"
            val head = buildString {
                append("HTTP/1.1 $status\r\nContent-Type: video/mp4\r\nAccept-Ranges: bytes\r\n")
                append("Content-Length: ${clip.size - from}\r\n")
                if (range != null) append("Content-Range: bytes $from-${clip.size - 1}/${clip.size}\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(head.toByteArray()); out.write(clip, from, clip.size - from); out.flush()
        }
    }

    private fun has(t: String) = runCatching { rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    // The player's countdowns and auto-hide run on the compose clock; move it with real time (as GroupR44PlayerDeviceTest).
    private fun settle(ms: Long = 600) { Thread.sleep(ms); runCatching { rule.mainClock.advanceTimeBy(ms) }; runCatching { rule.waitForIdle() } }
    private fun wait(what: String, ms: Long, cond: () -> Boolean) {
        val end = android.os.SystemClock.uptimeMillis() + ms
        var ok = false
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (runCatching { cond() }.getOrDefault(false)) { ok = true; break }
            settle(300)
        }
        if (!ok) FirstRun.shot("r53a_${what.replace(' ', '_')}")
        assertTrue("$what (after $ms ms) · index=${OnlineSession.state.value?.index} phase=${OnlineSession.state.value?.phase} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun showControls() {
        repeat(4) {
            if (has("video_seekbar")) return
            if (Edition.isTv) inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
            else runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            settle(700)
        }
    }
    private fun position(): Long { var p = 0L; rule.runOnUiThread { p = PlaybackSession.playerForTest?.currentPosition ?: 0L }; return p }
    /** The seek bar's shown value (0..1). */
    private fun barValue(): Float? = runCatching {
        fun frac(r: ProgressBarRangeInfo): Float = (r.current - r.range.start) / (r.range.endInclusive - r.range.start)
        val n = rule.onAllNodesWithTag("video_seekbar", true).fetchSemanticsNodes().first()
        val own: ProgressBarRangeInfo? = n.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
        val r: ProgressBarRangeInfo? = own ?: n.children.firstNotNullOfOrNull { c -> c.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) }
        r?.let { frac(it) }
    }.getOrNull()

    private fun open(api: Show, index: Int = 0) {
        val base = api.mainUrl
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        val detail = runBlocking { OnlineRepository.load(api, "$base/title/r53") }
        rule.runOnUiThread { OnlineSession.play(ctx, detail, episodeIndex = index) }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
    }
    private fun base() = "http://127.0.0.1:${server.localPort}"

    /** Ends the first episode, then [move]; samples the episode index for 20 s. */
    private fun movesOnce(case: String, move: () -> Unit) {
        open(Show(base(), linkDelayMs = 5_000))
        assertEquals(0, OnlineSession.state.value?.index)
        rule.runOnUiThread { val p = PlaybackSession.playerForTest!!; p.seekTo((p.duration - 500L).coerceAtLeast(0L)); p.play() }
        wait("up-next card", 20_000) { has("video_up_next_card") }
        move()
        val seen = linkedSetOf<Int>()
        var art = false
        val end = android.os.SystemClock.uptimeMillis() + 20_000
        while (android.os.SystemClock.uptimeMillis() < end) {
            OnlineSession.state.value?.index?.let { seen += it }
            if (has("online_switch_art")) art = true
            settle(250)
        }
        FirstRun.shot("r53a_$case")
        val final = OnlineSession.state.value?.index
        log("R53A $case seen=$seen final=$final art=$art phase=${OnlineSession.state.value?.phase}")
        assertTrue("$case: one episode forward (0 → 1), seen=$seen final=$final", final == 1 && 2 !in seen && 3 !in seen)
        if (case == "a-play-now") {
            assertTrue("item 13: the next episode's artwork shows while it loads in the player", art)
            log("R53A_RESULT c-switch-art PASS")
        }
        log("R53A_RESULT $case PASS")
    }

    @Test fun a_playNowMovesOneEpisode() = movesOnce("a-play-now") {
        wait("Play now", 5_000) { has("video_up_next_play_now") }
        rule.onAllNodesWithTag("video_up_next_play_now", true)[0].performClick()
    }

    @Test fun b_countdownMovesOneEpisode() = movesOnce("b-countdown") { }

    @Test fun d_seekDragHeldPastAutoHideStillFollowsTheVideo() {
        assumeFalse("touch drag on the seek bar (TV seeks with the D-pad)", Edition.isTv)
        open(Show(base(), linkDelayMs = 0))
        rule.runOnUiThread { PlaybackSession.playerForTest?.play() }
        showControls()
        wait("seek bar", 10_000) { has("video_seekbar") }
        rule.onAllNodesWithTag("video_seekbar", true)[0].performTouchInput {
            down(centerLeft.copy(x = width * 0.1f))
            moveTo(center.copy(x = width * 0.2f))
        }
        // The finger stays down, well past the 3.5 s auto-hide (real time, frames keep running).
        repeat(10) { settle(500) }
        runCatching { rule.onAllNodesWithTag("video_seekbar", true)[0].performTouchInput { up() } }
        settle(800)
        rule.runOnUiThread { PlaybackSession.playerForTest?.play() }
        settle(1_000)
        showControls()
        wait("seek bar after the drag", 10_000) { has("video_seekbar") }
        val v1 = barValue(); val p1 = position()
        settle(4_000)
        showControls()
        val v2 = barValue(); val p2 = position()
        log("R53A d bar $v1 → $v2 player $p1 → $p2")
        val dur = 60_000f
        assertTrue("item 11: the video plays ($p1 → $p2)", p2 > p1 + 2_000)
        assertTrue("item 11: the seek bar follows the video: bar $v1 → $v2, player ${p2 / dur}", v2 != null && v1 != null && v2 > v1 && kotlin.math.abs(v2 - p2 / dur) < 0.08f)
        log("R53A_RESULT d-seek-drag PASS")
    }

    @Test fun e_resumeWhenTheEpisodeDataChanges() {
        val api = Show(base(), linkDelayMs = 0)
        open(api)
        rule.runOnUiThread { val p = PlaybackSession.playerForTest!!; p.seekTo(30_000L); p.play() }
        settle(10_000) // the player saves its spot every few seconds while playing
        val saved = position()
        log("R53A e playing at $saved, closing")
        rule.runOnUiThread { OnlineSession.end(); PlaybackSession.releaseNow() }
        inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        settle(2_000)
        PlaybackDiagnostics.reset("")
        open(api) // a new load → a new token in the episode data
        settle(1_500)
        val resumed = position()
        log("R53A e saved=$saved resumed=$resumed loads=${api.loads}")
        assertTrue("item 6: resumes near the saved spot (saved $saved, resumed at $resumed)", api.loads >= 2 && resumed >= 25_000L)
        log("R53A_RESULT e-resume PASS")
    }

    private companion object { const val BRIDGE = "yu-r53-a" }
}
